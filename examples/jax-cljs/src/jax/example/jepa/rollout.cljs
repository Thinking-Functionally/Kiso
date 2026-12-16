(ns jax.example.jepa.rollout
  "Recurrent multi-step imagination for JEPA world models."
  (:require [jax.core :as jax]
            [jax.example.jepa.model :as model]))

(defn rollout
  "Rolls a predictor through aligned action and latent sequences."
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
