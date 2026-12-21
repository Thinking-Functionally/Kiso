(ns jax.example.dlmath.network
  "The 12-3-2 neural network that recognises handwritten 0 and 1 drawn on a
  4x3 grid (book chapters 2-3 and 11-15; spreadsheets 3-5 and 4-4).

  Architecture
  ------------
    input layer   12 pixels (4 rows x 3 columns, each 0 or 1)
    hidden layer   3 sigmoid neurons
    output layer   2 sigmoid neurons: neuron 1 'says 0', neuron 2 'says 1'

  Shapes (N = 64 training images)
  -------------------------------
    x   [N 4 3]   input bit patterns, kept in image shape
    t   [N 2]     teacher (correct-answer) vectors: 0 -> [1 0], 1 -> [0 1]
    :w2 [3 4 3]   one 4x3 'weight image' per hidden neuron
    :b2 [3]       hidden biases
    :w3 [2 3]     output weights, row k = weights of output neuron k
    :b3 [2]       output biases

  Keeping the hidden weights in image shape [4 3] (instead of flattening to
  12) lets the book draw each hidden neuron's weights as a picture, exactly
  like the spreadsheet does.

  Cost
  ----
  The spreadsheet uses the squared error summed over the whole data set:
      C_T = Σ_n C_n,   C_n = ½ Σ_k (t_k - a3_k)²
  Sum, not mean — the learning rate η = 0.2 was chosen for the sum, so the
  code keeps the sum in order to reproduce the spreadsheet numbers."
  (:require [jax.core :as jax]
            [jax.numpy :as jnp]
            [jax.example.dlmath.data :as data]
            [jax.example.dlmath.foundations :as f]))

;; ===================================================================
;; Data and parameters
;; ===================================================================

(defn teacher
  "Teacher vector for a digit label: 0 -> [1 0], 1 -> [0 1].

  'One-hot' encoding: the output neuron that should fire gets 1, the others
  get 0. This is the same as the spreadsheet's IF(label=0,1,0) and
  IF(label=1,1,0) cells for t1 and t2."
  [label]
  (if (zero? label) [1 0] [0 1]))

(defn dataset
  "The 64 training images and their teacher vectors as jax arrays:
  {:x [64 4 3], :t [64 2]}. The caller owns (and must dispose) both arrays."
  []
  {:x (jnp/array data/nn-images)
   :t (jnp/array (mapv teacher data/nn-labels))})

(defn init-params
  "The spreadsheet's initial weights and biases as jax arrays.

  Each top-level entry becomes ONE array. Note: `jax/tree-map jnp/array`
  would be wrong here, because tree-map treats nested Kiso vectors as
  pytree containers and would turn every single number into its own scalar
  array."
  []
  (into {} (map (fn [[k v]] [k (jnp/array v)])) data/nn-init))

;; ===================================================================
;; Forward pass and cost
;; ===================================================================

(defn forward
  "Forward propagation for the whole batch; returns every intermediate value
  using the book's names:

    z2[n j] = Σ_{r,c} w2[j r c] x[n r c] + b2[j]   weighted input, hidden
    a2      = σ(z2)                                activation, hidden
    z3[n k] = Σ_j w3[k j] a2[n j] + b3[k]          weighted input, output
    a3      = σ(z3)                                network output

  `jnp/einsum` writes each Σ literally: the index letters that disappear on
  the right of '->' are the ones summed over. \"nrc,jrc->nj\" therefore
  means 'for each image n and hidden neuron j, sum over row r and column c'.
  The intermediates are returned (not just a3) because backprop needs them."
  [{:keys [w2 b2 w3 b3]} x]
  (let [z2 (jnp/add (jnp/einsum "nrc,jrc->nj" x w2) b2)
        a2 (f/sigmoid z2)
        z3 (jnp/add (jnp/einsum "nj,kj->nk" a2 w3) b3)
        a3 (f/sigmoid z3)]
    {:z2 z2 :a2 a2 :z3 z3 :a3 a3}))

(defn cost
  "Total squared error C_T = Σ_n ½ Σ_k (t_k - a3_k)² as a jax scalar.

  This is the objective function: a single number that measures how wrong
  the network is on the whole training set. Learning means changing the
  parameters to make it small. Being a scalar function of `params`, it can
  be handed directly to `jax/grad`."
  [params x t]
  (let [{:keys [a3]} (forward params x)]
    (jnp/multiply 0.5 (jnp/sum (jnp/square (jnp/subtract t a3))))))

;; ===================================================================
;; Gradients: hand-written backpropagation vs automatic differentiation
;; ===================================================================

(defn backprop
  "Error backpropagation written out by hand, mirroring spreadsheet 4-4.

  Define the 'unit error' δ = ∂C/∂z of every neuron. Then
    output layer:  δ3 = (a3 - t) ⊙ σ'(z3)
                   — ∂C/∂a3 = (a3 - t) times the local slope of σ
    hidden layer:  δ2 = (δ3 · w3) ⊙ σ'(z2)
                   — each hidden neuron collects the errors of the output
                     neurons it feeds, weighted by the connecting weights
  and the parameter gradients are products of δ with the layer input:
    ∂C/∂w3[k j] = Σ_n δ3[n k] a2[n j]     ∂C/∂b3[k] = Σ_n δ3[n k]
    ∂C/∂w2[j r c] = Σ_n δ2[n j] x[n r c]  ∂C/∂b2[j] = Σ_n δ2[n j]

  Only ONE backward sweep is needed for all parameters: δ3 is computed once
  and reused, δ2 is derived from δ3. That recurrence (a sequence computed
  backwards) is the whole idea of backpropagation.

  σ'(z) is evaluated as a(1 - a), reusing the stored activation instead of
  recomputing exponentials. The result has the same keys as `params`, so it
  can be compared leaf-by-leaf with `autodiff-grad`."
  [{:keys [w3] :as params} x t]
  (let [{:keys [a2 a3]} (forward params x)
        d3 (jnp/multiply (jnp/subtract a3 t) (jnp/multiply a3 (jnp/subtract 1 a3)))
        d2 (jnp/multiply (jnp/einsum "nk,kj->nj" d3 w3)
                         (jnp/multiply a2 (jnp/subtract 1 a2)))]
    {:w2 (jnp/einsum "nj,nrc->jrc" d2 x)
     :b2 (jnp/sum d2 0)
     :w3 (jnp/einsum "nk,nj->kj" d3 a2)
     :b3 (jnp/sum d3 0)}))

(def autodiff-grad
  "∂C_T/∂params computed by reverse-mode automatic differentiation.

  jax records the operations performed by `cost` and runs the chain rule
  backwards through them — mechanically the same algorithm as `backprop`,
  but derived by the machine. The test suite asserts that both agree."
  (jax/grad cost))

;; ===================================================================
;; Training
;; ===================================================================

(defn sgd-update
  "Gradient-descent update applied to every parameter:
      w ← w - η ∂C_T/∂w
  `jax/tree-map` walks params and grads in parallel (same keys, same
  shapes) and applies the update to each pair of leaves."
  [params grads eta]
  (jax/tree-map (fn [p g] (jnp/subtract p (jnp/multiply g eta))) params grads))

(defn make-step
  "Builds a JIT-compiled full-batch training step.

  method  :manual uses `backprop`; :autodiff uses `autodiff-grad`
  eta     learning rate η

  The returned function maps (params x t) to [next-params C_T], where C_T is
  the cost BEFORE the update — the same number the spreadsheet shows at the
  top of each iteration block. `jax/jit` traces the function once and
  compiles it, so later calls skip the per-operation dispatch overhead."
  [method eta]
  (let [grad-fn (if (= method :manual) backprop autodiff-grad)]
    (jax/jit
      (fn [params x t]
        [(sgd-update params (grad-fn params x t) eta)
         (cost params x t)]))))

(defn train
  "Runs n full-batch gradient-descent updates from the spreadsheet's initial
  weights. Returns {:params trained-params :history [C_T ...]} where entry i
  is the cost before update i+1, i.e. the spreadsheet's 'C的变化历程' table.

  Ownership: at each iteration the old params and the cost array are
  disposed after the cost has been copied to the host; only the newest
  params survive. The caller owns the returned :params."
  ([n] (train n :manual))
  ([n method]
   (let [{:keys [x t]} (dataset)
         step (make-step method data/nn-eta)]
     (loop [i 0 params (init-params) history []]
       (if (= i n)
         (do (jax/dispose [x t])
             {:params params :history history})
         (let [[params' c] (step params x t)
               c-host (jax/to-clj c)]
           (jax/dispose [params c])
           (recur (inc i) params' (conj history c-host))))))))

;; ===================================================================
;; Using the trained network
;; ===================================================================

(defn predict
  "Classifies host images (vectors of 4x3 bit patterns): 0 if output neuron 1
  fires more strongly than output neuron 2, else 1 — the spreadsheet's
  判定 rule IF(a3_1 > a3_2, 0, 1). All temporaries are freed by jax/scoped."
  [params images]
  (jax/scoped
    (fn []
      (mapv (fn [[a b]] (if (> a b) 0 1))
            (jax/to-clj (:a3 (forward params (jnp/array images))))))))

(defn accuracy
  "Fraction of the 64 training images classified correctly (1 = all)."
  [params]
  (let [pred (predict params data/nn-images)]
    (/ (count (filter true? (map = pred data/nn-labels))) (count pred))))
