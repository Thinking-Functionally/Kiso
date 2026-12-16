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

(defn adam-init
  "Creates Adam first/second moments with the same shape as the parameters."
  [params]
  (jax/scoped
    (fn []
      {:first-moment (jax/tree-map np/zeros-like params)
       :second-moment (jax/tree-map np/zeros-like params)
       :step 0})))

(defn adam-step
  "Applies one Adam update to a parameter pytree."
  ([params gradients state learning-rate]
   (adam-step params gradients state learning-rate 0.9 0.999 1e-8))
  ([params gradients state learning-rate beta1 beta2 epsilon]
   (jax/scoped
     (fn []
       (let [step (inc (:step state))
             correction1 (- 1 (js/Math.pow beta1 step))
             correction2 (- 1 (js/Math.pow beta2 step))
             first (jax/tree-map
                     (fn [previous gradient]
                       (np/add (np/multiply beta1 previous)
                               (np/multiply (- 1 beta1) gradient)))
                     (:first-moment state) gradients)
             second (jax/tree-map
                      (fn [previous gradient]
                        (np/add (np/multiply beta2 previous)
                                (np/multiply (- 1 beta2) (np/square gradient))))
                      (:second-moment state) gradients)
             next-params (jax/tree-map
                           (fn [parameter first-moment second-moment]
                             (let [mean (np/divide first-moment correction1)
                                   variance (np/divide second-moment correction2)]
                               (np/subtract
                                 parameter
                                 (np/divide (np/multiply learning-rate mean)
                                            (np/add (np/sqrt variance) epsilon)))))
                           params first second)]
         {:params next-params
          :state {:first-moment first
                  :second-moment second
                  :step step}})))))

(def loss-and-grad (jax/value-and-grad loss))

(defn train-step
  "Runs JEPA autodiff, Adam, and EMA target refresh as one synchronous step."
  [params optimizer observations actions next-observations epsilon
   learning-rate ema-decay]
  (jax/scoped
    (fn []
      (let [[value gradients] (loss-and-grad
                                params observations actions
                                next-observations epsilon)
            updated (adam-step params gradients optimizer learning-rate)
            updated-params (:params updated)
            target (ema-update (:target updated-params)
                               (:encoder updated-params)
                               ema-decay)]
        {:params (assoc updated-params :target target)
         :optimizer (:state updated)
         :loss value}))))
