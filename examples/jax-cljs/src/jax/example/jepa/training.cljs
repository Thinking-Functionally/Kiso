(ns jax.example.jepa.training
  "JEPA optimizer and exponential moving-average training operations."
  (:require [jax.core :as jax]
            [jax.lax :as lax]
            [jax.numpy :as np]
            [jax.example.jepa.latent :as latent]
            [jax.example.jepa.losses :as losses]
            [jax.example.jepa.model :as model]))

(defn ema-update
  "Returns a slowly moving target copy of the encoder pytree.

  Every target leaf becomes decay * target + (1-decay) * online. The function
  is non-mutating and shape-checked by jax-js, and it intentionally updates only
  EMA target parameters after the optimizer step rather than autograd output."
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
  "Computes the complete one-step action-conditioned JEPA objective.

  Online observations and EMA next observations are encoded, with the latter
  passed through stop-gradient. A target-conditioned posterior supplies z for
  training while a target-free prior supplies the KL baseline. The predictor is
  scored in representation space and combined with variance, covariance, and KL
  terms. The posterior is never returned to or used by planning rollout."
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

(defn clip-gradients
  "Scales a gradient pytree so its global L2 norm does not exceed the cap.

  Every parameter leaf contributes its squared sum to one global norm. A norm
  below the cap is unchanged up to numerical epsilon; larger norms scale every
  leaf by the same factor, preserving gradient direction across submodules."
  [gradients maximum-norm]
  (jax/scoped
    (fn []
      (let [squared-norms (mapv #(np/sum (np/square %)) (jax/leaves gradients))
            total-square (reduce np/add squared-norms)
            norm (np/sqrt total-square)
            scale (np/minimum 1
                              (np/divide maximum-norm (np/add norm 1e-12)))]
        (jax/tree-map #(np/multiply scale %) gradients)))))

(defn adam-init
  "Creates checkpointable Adam moment trees matching all parameter leaves.

  First moments, second moments, and arrays under nested maps/vectors have the
  same shape as `params`; `:step` is a host integer used for bias correction.
  No reference to the input parameter arrays is retained."
  [params]
  (jax/scoped
    (fn []
      {:first-moment (jax/tree-map np/zeros-like params)
       :second-moment (jax/tree-map np/zeros-like params)
       :step 0})))

(defn adam-step
  "Applies one bias-corrected Adam update to arbitrary parameter pytrees.

  The 4-argument form uses beta1=0.9, beta2=0.999, epsilon=1e-8. Gradients and
  moments are mapped leaf-by-leaf, so this works for encoder, predictor, latent,
  and cost subtrees without JavaScript-specific optimizer code. The result owns
  both the next parameter tree and the next optimizer state."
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
  "Runs differentiable loss, gradient clipping, Adam, and EMA refresh.

  `loss-and-grad` differentiates only the `params` pytree; the EMA target receives
  zero gradient from stop-gradient. The default global norm cap is 5. Clipped
  gradients feed Adam, then the target encoder moves toward the updated online
  encoder. Returned :loss, :params, and :optimizer are caller-owned checkpoints."
  ([params optimizer observations actions next-observations epsilon
    learning-rate ema-decay]
   (train-step params optimizer observations actions next-observations epsilon
               learning-rate ema-decay 5))
  ([params optimizer observations actions next-observations epsilon
    learning-rate ema-decay maximum-gradient-norm]
   (jax/scoped
     (fn []
       (let [[value gradients] (loss-and-grad
                                 params observations actions
                                 next-observations epsilon)
             clipped (clip-gradients gradients maximum-gradient-norm)
             updated (adam-step params clipped optimizer learning-rate)
             updated-params (:params updated)
             target (ema-update (:target updated-params)
                                (:encoder updated-params)
                                ema-decay)]
         {:params (assoc updated-params :target target)
          :optimizer (:state updated)
          :loss value})))))
