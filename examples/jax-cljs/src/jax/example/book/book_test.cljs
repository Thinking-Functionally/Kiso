(ns jax.example.book.book-test
  "Kiso assertions for the book's companion code. Vitest is only the host."
  (:require [jax.core :as jax]
            [jax.numpy :as jnp]
            [jax.example.book.part1 :as p1]
            [jax.example.book.part2 :as p2]
            [jax.example.book.part3 :as p3]
            [jax.example.book.part4 :as p4]))

(defn- host [x] (jax/to-clj x))
(defn- close? [a b tol] (< (abs (- a b)) tol))

(defn xor-learns-check []
  (let [{:keys [loss pred]} (p1/train-xor {})]
    (and (< loss 0.05)
         (every? true? (map (fn [[p] y] (= y (if (> p 0.5) 1 0)))
                            pred [0 1 1 0])))))

(defn max-pool-check []
  (jax/scoped
    (fn []
      (let [x (jnp/array [[[[1 2 5 6] [3 4 7 8] [0 0 1 1] [0 9 1 2]]]])]
        (= [[[[4 8] [9 2]]]] (host (p1/max-pool-2x2 x)))))))

(defn cnn-shape-check []
  (jax/scoped
    (fn []
      (let [params (p1/init-cnn 1 4 2)
            x (jnp/zeros [3 1 6 6])]
        (and (= [3 2] (jax/shape (p1/cnn-logits params x)))
             (= [3 4 4 4] (jax/shape (p1/conv2d x (:kw params) (:kb params) [1 1] "VALID"))))))))

(defn cnn-learns-check []
  (let [{:keys [loss accuracy]} (p1/train-cnn {})]
    (and (< loss 0.1) (= 1 accuracy))))

(defn cnn-stages-check []
  (jax/scoped
    (fn []
      (and (= [46298 11738 2384] (mapv #(p1/cnn-total-params % 10) [1 2 3]))
           (= [8 24 24] (:shape (first (p1/cnn-summary 1 10))))
           (= [6 4 4] (:shape (nth (p1/cnn-summary 3 10) 3)))
           (every? (fn [s]
                     (= [2 10] (jax/shape
                                 (p1/cnn-stage-logits (p1/init-cnn-stage 1 s 10) s
                                                      (jnp/zeros [2 1 28 28])))))
                   [1 2 3])))))

(defn conv-backprop-check []
  ;; dL/dK = cross-correlation of the input with dL/dy
  (jax/scoped
    (fn []
      (let [x (jnp/array [[1 2 3] [4 5 6] [7 8 9]])
            k (jnp/array [[1 0] [0 1]])
            dy (jnp/array [[1 2] [3 4]])
            g ((jax/grad (fn [k] (jnp/sum (jnp/multiply (p1/cross-correlate x k) dy)))) k)]
        (= (host g) (host (p1/cross-correlate x dy)))))))

(defn cross-correlation-check []
  (jax/scoped
    (fn []
      (= [[10]] (host (p1/cross-correlate (jnp/array [[1 2] [3 4]])
                                          (jnp/array [[1 1] [1 1]])))))))

(defn conv-size-check []
  (and (= 5 (p1/conv-output-size 7 3 0 1))
       (= 4 (p1/conv-output-size 7 3 1 2))
       (= 30 (p1/conv-param-count 1 3 3 3))))

(defn layer-norm-check []
  (jax/scoped
    (fn []
      (let [y (p1/layer-norm (jnp/array [[1 2 3 4]]) (jnp/ones [4]) (jnp/zeros [4]))]
        (close? 0 (host (jnp/mean y)) 1e-5)))))

(defn rnn-shape-check []
  (jax/scoped
    (fn []
      (let [params (p2/init-rnn 1 3 5)
            xs (vec (repeat 4 (jnp/ones [2 3])))
            hs (p2/run-rnn params (jnp/zeros [2 5]) xs)]
        (and (= 4 (count hs)) (= [2 5] (jax/shape (last hs))))))))

(defn bptt-check []
  (jax/scoped
    (fn []
      (let [params (p2/init-rnn 1 3 5)
            norms (p2/input-grad-norms params (jnp/zeros [1 5])
                                       (vec (repeat 6 (jnp/ones [1 3]))))]
        (and (= 6 (count norms)) (every? js/Number.isFinite norms))))))

(defn gated-cells-check []
  (jax/scoped
    (fn []
      (let [x (jnp/ones [2 3])
            [h c] (p2/lstm-cell (p2/init-lstm 1 3 4) [(jnp/zeros [2 4]) (jnp/zeros [2 4])] x)
            g (p2/gru-cell (p2/init-gru 1 3 4) (jnp/zeros [2 4]) x)]
        (= [2 4] (jax/shape h) (jax/shape c) (jax/shape g))))))

(defn param-count-check []
  (and (= 60 (p2/rnn-param-count 3 6)) (= 240 (p2/lstm-param-count 3 6))))

(defn bigram-check []
  (let [sents (map :target p3/corpus)
        counts (p3/bigram-counts sents)]
    (and (= 1/2 (p3/bigram-prob counts "<bos>" "i"))
         (= 1 (p3/bigram-prob counts "like" "learning"))
         (close? 2 (p3/perplexity [(js/Math.log 0.5) (js/Math.log 0.5)]) 1e-9))))

(defn masked-loss-check []
  (jax/scoped
    (fn []
      (let [logits (jnp/zeros [1 3 4])
            l (host (p3/masked-cross-entropy logits (jnp/array [[1 2 0]] {:dtype :int32})))]
        (close? (js/Math.log 4) l 1e-5)))))

(defn attention-check []
  (jax/scoped
    (fn []
      (let [q (jnp/ones [1 1 3 2])
            mask (p4/causal-mask 3)
            [_ w] (p4/attention q q q mask)
            w (host w)
            row0 (get-in w [0 0 0])
            row2 (get-in w [0 0 2])]
        (and (close? 1 (first row0) 1e-5)
             (close? 0 (second row0) 1e-5)
             (close? 1 (reduce + row2) 1e-5))))))

(defn positional-check []
  (jax/scoped
    (fn []
      (let [pe (host (p4/sinusoidal-encoding 3 4))]
        (and (= [0 1 0 1] (mapv #(js/Math.round %) (first pe))))))))

(def vocab (p3/build-vocab (mapcat (juxt :source :target) p3/corpus)))

(defn batch []
  (let [src (p3/pad (mapv #(p3/encode vocab (:source %)) p3/corpus))
        tgt (p3/pad (mapv #(p3/encode vocab (concat ["<bos>"] (:target %) ["<eos>"])) p3/corpus))]
    {:src src
     :tgt-in (mapv #(vec (butlast %)) tgt)
     :tgt-out (mapv #(vec (rest %)) tgt)}))

(defn transformer-trains-check []
  (let [{:keys [src tgt-in tgt-out]} (batch)
        params (p4/init-transformer {:vocab (count vocab) :d 16 :ff 32 :seed 7})
        before (jax/scoped #(p4/loss params 2 src tgt-in tgt-out))
        before (host before)]
    (loop [i 0 p params last-loss before]
      (if (= i 60)
        (and (js/Number.isFinite last-loss) (< last-loss (* 0.5 before)))
        (let [[p' l] (p4/train-step p 2 src tgt-in tgt-out 0.1)
              v (host l)]
          (jax/dispose [p l])
          (recur (inc i) p' v))))))

(def cases
  [["trains a 2-layer MLP to solve XOR" xor-learns-check]
   ["computes a hand-checkable cross-correlation" cross-correlation-check]
   ["max pooling keeps the strongest response per window" max-pool-check]
   ["CNN layers produce the documented shapes" cnn-shape-check]
   ["guide2dl CNN stages 1-3 match reference shapes and parameter counts" cnn-stages-check]
   ["conv kernel gradient equals correlation of input with upstream gradient" conv-backprop-check]
   ["a small CNN separates vertical from horizontal bars" cnn-learns-check]
   ["computes convolution output sizes and parameter counts" conv-size-check]
   ["layer norm centres its last axis" layer-norm-check]
   ["RNN unrolls to one state per step" rnn-shape-check]
   ["BPTT yields one finite gradient per input" bptt-check]
   ["LSTM and GRU cells keep [B d] shape" gated-cells-check]
   ["recurrent parameter counts follow gate multiples" param-count-check]
   ["bigram probabilities and perplexity" bigram-check]
   ["masked cross entropy ignores padding" masked-loss-check]
   ["causal attention rows sum to 1 and hide the future" attention-check]
   ["sinusoidal encoding starts at sin 0, cos 0" positional-check]
   ["tiny Transformer loss halves in 60 SGD steps" transformer-trains-check]])

(defn titles [] (to-array (mapv first cases)))

(defn run-check [i] (true? ((second (nth cases i)))))
