(ns jax.example.dlmath.dlmath-test
  "Executable claims of the book 《深度學習的數學》.

  Every number the book quotes from the original spreadsheets (2-11, 4-4,
  5-6) is asserted here, and every hand derivation (σ', backprop δ, conv
  gradient) is checked against jax autodiff. Each check is a zero-argument
  function returning true/false; `cases` pairs it with a title and the
  central registry jax.test-suites runs them through Vitest.

  Tolerances: jax-js computes in float32 (≈7 significant digits) while
  Excel uses float64, so spreadsheet values are compared with a relative
  tolerance rather than exact equality."
  (:require [jax.core :as jax]
            [jax.numpy :as jnp]
            [jax.example.dlmath.data :as data]
            [jax.example.dlmath.foundations :as f]
            [jax.example.dlmath.network :as net]
            [jax.example.dlmath.cnn :as cnn]
            [jax.example.dlmath.beyond :as beyond]))

;; |a - b| <= tol (absolute tolerance, for values near a known constant).
(defn- close? [a b tol] (<= (abs (- a b)) tol))
;; |a - b| <= tol * max(1, |b|): relative for large b, absolute near 0.
(defn- rel-close? [a b tol] (<= (abs (- a b)) (* tol (max 1 (abs b)))))

;; Largest element-wise difference between two gradient maps with the
;; same keys; used to compare hand-written backprop with autodiff.
(defn- max-abs-diff
  "Largest |a - b| over all leaves of two gradient pytrees."
  [ga gb]
  (jax/scoped
    (fn []
      (apply max (map (fn [k] (jax/to-clj (jnp/max (jnp/abs (jnp/subtract (ga k) (gb k))))))
                      (keys ga))))))

;; ------------------------------------------------------------ foundations

;; σ(0) = 1/2, σ'(0) = 1/4, and the closed form σ(1-σ) equals jax/grad of σ.
(defn sigmoid-check []
  (jax/scoped
    (fn []
      (let [s (jax/to-clj (f/sigmoid (jnp/array [0 2])))
            ds (jax/to-clj ((jax/grad (fn [x] (jnp/sum (f/sigmoid x)))) (jnp/array [0 2])))
            closed (jax/to-clj (f/sigmoid-prime (jnp/array [0 2])))]
        (and (close? (first s) 0.5 1e-7)
             (close? (first closed) 0.25 1e-7)
             (every? true? (map #(close? %1 %2 1e-6) ds closed)))))))

;; u(x) jumps at 0 and includes 0 in the 'fires' side.
(defn unit-step-check []
  (jax/scoped
    (fn [] (= [0 1 1] (jax/to-clj (f/unit-step (jnp/array [-1 0 3])))))))

;; Equality in Cauchy-Schwarz exactly for parallel vectors (here b = -2a),
;; strict inequality otherwise; cos θ = 1 for same-direction vectors.
(defn cauchy-schwarz-check []
  (jax/scoped
    (fn []
      (let [a (jnp/array [1 2 3])]
        (and (close? 0 (jax/to-clj (f/cauchy-schwarz-gap a (jnp/multiply a -2))) 1e-5)
             (< 0 (jax/to-clj (f/cauchy-schwarz-gap a (jnp/array [3 -1 0]))))
             (close? 1 (jax/to-clj (f/cosine a (jnp/multiply a 4))) 1e-6))))))

;; Finite-difference derivative of σ at 0.7 equals the autodiff derivative.
(defn derivative-check []
  (jax/scoped
    (fn []
      (let [sig (fn [x] (/ 1 (+ 1 (js/Math.exp (- x)))))
            numeric (f/central-difference sig 0.7 1e-4)
            auto (jax/to-clj ((jax/grad f/sigmoid) (jnp/array 0.7)))]
        (close? numeric auto 1e-5)))))

;; Rows 0, 1 and 30 of spreadsheet 2-11 (z = x² + y², start (3, 2), η = 0.1).
(defn gradient-descent-table-check []
  (let [rows (f/gradient-descent-table 31)
        r0 (first rows) r1 (second rows) r30 (last rows)]
    (and (= 31 (count rows))
         (= [3 2 6 4 13] (mapv #(js/Math.round (* 1 (% r0))) [:x :y :gx :gy :z]))
         (close? (:dx r0) -0.6 1e-6)
         (close? (:x r1) 2.4 1e-6)
         (close? (:z r1) 8.32 1e-5)
         (close? (:x r30) 0.003713820117856142 1e-7)
         (close? (:z r30) 1.9922442031256565e-05 1e-9))))

;; Linear prediction vs exact change for a small step from (3, 2).
(defn first-order-check []
  (jax/scoped
    (fn []
      (let [{:keys [predicted actual]}
            (jax/to-clj (f/first-order-change f/bowl (jnp/array [3 2]) (jnp/array [0.01 -0.02])))]
        ;; Δz = 6(0.01) + 4(-0.02) + |Δp|² = -0.02 + 0.0005
        (and (close? predicted -0.02 1e-6)
             (close? actual -0.0195 1e-5))))))

;; Newton's method reaches the bowl's minimum (0, 0) in one step.
(defn newton-check []
  (jax/scoped
    (fn []
      (every? #(close? 0 % 1e-5)
              (jax/to-clj (f/newton-step f/bowl (jnp/array [3 2])))))))

;; ------------------------------------------------------------ 12-3-2 network

;; C_T of the initial 12-3-2 network equals the spreadsheet's first entry.
(defn nn-initial-cost-check []
  (jax/scoped
    (fn []
      (let [{:keys [x t]} (net/dataset)]
        (rel-close? (jax/to-clj (net/cost (net/init-params) x t))
                    (first data/nn-cost-history) 1e-5)))))

;; The hand-derived δ recurrence gives the same gradient as jax/grad.
(defn nn-backprop-equals-autodiff-check []
  (jax/scoped
    (fn []
      (let [{:keys [x t]} (net/dataset)
            p (net/init-params)]
        (< (max-abs-diff (net/backprop p x t) (net/autodiff-grad p x t)) 1e-5)))))

;; 50 full-batch updates reproduce spreadsheet 4-4's whole C_T history and
;; the trained network classifies all 64 images correctly.
(defn nn-history-check []
  (let [{:keys [params history]} (net/train 50)
        ok (and (every? true? (map #(rel-close? %1 %2 1e-3) history data/nn-cost-history))
                (= 1 (net/accuracy params)))]
    (jax/dispose params)
    ok))

;; ------------------------------------------------------------ CNN

;; 6x6 -> conv 4x4 (x3 filters) -> pool 2x2 -> 3 outputs.
(defn cnn-shape-check []
  (jax/scoped
    (fn []
      (let [{:keys [x]} (cnn/dataset)
            {:keys [zF aP aO]} (cnn/forward (cnn/init-params) x)]
        (and (= [96 6 6] (jax/shape x))
             (= [96 3 4 4] (jax/shape zF))
             (= [96 3 2 2] (jax/shape aP))
             (= [96 3] (jax/shape aO)))))))

(defn pool-gradient-rule-check []
  ;; Windows (2x2 blocks):  top-left has a two-way tie (1, 1), top-right and
  ;; bottom-left are all zeros (four-way ties), bottom-right has a single
  ;; maximum 2. Every tied maximum must receive the full gradient 1.
  (jax/scoped
    (fn []
      (let [a (jnp/array [[[[1 1 0 0] [0 0 0 0] [0 0 0 0] [0 0 0 2]]]])
            g ((jax/grad (fn [a] (jnp/sum (cnn/max-pool-spreadsheet-gradient a)))) a)]
        (and (= [[[[1 0] [0 2]]]] (jax/to-clj (cnn/max-pool a)))
             (= [[[[1 0] [0 2]]]] (jax/to-clj (cnn/max-pool-spreadsheet-gradient a)))
             (= [[[[1 1 1 1] [0 0 1 1] [1 1 0 0] [1 1 0 1]]]] (jax/to-clj g)))))))

;; C_T of the initial CNN equals the spreadsheet's first entry.
(defn cnn-initial-cost-check []
  (jax/scoped
    (fn []
      (let [{:keys [x t]} (cnn/dataset)]
        (rel-close? (jax/to-clj (cnn/cost (cnn/init-params) x t))
                    (first data/cnn-cost-history) 1e-5)))))

;; Hand-written CNN backprop (incl. pooling routing and conv gradient)
;; equals jax/grad of the cost.
(defn cnn-backprop-equals-autodiff-check []
  (jax/scoped
    (fn []
      (let [{:keys [x t]} (cnn/dataset)
            p (cnn/init-params)]
        (< (max-abs-diff (cnn/backprop p x t) (cnn/autodiff-grad p x t)) 1e-4)))))

(defn cnn-spreadsheet-history-check []
  ;; With the spreadsheet's copy error re-created, all 50 C_T values match.
  (let [{:keys [params history]} (cnn/train 50 :spreadsheet)
        ok (every? true? (map #(rel-close? %1 %2 1e-3) history data/cnn-cost-history))]
    (jax/dispose params)
    ok))

(defn cnn-correct-training-check []
  ;; Correct backprop agrees with the spreadsheet until its error kicks in
  ;; (entries 1-2), then follows its own path and still learns every image.
  (let [{:keys [params history]} (cnn/train 50 :manual)
        ok (and (every? true? (map #(rel-close? %1 %2 1e-5) (take 2 history) data/cnn-cost-history))
                (not (rel-close? (nth history 2) (nth data/cnn-cost-history 2) 1e-3))
                (< (last history) 0.6)
                (= 1 (cnn/accuracy params)))]
    (jax/dispose params)
    ok))

;; The unseen images of sheet 测试 get the same verdicts as in the spreadsheet,
;; using the parameters after 49 updates (the sheet reads iteration block 50).
(defn nn-test-sheet-check []
  (let [{:keys [params]} (net/train 49)
        ok (= data/nn-test-verdicts (net/predict params data/nn-test-images))]
    (jax/dispose params)
    ok))

;; Same for the CNN: the spreadsheet's output activations for its test image
;; are reproduced, which requires the spreadsheet-faithful training path.
(defn cnn-test-sheet-check []
  (let [{:keys [params]} (cnn/train 49 :spreadsheet)
        out (jax/scoped
              (fn [] (jax/to-clj (:aO (cnn/forward params (jnp/array [data/cnn-test-image]))))))
        ok (and (every? true? (map #(close? %1 %2 2e-3) (first out) data/cnn-test-outputs))
                (= [3] (cnn/predict params [data/cnn-test-image])))]
    (jax/dispose params)
    ok))

;; ------------------------------------------------------------ beyond the book

;; Softmax outputs are distributions, and the simplified output error
;; δ3 = a3 - t gives the same gradient as autodiff of the cross entropy.
(defn ce-backprop-check []
  (jax/scoped
    (fn []
      (let [{:keys [x t]} (net/dataset)
            p (net/init-params)
            row-sums (jax/to-clj (jnp/sum (:a3 (beyond/ce-forward p x)) 1))]
        (and (every? #(close? 1 % 1e-5) row-sums)
             (< (max-abs-diff (beyond/ce-backprop p x t) ((jax/grad beyond/ce-cost) p x t)) 1e-4))))))

(defn- final-cost-and-accuracy [opts]
  (let [{:keys [params history]} (beyond/train-with 50 opts)
        result [(last history) (net/accuracy params)]]
    (jax/dispose params)
    result))

;; The optimiser framework with :sgd reproduces spreadsheet 4-4 exactly,
;; so the optimiser comparison starts from a verified baseline.
(defn optimizer-baseline-check []
  (let [{:keys [params history]} (beyond/train-with 50 {:optimizer :sgd :cost :squared :eta 0.2})]
    (jax/dispose params)
    (every? true? (map #(rel-close? %1 %2 1e-3) history data/nn-cost-history))))

;; Same 50 steps, same start: momentum and Adam reach a far lower C_T than
;; plain gradient descent (≈0.245).
(defn optimizers-check []
  (let [[c-mom a-mom] (final-cost-and-accuracy {:optimizer :momentum :cost :squared :eta 0.2 :beta 0.9})
        [c-adam a-adam] (final-cost-and-accuracy {:optimizer :adam :cost :squared :eta 0.2
                                                  :beta1 0.9 :beta2 0.999 :eps 1e-8})]
    (and (< c-mom 0.01) (< c-adam 0.05) (= 1 a-mom a-adam))))

;; Cross-entropy training also classifies every training image.
(defn cross-entropy-learns-check []
  (= 1 (second (final-cost-and-accuracy {:optimizer :sgd :cost :cross-entropy :eta 0.05}))))

;; 10-layer chain: sigmoid gradients at layer 1 are < 1e-4 of those at layer
;; 10, ReLU with He scaling keeps them within an order of magnitude.
(defn vanishing-gradient-check []
  (let [sig (beyond/deep-chain-grad-norms :sigmoid 10)
        relu (beyond/deep-chain-grad-norms :relu 10)]
    (and (< (/ (first sig) (last sig)) 1e-4)
         (> (/ (first relu) (last relu)) 0.1))))

;; The spreadsheet-trained network still classifies > 95% of the 768
;; one-pixel-flipped variants of the training images.
(defn noise-robustness-check []
  (let [{:keys [params]} (net/train 50)
        acc (beyond/noisy-accuracy params)]
    (jax/dispose params)
    (> acc 0.95)))

;; ------------------------------------------------------------ Transformer

(def ^:private reverse-rows
  "6x6 permutation matrix that reverses the token order."
  (vec (for [i (range 6)] (vec (for [j (range 6)] (if (= j (- 5 i)) 1 0))))))

;; Attention weights are probability distributions over keys, and the
;; parameter count follows from the shapes:
;; 48 + 3*64 + 64 + 4*8 + 128 + 16 + 128 + 8 + 24 + 3 = 643.
(defn attention-basics-check []
  (jax/scoped
    (fn []
      (let [p (beyond/init-transformer {})
            {:keys [x]} (cnn/dataset)
            {:keys [weights logits]} (beyond/transformer-logits p x)
            sums (jax/to-clj (jnp/sum weights -1))]
        (and (= [96 2 6 6] (jax/shape weights))
             (= [96 3] (jax/shape logits))
             (every? #(close? 1 % 1e-5) (flatten sums))
             (= 643 (beyond/transformer-param-count p)))))))

;; Without positional encoding, reversing the tokens reverses the encoder
;; outputs (equivariance) and leaves the pooled logits unchanged
;; (invariance). With positional encoding the logits change.
(defn permutation-check []
  (jax/scoped
    (fn []
      (let [p (beyond/init-transformer {})
            {:keys [x]} (cnn/dataset)
            perm (jnp/array reverse-rows)
            xr (jnp/einsum "st,ntp->nsp" perm x)
            plain (beyond/transformer-logits p x false)
            plain-r (beyond/transformer-logits p xr false)
            diff (fn [a b] (jax/to-clj (jnp/max (jnp/abs (jnp/subtract a b)))))]
        (and (< (diff (jnp/einsum "st,ntd->nsd" perm (:tokens plain)) (:tokens plain-r)) 1e-5)
             (< (diff (:logits plain) (:logits plain-r)) 1e-5)
             (> (diff (:logits (beyond/transformer-logits p x true))
                      (:logits (beyond/transformer-logits p xr true)))
                1e-3))))))

;; LayerNorm with g = 1, b = 0 gives every token mean 0 and variance ≈ 1.
(defn layer-norm-check []
  (jax/scoped
    (fn []
      (let [y (beyond/layer-norm (jnp/array [[1 2 3 4] [10 0 -10 4]]) (jnp/ones [4]) (jnp/zeros [4]))
            means (jax/to-clj (jnp/mean y -1))
            vars (jax/to-clj (jnp/mean (jnp/square y) -1))]
        (and (every? #(close? 0 % 1e-5) means)
             (every? #(close? 1 % 1e-3) vars))))))

;; Adam-trained Transformer: loss falls by more than 10x and every one of the
;; 96 digit images is classified correctly.
(defn transformer-learns-check []
  (let [{:keys [params history accuracy]} (beyond/train-transformer {})]
    (jax/dispose params)
    (and (< (last history) (* 0.1 (first history)))
         (= 1 accuracy))))

(def cases
  [["sigmoid, its closed-form derivative and jax/grad agree" sigmoid-check]
   ["unit step is 1 from zero upwards" unit-step-check]
   ["Cauchy-Schwarz gap vanishes only for parallel vectors" cauchy-schwarz-check]
   ["central difference matches reverse-mode derivative" derivative-check]
   ["gradient descent reproduces spreadsheet 2-11" gradient-descent-table-check]
   ["first-order approximation Δz ≈ ∇z·Δp" first-order-check]
   ["one Newton step solves the quadratic bowl" newton-check]
   ["12-3-2 network: initial C_T equals the spreadsheet" nn-initial-cost-check]
   ["12-3-2 network: hand backprop equals jax/grad" nn-backprop-equals-autodiff-check]
   ["12-3-2 network: 50 updates reproduce spreadsheet 4-4 history" nn-history-check]
   ["CNN layers have the documented shapes" cnn-shape-check]
   ["max-pool gradient follows the spreadsheet tie rule" pool-gradient-rule-check]
   ["CNN: initial C_T equals the spreadsheet" cnn-initial-cost-check]
   ["CNN: hand backprop equals jax/grad" cnn-backprop-equals-autodiff-check]
   ["CNN: re-creating the spreadsheet's copy error reproduces all 50 C_T values" cnn-spreadsheet-history-check]
   ["12-3-2 network: unseen test-sheet images get the spreadsheet's verdicts" nn-test-sheet-check]
   ["CNN: test-sheet image yields the spreadsheet's output activations" cnn-test-sheet-check]
   ["softmax rows sum to 1 and δ3 = a3 - t equals cross-entropy autodiff" ce-backprop-check]
   ["optimizer framework with SGD reproduces spreadsheet 4-4" optimizer-baseline-check]
   ["momentum and Adam beat plain gradient descent in 50 steps" optimizers-check]
   ["softmax + cross-entropy network learns all training images" cross-entropy-learns-check]
   ["sigmoid gradients vanish with depth, ReLU gradients do not" vanishing-gradient-check]
   ["trained network survives single flipped pixels" noise-robustness-check]
   ["Transformer: attention rows sum to 1, shapes and 643 parameters" attention-basics-check]
   ["Transformer: permutation equivariance without positional encoding" permutation-check]
   ["Transformer: layer norm standardises each token" layer-norm-check]
   ["Transformer: Adam training classifies all 96 digit images" transformer-learns-check]
   ["CNN: correct backprop diverges from the spreadsheet only after update 1 and learns" cnn-correct-training-check]])

(defn titles
  "Check titles as a JS array, consumed by test/kiso.test.js."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs check i; anything other than exactly true counts as failure."
  [i]
  (true? ((second (nth cases i)))))
