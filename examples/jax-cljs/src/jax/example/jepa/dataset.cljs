(ns jax.example.jepa.dataset
  "Synthetic stochastic dynamics used to validate JEPA world modeling."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn transition
  "Computes a bounded next state from state, action, and hidden stochastic state."
  [state action latent]
  (jax/scoped
    (fn []
      (np/tanh
        (np/add state (np/multiply 0.35 action) latent)))))

(defn cost
  "Quadratic state and action cost for the planning benchmark."
  [state goal action]
  (jax/scoped
    (fn []
      (np/add (np/mean (np/square (np/subtract state goal)))
              (np/multiply 0.01 (np/mean (np/square action)))))))
