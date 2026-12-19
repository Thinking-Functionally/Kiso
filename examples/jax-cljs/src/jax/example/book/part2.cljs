(ns jax.example.book.part2
  "Companion code for Part 2: simple RNN, LSTM, GRU and gradients through time.

  A sequence is a Clojure vector of [B d-in] arrays, one per time step, so
  the recurrence is an ordinary reduce and jax/grad can differentiate it."
  (:require [jax.core :as jax]
            [jax.numpy :as jnp]
            [jax.nn :as nn]
            [jax.random :as random]))

(defn- weight [seed shape scale]
  (jnp/multiply (random/normal (random/key seed) shape) scale))

(defn init-rnn [seed d-in d-h]
  {:wx (weight seed [d-in d-h] (js/Math.sqrt (/ 1 d-in)))
   :wh (weight (+ seed 1) [d-h d-h] (js/Math.sqrt (/ 1 d-h)))
   :b (jnp/zeros [d-h])})

(defn rnn-cell
  "h' = tanh(x Wx + h Wh + b)"
  [{:keys [wx wh b]} h x]
  (jnp/tanh (jnp/add (jnp/add (jnp/matmul x wx) (jnp/matmul h wh)) b)))

(defn run-rnn
  "Folds rnn-cell over xs. Returns the vector of all hidden states."
  [params h0 xs]
  (vec (rest (reductions (fn [h x] (rnn-cell params h x)) h0 xs))))

(defn final-state-loss
  "Scalar loss: mean square of the last hidden state. Used for BPTT demos."
  [params h0 xs]
  (jnp/mean (jnp/square (last (run-rnn params h0 xs)))))

(def grad-wrt-inputs
  "Gradient of final-state-loss with respect to every input x_t."
  (jax/grad (fn [xs params h0] (final-state-loss params h0 xs))))

(defn input-grad-norms
  "L2 norm of d loss / d x_t for each t: shows vanishing gradients through time."
  [params h0 xs]
  (mapv (fn [g] (js/Math.sqrt (jax/to-clj (jnp/sum (jnp/square g)))))
        (grad-wrt-inputs (vec xs) params h0)))

(defn init-lstm
  "Gates are packed [input forget cell output] along the last axis."
  [seed d-in d-h]
  {:wx (weight seed [d-in (* 4 d-h)] (js/Math.sqrt (/ 1 d-in)))
   :wh (weight (+ seed 1) [d-h (* 4 d-h)] (js/Math.sqrt (/ 1 d-h)))
   :b (jnp/zeros [(* 4 d-h)])})

(defn lstm-cell
  "Returns [h' c'] with c' = f*c + i*g and h' = o*tanh(c')."
  [{:keys [wx wh b]} [h c] x]
  (let [z (jnp/add (jnp/add (jnp/matmul x wx) (jnp/matmul h wh)) b)
        [i f g o] (jnp/split z 4 -1)
        c' (jnp/add (jnp/multiply (nn/sigmoid f) c)
                    (jnp/multiply (nn/sigmoid i) (jnp/tanh g)))
        h' (jnp/multiply (nn/sigmoid o) (jnp/tanh c'))]
    [h' c']))

(defn init-gru [seed d-in d-h]
  {:wx (weight seed [d-in (* 3 d-h)] (js/Math.sqrt (/ 1 d-in)))
   :wh (weight (+ seed 1) [d-h (* 3 d-h)] (js/Math.sqrt (/ 1 d-h)))
   :b (jnp/zeros [(* 3 d-h)])})

(defn gru-cell
  "h' = (1-z)*h + z*n with update gate z, reset gate r and candidate n."
  [{:keys [wx wh b]} h x]
  (let [[xz xr xn] (jnp/split (jnp/add (jnp/matmul x wx) b) 3 -1)
        [hz hr hn] (jnp/split (jnp/matmul h wh) 3 -1)
        z (nn/sigmoid (jnp/add xz hz))
        r (nn/sigmoid (jnp/add xr hr))
        n (jnp/tanh (jnp/add xn (jnp/multiply r hn)))]
    (jnp/add (jnp/multiply (jnp/subtract 1 z) h) (jnp/multiply z n))))

(defn rnn-param-count [d-in d-h] (+ (* d-in d-h) (* d-h d-h) d-h))
(defn lstm-param-count [d-in d-h] (* 4 (rnn-param-count d-in d-h)))
(defn gru-param-count [d-in d-h] (* 3 (rnn-param-count d-in d-h)))
