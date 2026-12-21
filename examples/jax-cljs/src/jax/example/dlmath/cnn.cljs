(ns jax.example.dlmath.cnn
  "The convolutional neural network (CNN) that recognises handwritten 1, 2
  and 3 drawn on a 6x6 grid (book chapters 17-20; spreadsheets 5-4
  and 5-6).

  Architecture (N = 96 training images)
  -------------------------------------
    input        x   [N 6 6]      bit patterns
    convolution  zF  [N 3 4 4]    3 filters of 3x3, plus one bias per filter
                 aF  [N 3 4 4]    aF = σ(zF), the 'feature maps'
    max pooling  aP  [N 3 2 2]    max over each non-overlapping 2x2 window
    output       zO  [N 3]        fully connected to the 12 pooled values
                 aO  [N 3]        aO = σ(zO); neuron k 'says digit k+1'

  Parameters
  ----------
    :filters     [3 3 3]     filter f is a 3x3 pattern detector
    :filter-bias [3]
    :w-out       [3 3 2 2]   w-out[k f i j] connects pooled value aP[f i j]
                             to output neuron k
    :b-out       [3]

  Why convolution?  A dense layer would give every pixel its own weight. A
  filter instead slides the SAME 3x3 weights over every position, so a
  stroke is recognised wherever it appears (translation equivariance) and
  the parameter count is tiny (3*9 + 3 here). Pooling then keeps only the
  strongest response in each region, which makes the result tolerant to
  small shifts of the stroke.

  Cost: C_T = Σ_n ½ Σ_k (t_k - aO_k)² (summed, as in the spreadsheet)."
  (:require [jax.core :as jax]
            [jax.lax :as lax]
            [jax.numpy :as jnp]
            [jax.example.dlmath.data :as data]
            [jax.example.dlmath.foundations :as f]))

;; ===================================================================
;; Data and parameters
;; ===================================================================

(defn dataset
  "The 96 training images and one-hot teacher vectors as jax arrays:
  {:x [96 6 6], :t [96 3]}. Caller-owned."
  []
  {:x (jnp/array data/cnn-images)
   :t (jnp/array data/cnn-targets)})

(defn init-params
  "The spreadsheet's initial filters, biases and output weights, one jax
  array per key (see network/init-params for why tree-map is not used)."
  []
  (into {} (map (fn [[k v]] [k (jnp/array v)])) data/cnn-init))

;; ===================================================================
;; Layers
;; ===================================================================

(defn convolve
  "Convolution layer (weighted input of the feature maps):

      zF[n f i j] = Σ_{r,c} F[f r c] · x[n, i+r, j+c] + b[f]

  i.e. place filter f with its top-left corner at (i, j), multiply
  overlapping cells and add them up — the spreadsheet's
  SUMPRODUCT(filter, 3x3 window) + bias. Deep-learning 'convolution' is
  mathematically a cross-correlation (the filter is not flipped).

  'VALID' means the filter never leaves the image, so a 6x6 image and a
  3x3 filter give (6-3+1) x (6-3+1) = 4x4 outputs.

  `lax/conv` expects NCHW layout: images [N C H W] and filters
  [out-channels in-channels kh kw]. Our images have a single channel, so
  both are reshaped to insert that axis; the bias is reshaped to
  [1 F 1 1] so it broadcasts over images and positions."
  [filters bias x]
  (let [[n h w] (jax/shape x)
        [k kh kw] (jax/shape filters)]
    (jnp/add (lax/conv (jnp/reshape x [n 1 h w])
                       (jnp/reshape filters [k 1 kh kw])
                       [1 1] "VALID")
             (jnp/reshape bias [1 k 1 1]))))

(defn- windows
  "Re-views feature maps [N F 4 4] as [N F 2 2 2 2] with axes
  (n, f, row-block, row-in-block, col-block, col-in-block).

  No data moves: a 4x4 map is read as a 2x2 grid of 2x2 windows, so a
  reduction over axes 3 and 5 acts on each pooling window separately."
  [a]
  (let [[n k h w] (jax/shape a)]
    (jnp/reshape a [n k (quot h 2) 2 (quot w 2) 2])))

(defn max-pool
  "2x2 max pooling: aP[n f i j] = max of the window at block (i, j).
  Implemented as two single-axis maxima (inner column axis 5, then inner
  row axis 3) over the `windows` view — the spreadsheet's MAX(2x2 range)."
  [a]
  (jnp/max (jnp/max (windows a) 5) 3))

(defn- pool-mask
  "Routing table of max pooling, shaped like `windows`: 1.0 where an
  activation equals the maximum of its window, else 0.0.

  Ties: if several cells share the maximum, ALL of them get 1. This copies
  the spreadsheet's IF(MAX(window)=a,1,0) rule. With binary images ties are
  common (identical 3x3 patches give identical activations), so the rule
  matters for reproducing the spreadsheet numbers.

  The mask is built from `lax/stop-gradient` values: it describes WHERE the
  gradient goes, it is not itself something to differentiate."
  [a]
  (let [[n k h w] (jax/shape a)
        sa (lax/stop-gradient a)
        m (jnp/reshape (max-pool sa) [n k (quot h 2) 1 (quot w 2) 1])]
    (jnp/astype (jnp/equal (windows sa) m) :float32)))

(defn max-pool-spreadsheet-gradient
  "Max pooling whose forward value equals `max-pool` but whose gradient
  follows the spreadsheet's tie rule (every tied maximum receives the full
  upstream δ). Built with the stop-gradient trick:

      pooled = sg(max) + Σ_window mask ⊙ (a - sg(a))

  Forward: (a - sg(a)) is exactly 0, so pooled = max.
  Backward: sg(...) has zero derivative, so ∂pooled/∂a = mask.

  This shows a general technique: choosing the derivative of an operation
  without writing a custom VJP. jax's own max would instead pick a single
  winner (or split the gradient) among ties."
  [a]
  (let [mask (pool-mask a)
        live (jnp/subtract (windows a) (lax/stop-gradient (windows a)))]
    (jnp/add (lax/stop-gradient (max-pool a))
             (jnp/sum (jnp/sum (jnp/multiply mask live) 5) 3))))

;; ===================================================================
;; Forward pass and cost
;; ===================================================================

(defn forward
  "Forward propagation through conv → σ → pool → dense → σ.

  Returns every intermediate (:zF :aF :aP :zO :aO) because backprop needs
  them. `pool` defaults to the spreadsheet-gradient pooling; pass `max-pool`
  to get jax's own max gradient instead (the forward values are the same).

  The output layer's Σ over all 12 pooled values is one einsum:
      zO[n k] = Σ_{f,i,j} w-out[k f i j] · aP[n f i j] + b-out[k]"
  ([params x] (forward params x max-pool-spreadsheet-gradient))
  ([{:keys [filters filter-bias w-out b-out]} x pool]
   (let [zF (convolve filters filter-bias x)
         aF (f/sigmoid zF)
         aP (pool aF)
         zO (jnp/add (jnp/einsum "nfij,kfij->nk" aP w-out) b-out)
         aO (f/sigmoid zO)]
     {:zF zF :aF aF :aP aP :zO zO :aO aO})))

(defn cost
  "Total squared error C_T = Σ_n ½ Σ_k (t_k - aO_k)² as a jax scalar."
  ([params x t] (cost params x t max-pool-spreadsheet-gradient))
  ([params x t pool]
   (let [{:keys [aO]} (forward params x pool)]
     (jnp/multiply 0.5 (jnp/sum (jnp/square (jnp/subtract t aO)))))))

;; ===================================================================
;; Gradients
;; ===================================================================

(defn backprop
  "Hand-written CNN backpropagation, mirroring spreadsheet 5-6.

  1. Output layer, exactly as in the dense network:
        δO = (aO - t) ⊙ σ'(zO)
        ∂C/∂w-out[k f i j] = Σ_n δO[n k] aP[n f i j],  ∂C/∂b-out = Σ_n δO
  2. Pooling layer has no parameters; its 'δ' is the error arriving at each
     pooled value:
        δP[n f i j] = Σ_k δO[n k] w-out[k f i j]
  3. Convolution layer: the error of pooled value (i, j) is passed only to
     the cell(s) of its window that were the maximum (mask), then multiplied
     by σ' of that cell:
        δF = upsample(δP) ⊙ mask ⊙ σ'(zF)
  4. Filter gradient: each filter weight F[f r c] touched input pixel
     x[n, i+r, j+c] when producing zF[n f i j], hence
        ∂C/∂F[f r c] = Σ_n Σ_{i,j} δF[n f i j] · x[n, i+r, j+c]
     — a correlation of the input with δF. It is computed with one `lax/conv`
     by treating the batch axis as input channels: conv sums over channels
     (n) and positions (i, j) in a single call.
        ∂C/∂b[f] = Σ_{n,i,j} δF[n f i j]

  `upsample(δP)` is a reshape of δP to [N F 2 1 2 1], which broadcasts each
  pooled error over its 2x2 window in the `windows` layout."
  [{:keys [w-out] :as params} x t]
  (let [{:keys [aF aP aO]} (forward params x)
        [n k h w] (jax/shape aF)
        dO (jnp/multiply (jnp/subtract aO t) (jnp/multiply aO (jnp/subtract 1 aO)))
        dP (jnp/einsum "nk,kfij->nfij" dO w-out)
        dF (jnp/reshape
             (jnp/multiply (jnp/multiply (jnp/reshape dP [n k (quot h 2) 1 (quot w 2) 1])
                                         (pool-mask aF))
                           (windows (jnp/multiply aF (jnp/subtract 1 aF))))
             [n k h w])
        [_ xh xw] (jax/shape x)
        ;; lhs [1 N 6 6] (batch as channels), rhs [F N 4 4] -> [1 F 3 3]
        dFilters (lax/conv (jnp/reshape x [1 n xh xw])
                           (jnp/transpose dF [1 0 2 3])
                           [1 1] "VALID")]
    {:filters (jnp/reshape dFilters [k (inc (- xh h)) (inc (- xw w))])
     :filter-bias (jnp/sum (jnp/sum (jnp/sum dF 3) 2) 0)
     :w-out (jnp/einsum "nk,nfij->kfij" dO aP)
     :b-out (jnp/sum dO 0)}))

;; -------------------------------------------------------------------
;; Reproducing a copy error in spreadsheet 5-6
;; -------------------------------------------------------------------
;;
;; Comparing this code with the spreadsheet's 'C的变化历程' table shows that
;; the first update agrees to ~1e-7 but the second does not (11.427 vs
;; 11.280). Diffing the formulas of iteration block 1 against block 2
;; (shifted by the block height of 79 rows) reveals why: from block 2 on,
;; 48 cells of δF are copied wrongly. For every even-numbered image
;; (2, 4, ..., 96; 0-based n = 1, 3, ...), the cell δF2 at row 3, column 2
;; (0-based f=1, i=2, j=1) is written as
;;     ...*IF(MAX(window)=R111,1,0)*R111*(1-R111)
;; i.e. it uses the activation ONE ROW BELOW, aF2[3, 1], instead of
;; aF2[2, 1]. Block 1 is correct, which is why update 1 matches.
;;
;; `backprop-spreadsheet` re-creates exactly that error. With it, the 50
;; C_T values of the spreadsheet are reproduced (to ~1e-14 in float64, to
;; float32 rounding here). `backprop` above stays mathematically correct;
;; the book uses the gap between the two as a lesson in why gradients
;; should always be checked against autodiff.

(defn- one-hot-cell
  "Constant [F H W] array with 1.0 at (f, i, j) and 0.0 elsewhere; used to
  pick out or write into a single cell of every feature map via einsum."
  [[nf h w] [f i j]]
  (jnp/array (vec (for [a (range nf)]
                    (vec (for [b (range h)]
                           (vec (for [c (range w)]
                                  (if (and (= a f) (= b i) (= c j)) 1 0)))))))))

(defn backprop-spreadsheet
  "`backprop` plus the spreadsheet's copy error (see the comment above).

  For odd n (even-numbered images) the δF value at (f=1, i=2, j=1) is
  replaced by
      v[n] = δP[n 1 1 0] · [max(window) = a] · a(1 - a),  a = aF[n 1 3 1]
  and blended in as  δF' = δF ⊙ (1 - Q) + v ⊗ Q,  where Q marks that cell
  for the affected images only. Selections use einsum with one-hot arrays
  because jax arrays are immutable: we build a new δF instead of assigning
  into the old one."
  [{:keys [w-out] :as params} x t]
  (let [{:keys [aF aP aO]} (forward params x)
        [n k h w] (jax/shape aF)
        dO (jnp/multiply (jnp/subtract aO t) (jnp/multiply aO (jnp/subtract 1 aO)))
        dP (jnp/einsum "nk,kfij->nfij" dO w-out)
        dF (jnp/reshape
             (jnp/multiply (jnp/multiply (jnp/reshape dP [n k (quot h 2) 1 (quot w 2) 1])
                                         (pool-mask aF))
                           (windows (jnp/multiply aF (jnp/subtract 1 aF))))
             [n k h w])
        ;; scalars per image picked out with one-hot selectors
        a (jnp/einsum "nfij,fij->n" aF (one-hot-cell [k h w] [1 3 1]))
        dp (jnp/einsum "nfij,fij->n" dP (one-hot-cell [k (quot h 2) (quot w 2)] [1 1 0]))
        mx (jnp/einsum "nfij,fij->n" (max-pool aF) (one-hot-cell [k (quot h 2) (quot w 2)] [1 1 0]))
        v (jnp/multiply (jnp/multiply dp (jnp/astype (jnp/equal mx a) :float32))
                        (jnp/multiply a (jnp/subtract 1 a)))
        odd (jnp/array (mapv #(if (odd? %) 1 0) (range n)))
        q (jnp/einsum "n,fij->nfij" odd (one-hot-cell [k h w] [1 2 1]))
        dF (jnp/add (jnp/multiply dF (jnp/subtract 1 q))
                    (jnp/multiply (jnp/reshape v [n 1 1 1]) q))
        [_ xh xw] (jax/shape x)
        dFilters (lax/conv (jnp/reshape x [1 n xh xw])
                           (jnp/transpose dF [1 0 2 3])
                           [1 1] "VALID")]
    {:filters (jnp/reshape dFilters [k (inc (- xh h)) (inc (- xw w))])
     :filter-bias (jnp/sum (jnp/sum (jnp/sum dF 3) 2) 0)
     :w-out (jnp/einsum "nk,nfij->kfij" dO aP)
     :b-out (jnp/sum dO 0)}))

(def autodiff-grad
  "∂C_T/∂params by reverse-mode autodiff of `cost` (with spreadsheet pooling
  gradient). Must agree with `backprop`; the test suite checks it."
  (jax/grad cost))

;; ===================================================================
;; Training
;; ===================================================================

(defn make-step
  "JIT-compiled full-batch gradient-descent step (params x t) ->
  [next-params C_T-before-update] with learning rate eta. method selects the
  gradient:
    :manual       `backprop` (correct hand-written backprop)
    :autodiff     `autodiff-grad` (jax/grad of `cost`)
    :spreadsheet  `backprop-spreadsheet` (reproduces spreadsheet 5-6,
                  including its copy error from the second update on)
  The spreadsheet's first block is correct, so the :spreadsheet trainer
  uses `backprop` for update 1 — see `train`."
  [method eta]
  (let [grad-fn (case method
                  :manual backprop
                  :autodiff autodiff-grad
                  :spreadsheet backprop-spreadsheet)]
    (jax/jit
      (fn [params x t]
        [(jax/tree-map (fn [p g] (jnp/subtract p (jnp/multiply g eta)))
                       params (grad-fn params x t))
         (cost params x t)]))))

(defn train
  "n full-batch updates from the spreadsheet's initial parameters.
  Returns {:params .. :history [C_T before update 1, 2, ..]}; old params and
  cost arrays are disposed every iteration. The caller owns :params.

  method is :manual (default), :autodiff or :spreadsheet (see make-step).
  For :spreadsheet the first update uses the correct gradient, because the
  spreadsheet's copy error only starts in its second block."
  ([n] (train n :manual))
  ([n method]
   (let [{:keys [x t]} (dataset)
         step (make-step method data/cnn-eta)
         first-step (if (= method :spreadsheet) (make-step :manual data/cnn-eta) step)]
     (loop [i 0 params (init-params) history []]
       (if (= i n)
         (do (jax/dispose [x t])
             {:params params :history history})
         (let [[params' c] ((if (zero? i) first-step step) params x t)
               c-host (jax/to-clj c)]
           (jax/dispose [params c])
           (recur (inc i) params' (conj history c-host))))))))

;; ===================================================================
;; Using the trained network
;; ===================================================================

(defn- argmax
  "Index of the largest element of a host vector (first one on ties)."
  [xs]
  (reduce (fn [best i] (if (> (nth xs i) (nth xs best)) i best)) 0 (range (count xs))))

(defn predict
  "Classifies host 6x6 images: the digit is 1 + index of the output neuron
  that fires most strongly."
  [params images]
  (jax/scoped
    (fn []
      (mapv (fn [row] (inc (argmax row)))
            (jax/to-clj (:aO (forward params (jnp/array images))))))))

(defn accuracy
  "Fraction of the 96 training images classified correctly."
  [params]
  (let [labels (mapv (fn [t] (inc (argmax t))) data/cnn-targets)
        pred (predict params data/cnn-images)]
    (/ (count (filter true? (map = pred labels))) (count pred))))
