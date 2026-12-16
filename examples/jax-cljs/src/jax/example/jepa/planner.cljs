(ns jax.example.jepa.planner
  "Cross-entropy method primitives for JEPA model-predictive control."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.random :as random]
            [jax.example.jepa.rollout :as rollout]))

(defn elite-update
  "Fits a diagonal CEM Gaussian to the lowest-cost candidates.

  `costs` and candidate population are sorted by argsort, the first elite-count
  rows are selected, and their per-coordinate mean and std are returned. The
  minimum std prevents premature collapse to a zero-width proposal."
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
  "Optimizes an action-sequence Gaussian with deterministic bounded CEM.

  `score-fn` must map a candidate tensor shaped [population, horizon, action]
  to one cost per row. Each iteration samples standard noise, clips candidate
  actions to [lower, upper], scores them, and replaces mean/std with elite
  statistics. Reusing a stable seed schedule makes this planner reproducible."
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

(defn sequence-cost
  "Scores one action sequence with prior-only JEPA imagination.

  Every predicted representation contributes squared distance to the desired
  representation. A small quadratic action term discourages unnecessarily large
  controls. The function never consults a posterior because planning-time
  observations are unavailable. Returned total cost is caller-owned."
  [params initial-state goal actions action-regularizer]
  (jax/scoped
    (fn []
      (let [predictions (rollout/prior-rollout
                          (:predictor params) (:prior params) initial-state actions)]
        (loop [index 0
               state-cost 0]
          (if (= index (count predictions))
            (np/add state-cost
                    (np/multiply action-regularizer
                                 (np/mean (np/square actions))))
            (recur
              (inc index)
              (np/add state-cost
                      (np/mean (np/square
                                 (np/subtract (nth predictions index) goal)))))))))))

(defn- score-candidates
  [params initial-state goal candidates action-regularizer]
  (jax/scoped
    (fn []
      (let [population (first (jax/shape candidates))]
        (np/stack
          (loop [index 0
                 scores []]
            (if (= index population)
              scores
              (let [actions (np/call "take" candidates index 0)]
                (recur
                  (inc index)
                  (conj scores
                        (sequence-cost params initial-state goal
                                      actions action-regularizer)))))))))))

(defn world-plan
  "Runs bounded CEM-MPC in a trained JEPA representation space.

  CEM samples action sequences, `score-candidates` repeatedly imagines each
  sequence through the prior/predictor world model, and elite statistics refine
  the Gaussian. `options` accepts the same population, elite, iteration, seed,
  bound, and minimum-std keys as `plan`, plus `:action-regularizer`. No future
  observation reaches the planning model."
  [params initial-state goal initial-mean initial-std options]
  (let [action-regularizer (get options :action-regularizer 0.01)]
    (plan
      (fn [candidates]
        (score-candidates params initial-state goal candidates action-regularizer))
      initial-mean initial-std options)))
