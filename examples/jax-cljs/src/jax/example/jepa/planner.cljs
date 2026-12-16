(ns jax.example.jepa.planner
  "Cross-entropy method primitives for JEPA model-predictive control."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.random :as random]))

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

(defn plan
  "Optimizes a full action sequence with deterministic-seed CEM iterations."
  [score-fn initial-mean initial-std options]
  (let [population (get options :population 128)
        elites (get options :elites 16)
        iterations (get options :iterations 5)
        seed (get options :seed 0)
        lower (get options :lower -1)
        upper (get options :upper 1)
        minimum-std (get options :minimum-std 1e-3)
        sample-shape (into [population] (jax/shape initial-mean))]
    (jax/scoped
      (fn []
        (loop [mean initial-mean
               std initial-std
               iteration 0]
          (if (= iteration iterations)
            {:mean mean :std std}
            (let [key (random/key (+ seed iteration))
                  noise (random/normal key sample-shape)
                  candidates (np/clip
                               (np/add mean (np/multiply std noise)) lower upper)
                  costs (score-fn candidates)
                  update (elite-update candidates costs elites minimum-std)]
              (recur (:mean update) (:std update) (inc iteration)))))))))
