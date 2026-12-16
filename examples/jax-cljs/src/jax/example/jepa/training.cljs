(ns jax.example.jepa.training
  "JEPA optimizer and exponential moving-average training operations."
  (:require [jax.core :as jax]
            [jax.lax :as lax]
            [jax.numpy :as np]
            [jax.example.jepa.latent :as latent]
            [jax.example.jepa.losses :as losses]
            [jax.example.jepa.model :as model]))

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

(defn loss
  "Complete one-step JEPA loss: representation, anti-collapse, and latent KL."
  ([params observations actions next-observations epsilon]
   (loss params observations actions next-observations epsilon {:kl 0.01}))
  ([params observations actions next-observations epsilon weights]
   (jax/scoped
     (fn []
       (let [online-state (model/mlp (:encoder params) observations)
             target-state (lax/stop-gradient
                            (model/mlp (:target params) next-observations))
             posterior (latent/posterior (:posterior params)
                                         online-state actions target-state)
             prior (latent/prior (:prior params) online-state actions)
             latent-sample (latent/sample posterior epsilon)
             prediction (model/predict-next
                          (:predictor params) online-state actions latent-sample)
             representation-loss (losses/representation-loss prediction target-state)
             latent-loss (latent/gaussian-kl posterior prior)]
         (np/add (:total representation-loss)
                 (np/multiply (:kl weights) latent-loss)))))))
