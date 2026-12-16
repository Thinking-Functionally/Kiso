(ns jax.example.jepa.model
  "Small encoder-independent JEPA prediction modules.

  Model functions return caller-owned jax-js arrays and dispose their temporary
  intermediates before returning."
  (:require [jax.core :as jax]
            [jax.nn :as nn]
            [jax.numpy :as np]))

(defn- dense [params inputs]
  (np/add (np/matmul inputs (:w params)) (:b params)))

(defn mlp
  "Applies ReLU hidden layers and a linear output layer."
  [params inputs]
  (jax/scoped
    (fn []
      (loop [x inputs
             remaining (:layers params)]
        (let [output (dense (first remaining) x)
              tail (rest remaining)]
          (if (empty? tail)
            output
            (recur (nn/relu output) tail)))))))

(defn predict-next
  "Predicts a representation from state, action, and optional latent inputs."
  ([params state action]
   (predict-next params state action nil))
  ([params state action latent]
   (jax/scoped
     (fn []
       (let [inputs (if (nil? latent)
                      (np/concatenate [state action] 1)
                      (np/concatenate [state action latent] 1))]
         (np/add (np/matmul inputs (:w params)) (:b params)))))))
