(ns jax.example.linreg
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn predict [{:keys [w b]} x]
  (np/add (np/matmul x w) b))

(defn loss [params x y]
  (np/mean (np/square (np/subtract (predict params x) y))))

(def loss-and-grad (jax/value-and-grad loss))

(def train-step
  (jax/jit
    (fn [params x y]
      (let [[value grads] (loss-and-grad params x y)
            next-params (jax/tree-map
                          (fn [p g] (np/subtract p (np/multiply g 0.1)))
                          params
                          grads)]
        [next-params value]))))
