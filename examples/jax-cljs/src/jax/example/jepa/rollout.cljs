(ns jax.example.jepa.rollout
  "Recurrent multi-step imagination for JEPA world models."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.jepa.latent :as latent]
            [jax.example.jepa.model :as model]))

(defn rollout
  "Rolls a predictor through aligned, externally supplied action/latent lists.

  This low-level function is useful for teacher-forced tests and posterior-based
  training trajectories. It verifies equal horizons, feeds each prediction into
  the next predictor call, and returns a vector in chronological order."
  [params initial-state actions latents]
  (when-not (= (count actions) (count latents))
    (throw (js/Error. "Rollout action and latent horizons must match")))
  (jax/scoped
    (fn []
      (loop [state initial-state
             index 0
             predictions []]
        (if (= index (count actions))
          predictions
          (let [next-state (model/predict-next
                             params state (nth actions index) (nth latents index))]
            (recur next-state (inc index) (conj predictions next-state))))))))

(defn prior-rollout
  "Imagines a trajectory using p(z | state, action), never the posterior.

  `actions` is shaped [horizon, action-dim]. With four arguments the prior mean
  is used for deterministic planning. Supplying aligned epsilon rows switches
  to Gaussian reparameterized samples, enabling explicit uncertainty rollouts.
  Each predicted representation becomes the next state, and every temporary
  action slice is disposed while the returned trajectory stays caller-owned."
  ([predictor-params prior-params initial-state actions]
   (prior-rollout predictor-params prior-params initial-state actions nil))
  ([predictor-params prior-params initial-state actions epsilons]
   (jax/scoped
     (fn []
       (let [horizon (first (jax/shape actions))]
         (loop [state initial-state
                index 0
                predictions []]
           (if (= index horizon)
             predictions
             (let [action (np/expand-dims (np/call "take" actions index 0) 0)
                   distribution (latent/prior prior-params state action)
                   z (if (nil? epsilons)
                       (:mean distribution)
                       (latent/sample
                         distribution
                         (np/expand-dims (np/call "take" epsilons index 0) 0)))
                   prediction (model/predict-next predictor-params state action z)]
               (recur prediction (inc index) (conj predictions prediction))))))))))
