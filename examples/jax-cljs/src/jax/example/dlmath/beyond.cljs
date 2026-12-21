(ns jax.example.dlmath.beyond
  "Beyond the original book (Part VI of 《深度學習的數學》, chapters 21-25).

  The spreadsheets stop at sigmoid + squared error + plain gradient descent.
  This namespace takes the same 12-3-2 network and data one step further,
  so that every modern ingredient is introduced as a small change to
  something the reader already verified digit-for-digit:

    Chapter 21  softmax + cross entropy      ce-forward, ce-cost, ce-backprop
    Chapter 22  optimisers                   momentum-update, adam-update,
                                             train-with
    Chapter 23  vanishing gradients          deep-chain-grad-norms
    Chapter 24  generalisation               flip-pixels, noisy-accuracy
    Chapter 25  attention and Transformer    positional-encoding, attention,
                                             multi-head-attention, layer-norm,
                                             encoder-block, transformer-logits,
                                             train-transformer

  All array code uses jax.numpy as `jnp`."
  (:require [jax.core :as jax]
            [jax.numpy :as jnp]
            [jax.nn :as nn]
            [jax.random :as random]
            [jax.example.dlmath.data :as data]
            [jax.example.dlmath.foundations :as f]
            [jax.example.dlmath.network :as net]
            [jax.example.dlmath.cnn :as cnn]))

;; ===================================================================
;; Chapter 21 — softmax output and cross-entropy cost
;; ===================================================================

(defn ce-forward
  "Forward pass of the 12-3-2 network with a softmax output layer.

  The hidden layer is unchanged. The output weighted inputs z3 are turned
  into a probability distribution
      a3_k = softmax(z3)_k = e^{z3_k} / Σ_m e^{z3_m}
  so the outputs are positive and sum to 1 — 'how sure is the network that
  the digit is k'. nn/softmax subtracts max(z3) internally before
  exponentiating, which leaves the result unchanged but prevents overflow."
  [{:keys [w2 b2 w3 b3]} x]
  (let [z2 (jnp/add (jnp/einsum "nrc,jrc->nj" x w2) b2)
        a2 (f/sigmoid z2)
        z3 (jnp/add (jnp/einsum "nj,kj->nk" a2 w3) b3)]
    {:z2 z2 :a2 a2 :z3 z3 :a3 (nn/softmax z3 -1)}))

(defn ce-cost
  "Cross-entropy cost C_T = -Σ_n Σ_k t_k log a3_k.

  With one-hot t this is -log(probability given to the correct digit): the
  negative log-likelihood of the data under the network's distribution.
  It is computed from log-softmax (log a3 = z3 - logsumexp(z3)) instead of
  log(softmax(z3)), which would underflow to log 0 for confident outputs."
  [{:keys [w2 b2 w3 b3]} x t]
  (let [a2 (f/sigmoid (jnp/add (jnp/einsum "nrc,jrc->nj" x w2) b2))
        z3 (jnp/add (jnp/einsum "nj,kj->nk" a2 w3) b3)]
    (jnp/negative (jnp/sum (jnp/multiply t (nn/log-softmax z3 -1))))))

(defn ce-backprop
  "Backpropagation for softmax + cross entropy.

  The famous simplification: for this pair the output unit error is
      δ3 = ∂C/∂z3 = a3 - t
  (derivation in Chapter 21: ∂(-Σ t log softmax)/∂z_k = softmax_k - t_k
  because Σ t = 1). Compare squared error + sigmoid, where
  δ3 = (a3 - t) σ'(z3): the extra factor σ' ≤ 1/4 becomes almost 0 when an
  output is confidently WRONG, so learning stalls exactly when it is most
  needed. Cross entropy removes that factor. The hidden layer is the same
  recurrence as in network/backprop."
  [{:keys [w3] :as params} x t]
  (let [{:keys [a2 a3]} (ce-forward params x)
        d3 (jnp/subtract a3 t)
        d2 (jnp/multiply (jnp/einsum "nk,kj->nj" d3 w3)
                         (jnp/multiply a2 (jnp/subtract 1 a2)))]
    {:w2 (jnp/einsum "nj,nrc->jrc" d2 x)
     :b2 (jnp/sum d2 0)
     :w3 (jnp/einsum "nk,nj->kj" d3 a2)
     :b3 (jnp/sum d3 0)}))

;; ===================================================================
;; Chapter 22 — optimisers as pure functions over pytrees
;; ===================================================================
;;
;; An optimiser is a function (params, grads, state) -> [params', state'].
;; The state holds whatever the method remembers between steps. Because
;; params and grads are maps of arrays, every rule is applied leaf-wise
;; with jax/tree-map.

(defn zeros-like-tree
  "A pytree of zero arrays shaped like params (initial optimiser memory)."
  [params]
  (jax/tree-map jnp/zeros-like params))

(defn sgd-update
  "Plain gradient descent, w ← w - η g. Stateless; state is passed through."
  [params grads state {:keys [eta]}]
  [(jax/tree-map (fn [p g] (jnp/subtract p (jnp/multiply g eta))) params grads)
   state])

(defn momentum-update
  "Heavy-ball momentum:
      v ← β v + g
      w ← w - η v
  v is an exponentially weighted sum of past gradients. Along directions
  where the gradient keeps its sign, steps grow up to 1/(1-β) times; along
  directions where it oscillates, contributions cancel. State: {:v pytree}."
  [params grads {:keys [v]} {:keys [eta beta]}]
  (let [v' (jax/tree-map (fn [v g] (jnp/add (jnp/multiply v beta) g)) v grads)]
    [(jax/tree-map (fn [p v] (jnp/subtract p (jnp/multiply v eta))) params v')
     {:v v'}]))

(defn adam-update
  "Adam (adaptive moment estimation):
      m ← β1 m + (1-β1) g          first moment (mean of g)
      s ← β2 s + (1-β2) g²         second moment (mean of g²)
      m̂ = m / (1-β1^k),  ŝ = s / (1-β2^k)   bias correction, k = step count
      w ← w - η m̂ / (√ŝ + ε)
  Each parameter gets its own effective step size η/√ŝ: parameters with
  large, noisy gradients move cautiously, rarely-updated ones move boldly.
  The bias correction undoes the pull towards 0 caused by starting m and s
  at 0. State: {:m pytree :s pytree :k step-count}."
  [params grads {:keys [m s k]} {:keys [eta beta1 beta2 eps]}]
  (let [k (inc k)
        m' (jax/tree-map (fn [m g] (jnp/add (jnp/multiply m beta1) (jnp/multiply g (- 1 beta1)))) m grads)
        s' (jax/tree-map (fn [s g] (jnp/add (jnp/multiply s beta2) (jnp/multiply (jnp/square g) (- 1 beta2)))) s grads)
        c1 (- 1 (js/Math.pow beta1 k))
        c2 (- 1 (js/Math.pow beta2 k))]
    [(jax/tree-map (fn [p m s]
                     (jnp/subtract p (jnp/multiply (jnp/divide (jnp/divide m c1)
                                                               (jnp/add (jnp/sqrt (jnp/divide s c2)) eps))
                                                   eta)))
                   params m' s')
     {:m m' :s s' :k k}]))

(defn init-state
  "Initial optimiser state for :sgd, :momentum or :adam."
  [kind params]
  (case kind
    :sgd {}
    :momentum {:v (zeros-like-tree params)}
    :adam {:m (zeros-like-tree params) :s (zeros-like-tree params) :k 0}))

(def ^:private update-fns
  {:sgd sgd-update :momentum momentum-update :adam adam-update})

(defn train-with
  "Trains the 12-3-2 network (spreadsheet start, full batch) for n steps.

  opts: {:optimizer :sgd|:momentum|:adam   which update rule
         :cost :squared|:cross-entropy     which cost function
         :eta .. :beta .. :beta1 .. :beta2 .. :eps ..}   hyper-parameters
  Returns {:params .. :history [C_T before each update]}.

  Gradients come from jax/grad of the chosen cost; the optimiser state
  (velocities, moments) is threaded through the loop and disposed together
  with the old params each iteration."
  [n opts]
  (let [{:keys [optimizer cost]} opts
        cost-fn (if (= cost :cross-entropy) ce-cost net/cost)
        vg (jax/value-and-grad cost-fn)
        update (update-fns optimizer)
        {:keys [x t]} (net/dataset)
        params0 (net/init-params)]
    (loop [i 0 params params0 state (init-state optimizer params0) history []]
      (if (= i n)
        (do (jax/dispose [x t state])
            {:params params :history history})
        (let [[c g] (vg params x t)
              [params' state'] (update params g state opts)
              c-host (jax/to-clj c)]
          (jax/dispose [params state c g])
          (recur (inc i) params' state' (conj history c-host)))))))

;; ===================================================================
;; Chapter 23 — vanishing gradients in deep sigmoid networks
;; ===================================================================

(defn deep-chain-params
  "depth square layers of width `width`, weights ~ N(0, scale²/width),
  zero biases, from a fixed PRNG seed. Returned as a vector of {:w :b}."
  [seed depth width scale]
  (vec (for [l (range depth)]
         {:w (jnp/multiply (random/normal (random/key (+ seed l)) [width width])
                           (/ scale (js/Math.sqrt width)))
          :b (jnp/zeros [width])})))

(defn deep-chain-grad-norms
  "Gradient norm |∂C/∂W_l| for every layer l of a deep chain
      h_{l+1} = act(W_l h_l + b_l),   C = ½|h_L|²
  evaluated on one fixed input. activation is :sigmoid or :relu.

  Backprop multiplies the error by act'(z) · W at every layer. With sigmoid
  act' ≤ 1/4, so the error shrinks roughly geometrically on its way to the
  first layers ('vanishing gradient'); with ReLU act' is 0 or 1 and, with
  He-style scale √2, the norm is roughly preserved. Returns host numbers,
  first layer first."
  [activation depth]
  (jax/scoped
    (fn []
      (let [act (if (= activation :sigmoid) f/sigmoid nn/relu)
            scale (if (= activation :sigmoid) 1 (js/Math.sqrt 2))
            layers (deep-chain-params 11 depth 16 scale)
            x (random/normal (random/key 99) [16])
            loss (fn [layers]
                   (let [h (reduce (fn [h {:keys [w b]}] (act (jnp/add (jnp/matmul w h) b)))
                                   x layers)]
                     (jnp/multiply 0.5 (jnp/sum (jnp/square h)))))
            grads ((jax/grad loss) layers)]
        (mapv (fn [{:keys [w]}] (jax/to-clj (jnp/sqrt (jnp/sum (jnp/square w))))) grads)))))

;; ===================================================================
;; Chapter 24 — generalisation: does the network survive noise?
;; ===================================================================

(defn flip-pixels
  "Returns a copy of a host bit image with the pixels at the given flat
  indices inverted (0 <-> 1). Used to build deterministic noisy variants of
  the training images, i.e. data the network has never seen."
  [image indices]
  (let [cols (count (first image))
        flip (set indices)]
    (vec (map-indexed
           (fn [r row]
             (vec (map-indexed (fn [c v] (if (flip (+ (* r cols) c)) (- 1 v) v)) row)))
           image))))

(defn noisy-accuracy
  "Accuracy of a trained 12-3-2 network on all training images with every
  single pixel flipped in turn (64 x 12 = 768 unseen images). A network that
  memorised exact pixel patterns would do badly; one that learnt the shape
  of a 0 vs a 1 should mostly survive one flipped pixel."
  [params]
  (let [cases (for [[img label] (map vector data/nn-images data/nn-labels)
                    i (range 12)]
                [(flip-pixels img [i]) label])
        pred (net/predict params (mapv first cases))]
    (/ (count (filter true? (map = pred (map second cases)))) (count pred))))
;; ===================================================================
;; Chapter 25 — attention and a small Transformer encoder
;; ===================================================================
;;
;; The CNN of Part V hard-codes locality: a 3x3 filter only ever sees
;; neighbouring pixels. A Transformer instead lets every part of the input
;; decide, from the data, which other parts to look at. To stay with the
;; book's data we read each 6x6 digit image as a SEQUENCE of 6 tokens, one
;; per row, every token a 6-dimensional vector of pixels (a miniature
;; 'Vision Transformer' whose patches are rows).
;;
;;   rows      x  [N S P]     S = 6 tokens, P = 6 pixels per token
;;   embed     h0 [N S D]     h0 = x We + PE          (D = model width)
;;   encoder   h1 [N S D]     self-attention + FFN, each with residual + LN
;;   pool      g  [N D]       mean over tokens
;;   classify  z  [N 3]       z = g Wc + bc,  softmax + cross entropy
;;
;; Parameter map (H heads of width K, D = H K, feed-forward width F):
;;   :we [P D]  :wq :wk :wv [D H K]  :wo [H K D]
;;   :ln1-g :ln1-b :ln2-g :ln2-b [D]  :w1 [D F] :b1 [F] :w2 [F D] :b2 [D]
;;   :wc [D 3]  :bc [3]

(defn positional-encoding
  "Sinusoidal positional encoding [S D] (Vaswani et al., 2017):
      PE[pos, 2i]   = sin(pos / 10000^(2i/D))
      PE[pos, 2i+1] = cos(pos / 10000^(2i/D))

  Why it is needed: attention is a weighted SUM over tokens, and a sum does
  not care about order — without PE, shuffling the rows of an image would
  shuffle the outputs in the same way (permutation equivariance, checked in
  the tests) and the pooled result would not change at all. Adding PE gives
  every position a distinct 'fingerprint'. Each pair of dimensions is a
  rotation at its own frequency, so PE[pos+k] is a fixed linear function of
  PE[pos]: relative offsets are easy for the model to express."
  [seq-len d]
  (jnp/array
    (vec (for [pos (range seq-len)]
           (vec (for [j (range d)]
                  (let [angle (/ pos (js/Math.pow 10000 (/ (* 2 (quot j 2)) d)))]
                    (if (even? j) (js/Math.sin angle) (js/Math.cos angle)))))))))

(defn attention
  "Scaled dot-product attention for batched heads.

    q [N H S K], k [N H T K], v [N H T K]  ->  [out [N H S K], weights [N H S T]]

      scores  = q kᵀ / √K
      weights = softmax(scores) over the key axis t
      out     = weights v

  Reading: token s asks a question q_s; every token t offers a key k_t and
  a value v_t. The dot product q_s·k_t measures how well they match;
  softmax turns matches into non-negative weights that sum to 1; the output
  is the weighted average of the values. Every output is therefore a convex
  combination of value vectors.

  Why divide by √K: if q and k have independent unit-variance components,
  q·k is a sum of K such products and has variance K. Without scaling the
  softmax would saturate as K grows (one weight ≈ 1, the rest ≈ 0) and its
  gradient would vanish — the same disease as a saturated sigmoid."
  [q k v]
  (let [d-k (last (jax/shape q))
        scores (jnp/divide (jnp/einsum "nhsk,nhtk->nhst" q k) (js/Math.sqrt d-k))
        weights (nn/softmax scores -1)]
    [(jnp/einsum "nhst,nhtk->nhsk" weights v) weights]))

(defn multi-head-attention
  "Multi-head self-attention on h [N S D]; returns [out [N S D], weights].

  Each head projects the same tokens into its own small query/key/value
  spaces (wq, wk, wv: [D H K]) and attends independently, so different
  heads can specialise (e.g. one compares neighbouring rows, another looks
  at the top stroke). The head outputs are concatenated and mixed back to
  width D by wo [H K D] — written as a single einsum summing over h and k."
  [{:keys [wq wk wv wo]} h]
  (let [proj (fn [w] (jnp/einsum "nsd,dhk->nhsk" h w))
        [out weights] (attention (proj wq) (proj wk) (proj wv))]
    [(jnp/einsum "nhsk,hkd->nsd" out wo) weights]))

(defn layer-norm
  "Layer normalisation over the feature axis:
      LN(h) = g ⊙ (h - μ) / √(σ² + ε) + b,   μ, σ² over the last axis
  Every token vector is re-centred and re-scaled independently, which keeps
  activations in a range where gradients flow; g and b let the network
  undo the normalisation where that helps. ε = 1e-5 avoids division by 0."
  [h g b]
  (let [mu (jnp/expand-dims (jnp/mean h -1) -1)
        centred (jnp/subtract h mu)
        var (jnp/expand-dims (jnp/mean (jnp/square centred) -1) -1)]
    (jnp/add (jnp/multiply (jnp/divide centred (jnp/sqrt (jnp/add var 1e-5))) g) b)))

(defn encoder-block
  "One Transformer encoder block (post-norm, as in the original paper):
      a  = LN(h + MHA(h))                 tokens exchange information
      h' = LN(a + W2 relu(W1 a + b1) + b2)  each token is processed alone
  The residual '+' gives the gradient a direct path around each sub-layer
  (∂(h + f(h))/∂h = I + ∂f/∂h), which is what makes deep stacks trainable —
  the cure for the vanishing gradients of Chapter 23.
  Returns [h' attention-weights]."
  [{:keys [ln1-g ln1-b ln2-g ln2-b w1 b1 w2 b2] :as params} h]
  (let [[att weights] (multi-head-attention params h)
        a (layer-norm (jnp/add h att) ln1-g ln1-b)
        ff (jnp/add (jnp/einsum "nsf,fd->nsd"
                                (nn/relu (jnp/add (jnp/einsum "nsd,df->nsf" a w1) b1))
                                w2)
                    b2)]
    [(layer-norm (jnp/add a ff) ln2-g ln2-b) weights]))

(defn init-transformer
  "Random initial parameters. Matrices ~ N(0, 1/fan-in) (LeCun scaling,
  which keeps the variance of z = W h near that of h); LN gains 1, all
  biases 0. Uses a separate PRNG key per matrix for reproducibility."
  [{:keys [seed pixels d heads ff classes]
    :or {seed 0 pixels 6 d 8 heads 2 ff 16 classes 3}}]
  (let [k (quot d heads)
        mat (fn [i shape fan-in]
              (jnp/multiply (random/normal (random/key (+ seed i)) shape)
                            (/ 1 (js/Math.sqrt fan-in))))]
    {:we (mat 1 [pixels d] pixels)
     :wq (mat 2 [d heads k] d) :wk (mat 3 [d heads k] d) :wv (mat 4 [d heads k] d)
     :wo (mat 5 [heads k d] d)
     :ln1-g (jnp/ones [d]) :ln1-b (jnp/zeros [d])
     :w1 (mat 6 [d ff] d) :b1 (jnp/zeros [ff])
     :w2 (mat 7 [ff d] ff) :b2 (jnp/zeros [d])
     :ln2-g (jnp/ones [d]) :ln2-b (jnp/zeros [d])
     :wc (mat 8 [d classes] d) :bc (jnp/zeros [classes])}))

(defn transformer-param-count
  "Number of scalar parameters, counted from the shapes (sum of sizes)."
  [params]
  (reduce + (map (fn [a] (reduce * (jax/shape a))) (vals params))))

(defn transformer-logits
  "Class scores [N 3] for row-token images x [N S P].
  positional? = false drops the positional encoding (used to demonstrate
  permutation invariance). Returns {:logits .. :weights .. :tokens ..}."
  ([params x] (transformer-logits params x true))
  ([{:keys [we wc bc] :as params} x positional?]
   (let [[_ s _] (jax/shape x)
         d (second (jax/shape we))
         h0 (jnp/einsum "nsp,pd->nsd" x we)
         h0 (if positional? (jnp/add h0 (positional-encoding s d)) h0)
         [h1 weights] (encoder-block params h0)
         pooled (jnp/mean h1 1)]
     {:logits (jnp/add (jnp/matmul pooled wc) bc)
      :weights weights
      :tokens h1})))

(defn transformer-loss
  "Mean softmax cross entropy of the Transformer on (x, one-hot t).
  The mean (not the spreadsheet's sum) keeps the scale independent of N,
  the usual convention with Adam."
  [params x t]
  (jnp/negative
    (jnp/mean (jnp/sum (jnp/multiply t (nn/log-softmax (:logits (transformer-logits params x)) -1))
                       -1))))

(defn- argmax
  "Index of the largest element of a host vector (first one on ties)."
  [xs]
  (reduce (fn [best i] (if (> (nth xs i) (nth xs best)) i best)) 0 (range (count xs))))

(defn train-transformer
  "Trains the row-token Transformer on the 96 CNN images with Adam.

  opts: {:steps 150 :eta 0.01 :seed 0 ...init options}
  Returns {:params .. :history [loss before each step] :accuracy fraction}.
  value-and-grad is JIT-compiled once; Adam state is threaded through the
  loop and the old params/state are disposed every step."
  [{:keys [steps eta] :or {steps 150 eta 0.01} :as opts}]
  (let [{:keys [x t]} (cnn/dataset)
        vg (jax/jit (jax/value-and-grad transformer-loss))
        adam {:eta eta :beta1 0.9 :beta2 0.999 :eps 1e-8}
        params0 (init-transformer opts)]
    (loop [i 0 params params0 state (init-state :adam params0) history []]
      (if (= i steps)
        (let [labels (mapv argmax data/cnn-targets)
              pred (jax/scoped
                     (fn []
                       (mapv argmax
                             (jax/to-clj (:logits (transformer-logits params x))))))
              acc (/ (count (filter true? (map = pred labels))) (count labels))]
          (jax/dispose [x t state])
          {:params params :history history :accuracy acc})
        (let [[c g] (vg params x t)
              [params' state'] (adam-update params g state adam)
              c-host (jax/to-clj c)]
          (jax/dispose [params state c g])
          (recur (inc i) params' state' (conj history c-host)))))))
