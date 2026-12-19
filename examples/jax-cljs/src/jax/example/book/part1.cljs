(ns jax.example.book.part1
  "Companion code for Part 1 of the book: perceptron, MLP, convolution,
  losses, SGD and normalisation.

  Every function is an ordinary Kiso function over jax arrays, so that
  jax/value-and-grad can differentiate it without extra ceremony."
  (:require [jax.core :as jax]
            [jax.lax :as lax]
            [jax.numpy :as jnp]
            [jax.nn :as nn]
            [jax.random :as random]))

(def xor-inputs [[0 0] [0 1] [1 0] [1 1]])
(def xor-labels [[0] [1] [1] [0]])

(defn glorot
  "Glorot-normal weight with variance 2/(fan-in + fan-out)."
  [seed [fan-in fan-out]]
  (jnp/multiply (random/normal (random/key seed) [fan-in fan-out])
                (js/Math.sqrt (/ 2 (+ fan-in fan-out)))))

(defn init-mlp
  "Two-layer MLP parameters: input -> hidden (tanh) -> output (sigmoid)."
  [seed n-in n-hidden n-out]
  {:w1 (glorot seed [n-in n-hidden])
   :b1 (jnp/zeros [n-hidden])
   :w2 (glorot (+ seed 1) [n-hidden n-out])
   :b2 (jnp/zeros [n-out])})

(defn forward
  "p(y=1 | x) for a batch x of shape [B n-in]; result shape [B n-out]."
  [{:keys [w1 b1 w2 b2]} x]
  (let [h (jnp/tanh (jnp/add (jnp/matmul x w1) b1))]
    (nn/sigmoid (jnp/add (jnp/matmul h w2) b2))))

(defn binary-cross-entropy
  "Mean -[y log p + (1-y) log(1-p)], clamped away from 0 and 1."
  [p y]
  (let [p (jnp/clip p 1e-7 (- 1 1e-7))
        pos (jnp/multiply y (jnp/log p))
        neg (jnp/multiply (jnp/subtract 1 y) (jnp/log (jnp/subtract 1 p)))]
    (jnp/negative (jnp/mean (jnp/add pos neg)))))

(defn mlp-loss [params x y]
  (binary-cross-entropy (forward params x) y))

(defn softmax-cross-entropy
  "Mean cross entropy of one-hot targets against logits."
  [logits one-hot-targets]
  (jnp/negative
    (jnp/mean (jnp/sum (jnp/multiply one-hot-targets (nn/log-softmax logits)) -1))))

(def mlp-loss-and-grad (jax/value-and-grad mlp-loss))

(defn make-sgd-step
  "Returns a jitted (params x y) -> [next-params loss] step with a fixed lr."
  [lr]
  (jax/jit
    (fn [params x y]
      (let [[loss grads] (mlp-loss-and-grad params x y)]
        [(jax/tree-map (fn [p g] (jnp/subtract p (jnp/multiply g lr))) params grads)
         loss]))))

(defn train-xor
  "Trains the XOR MLP with SGD; returns {:loss final-loss :pred [[..]]}."
  [{:keys [seed hidden steps lr] :or {seed 3 hidden 8 steps 400 lr 0.8}}]
  (let [x (jnp/array xor-inputs)
        y (jnp/array xor-labels)
        step (make-sgd-step lr)]
    (loop [i 0 params (init-mlp seed 2 hidden 1)]
      (if (= i steps)
        {:loss (jax/to-clj (mlp-loss params x y))
         :pred (jax/to-clj (forward params x))}
        (let [[next-params loss] (step params x y)]
          (jax/dispose [params loss])
          (recur (inc i) next-params))))))

(defn cross-correlate
  "Single-channel 'valid' cross-correlation (what DL libraries call
  convolution). image: [H W], kernel: [kh kw] -> [H-kh+1 W-kw+1]."
  [image kernel]
  (let [[h w] (jax/shape image)
        [kh kw] (jax/shape kernel)
        y (lax/conv (jnp/reshape image [1 1 h w])
                    (jnp/reshape kernel [1 1 kh kw]) [1 1] "VALID")]
    (jnp/reshape y [(inc (- h kh)) (inc (- w kw))])))

(defn conv-output-size
  "floor((n + 2p - k)/s) + 1"
  [n k p s]
  (inc (quot (- (+ n (* 2 p)) k) s)))

(defn conv-param-count [c-in c-out kh kw]
  (+ (* c-out c-in kh kw) c-out))

(defn dense-param-count [n-in n-out]
  (+ (* n-in n-out) n-out))

(defn conv2d
  "NCHW convolution layer. x [N Cin H W], w [Cout Cin kh kw], b [Cout].
  padding is \"VALID\" or \"SAME\"; stride is a pair."
  [x w b stride padding]
  (let [y (lax/conv x w stride padding)]
    (jnp/add y (jnp/reshape b [1 (first (jax/shape b)) 1 1]))))

(defn max-pool-2x2
  "Non-overlapping 2x2 max pooling: [N C H W] -> [N C H/2 W/2]."
  [x]
  (let [[n c h w] (jax/shape x)
        r (jnp/reshape x [n c (quot h 2) 2 (quot w 2) 2])]
    (jnp/max (jnp/max r 5) 3)))

(defn init-cnn
  "conv(1->c-out, 3x3, VALID) -> ReLU -> maxpool 2x2 -> flatten -> dense.
  Input is [N 1 6 6]: conv gives 4x4, pooling gives 2x2."
  [seed c-out n-classes]
  {:kw (jnp/multiply (random/normal (random/key seed) [c-out 1 3 3]) 0.3)
   :kb (jnp/zeros [c-out])
   :w (glorot (+ seed 1) [(* c-out 4) n-classes])
   :b (jnp/zeros [n-classes])})

(defn cnn-logits [{:keys [kw kb w b]} x]
  (let [h (max-pool-2x2 (nn/relu (conv2d x kw kb [1 1] "VALID")))
        [n] (jax/shape h)]
    (jnp/add (jnp/matmul (jnp/reshape h [n -1]) w) b)))

(defn cnn-loss [params x one-hot-y]
  (softmax-cross-entropy (cnn-logits params x) one-hot-y))

(defn make-cnn-step [lr]
  (let [vg (jax/value-and-grad cnn-loss)]
    (jax/jit
      (fn [params x y]
        (let [[loss grads] (vg params x y)]
          [(jax/tree-map (fn [p g] (jnp/subtract p (jnp/multiply g lr))) params grads)
           loss])))))

(defn bar-image
  "6x6 image with a bright vertical (class 0) or horizontal (class 1) bar."
  [class pos]
  (vec (for [r (range 6)]
         (vec (for [c (range 6)]
                (if (= 0 class) (if (= c pos) 1 0) (if (= r pos) 1 0)))))))

(defn bar-dataset
  "All bars at every position: {:x [N 1 6 6] data, :labels [..]}"
  []
  (let [items (for [class [0 1] pos (range 6)] [class pos])]
    {:x (mapv (fn [[c p]] [(bar-image c p)]) items)
     :labels (mapv first items)}))

(defn train-cnn
  "Trains the CNN on the bar dataset; returns {:loss .. :accuracy ..}."
  [{:keys [seed steps lr] :or {seed 5 steps 300 lr 0.3}}]
  (let [{:keys [x labels]} (bar-dataset)
        xs (jnp/array x)
        ys (nn/one-hot (jnp/array labels {:dtype :int32}) 2)
        step (make-cnn-step lr)]
    (loop [i 0 params (init-cnn seed 4 2)]
      (if (= i steps)
        (let [pred (map (fn [row] (if (> (second row) (first row)) 1 0))
                        (jax/to-clj (cnn-logits params xs)))]
          {:loss (jax/to-clj (cnn-loss params xs ys))
           :accuracy (/ (count (filter true? (map = pred labels))) (count labels))})
        (let [[next-params loss] (step params xs ys)]
          (jax/dispose [params loss])
          (recur (inc i) next-params))))))

;; ------------------------------------------------ guide2dl Part-01.cnn stages
;; Three architectures on 28x28 grey images, as in CNN_from_scratch-1/2/3:
;;   1: Conv(8, 5x5) -> Flatten -> Softmax
;;   2: Conv(8, 5x5) -> MaxPool -> Flatten -> Softmax
;;   3: Conv(8, 5x5) -> MaxPool -> Conv(6, 5x5) -> MaxPool -> Flatten -> Softmax

(def cnn-stages
  {1 {:convs [[8 5]] :pool? false}
   2 {:convs [[8 5]] :pool? true}
   3 {:convs [[8 5] [6 5]] :pool? true}})

(defn cnn-summary
  "Pure-data layer table for a stage: [{:layer :shape [C H W] :params n}]
  followed by the flatten/dense rows. Matches the reference summaries."
  [stage n-classes]
  (let [{:keys [convs pool?]} (cnn-stages stage)
        rows (loop [cs convs shape [1 28 28] rows []]
               (if (seq cs)
                 (let [[n k] (first cs)
                       more (rest cs)
                       [c h w] shape
                       cv [n (conv-output-size h k 0 1) (conv-output-size w k 0 1)]
                       rows (conj rows {:layer :conv :shape cv
                                        :params (conv-param-count c n k k)})
                       out (if pool? [n (quot (cv 1) 2) (quot (cv 2) 2)] cv)]
                   (recur more out (if pool? (conj rows {:layer :pool :shape out :params 0}) rows)))
                 (conj rows {:layer :dense :shape [n-classes]
                             :params (dense-param-count (reduce * shape) n-classes)})))]
    rows))

(defn cnn-total-params [stage n-classes]
  (reduce + (map :params (cnn-summary stage n-classes))))

(defn init-cnn-stage [seed stage n-classes]
  (let [{:keys [convs]} (cnn-stages stage)
        dense-in (reduce * (:shape (last (butlast (cnn-summary stage n-classes)))))
        in-ch (cons 1 (map first convs))]
    {:convs (vec (map-indexed
                   (fn [i [[n k] c]]
                     {:w (jnp/multiply (random/normal (random/key (+ seed i)) [n c k k])
                                       (js/Math.sqrt (/ 2 (* c k k))))
                      :b (jnp/zeros [n])})
                   (map vector convs in-ch)))
     :dense {:w (glorot (+ seed 10) [dense-in n-classes]) :b (jnp/zeros [n-classes])}}))

(defn cnn-stage-logits
  "x [N 1 28 28] -> logits [N n-classes]."
  [{:keys [convs dense]} stage x]
  (let [pool? (:pool? (cnn-stages stage))
        h (reduce (fn [h {:keys [w b]}]
                    (let [y (nn/relu (conv2d h w b [1 1] "VALID"))]
                      (if pool? (max-pool-2x2 y) y)))
                  x convs)
        [n] (jax/shape h)]
    (jnp/add (jnp/matmul (jnp/reshape h [n -1]) (:w dense)) (:b dense))))

(defn layer-norm
  "Normalises the last axis to zero mean and unit variance, then applies the
  learned gain and bias."
  [x gain bias]
  (let [mu (jnp/mean x -1 {:keepdims true})
        xc (jnp/subtract x mu)
        var (jnp/mean (jnp/square xc) -1 {:keepdims true})]
    (jnp/add (jnp/multiply (jnp/divide xc (jnp/sqrt (jnp/add var 1e-5))) gain) bias)))
