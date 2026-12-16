(ns jax.example.jepa.training
  "JEPA optimizer and exponential moving-average training operations."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn ema-update
  "Returns target parameters moved toward online parameters by 1-decay."
  [target online decay]
  (jax/scoped
    (fn []
      (jax/tree-map
        (fn [target-value online-value]
          (np/add (np/multiply decay target-value)
                  (np/multiply (np/subtract 1 decay) online-value)))
        target
        online))))
