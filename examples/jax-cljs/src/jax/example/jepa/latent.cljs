(ns jax.example.jepa.latent
  "Gaussian latent distributions for JEPA posterior and prior inference."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.jepa.model :as model]))

(defn- gaussian-params [params features]
  (jax/scoped
    (fn []
      (let [inputs (np/concatenate features 1)]
        {:mean (model/mlp (:mean params) inputs)
         :logvar (model/mlp (:logvar params) inputs)}))))

(defn posterior
  "Training-time q(z | state, action, next-state) inference."
  [params state action next-state]
  (gaussian-params params [state action next-state]))

(defn prior
  "Planning-time p(z | state, action) inference."
  [params state action]
  (gaussian-params params [state action]))

(defn sample
  "Reparameterizes a Gaussian using externally supplied standard noise."
  [distribution epsilon]
  (jax/scoped
    (fn []
      (np/add (:mean distribution)
              (np/multiply epsilon
                           (np/exp (np/multiply 0.5 (:logvar distribution))))))))
