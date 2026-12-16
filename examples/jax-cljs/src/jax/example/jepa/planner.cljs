(ns jax.example.jepa.planner
  "Cross-entropy method primitives for JEPA model-predictive control."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn elite-update
  "Fits CEM mean/std to the lowest-cost candidates."
  ([candidates costs elite-count]
   (elite-update candidates costs elite-count 1e-3))
  ([candidates costs elite-count minimum-std]
   (when-not (<= 1 elite-count (first (jax/shape candidates)))
     (throw (js/Error. "CEM elite count must fit the candidate population")))
   (jax/scoped
     (fn []
       (let [order (np/call "argsort" costs)
             elite-order (np/call "take" order (np/arange elite-count))
             elites (np/call "take" candidates elite-order 0)
             mean (np/mean elites 0)
             std (np/maximum minimum-std (np/std elites 0))]
         {:mean mean :std std})))))
