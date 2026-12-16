(ns jax.example.jepa.model
  "Small encoder-independent JEPA prediction modules.

  Model functions return caller-owned jax-js arrays and dispose their temporary
  intermediates before returning."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn predict-next
  "Predicts the next representation from state and action features."
  [params state action]
  (jax/scoped
    (fn []
      (let [inputs (np/concatenate [state action] 1)]
        (np/add (np/matmul inputs (:w params)) (:b params))))))
