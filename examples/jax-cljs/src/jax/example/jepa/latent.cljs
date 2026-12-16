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
  "Infers training-time diagonal Gaussian q(z | state, action, next-state).

  The observed target representation is intentionally accepted only here. It
  lets the posterior explain otherwise unpredictable future detail without
  leaking that target into the predictor API used during planning."
  [params state action next-state]
  (gaussian-params params [state action next-state]))

(defn prior
  "Infers planning-time diagonal Gaussian p(z | state, action).

  Unlike `posterior`, this function cannot see the next state. It is therefore
  the only latent distribution used by multi-step imagination and CEM-MPC."
  [params state action]
  (gaussian-params params [state action]))

(defn sample
  "Draws a differentiable diagonal-Gaussian sample with external noise.

  The standard reparameterization z = mean + exp(logvar/2) * epsilon keeps
  gradients flowing through mean and logvar. Supplying epsilon outside the
  function makes seeds, tests, and planner uncertainty scenarios reproducible."
  [distribution epsilon]
  (jax/scoped
    (fn []
      (np/add (:mean distribution)
              (np/multiply epsilon
                           (np/exp (np/multiply 0.5 (:logvar distribution))))))))

(defn gaussian-kl
  "Computes mean KL(q || p) for batches of diagonal Gaussians.

  For each latent feature the exact closed form is 1/2 * [log(var-p/var-q) +
  var-q/var-p + (mean-q-mean-p)^2/var-p - 1]. Values are summed over latent
  features and averaged over the batch, preventing the posterior from carrying
  unlimited target information."
  [posterior prior]
  (jax/scoped
    (fn []
      (let [log-ratio (np/subtract (:logvar prior) (:logvar posterior))
            variance-ratio (np/exp (np/negative log-ratio))
            mean-distance (np/subtract (:mean posterior) (:mean prior))
            mean-term (np/divide (np/square mean-distance)
                                 (np/exp (:logvar prior)))
            per-feature (np/multiply 0.5
                                     (np/add log-ratio variance-ratio
                                             mean-term -1))]
        (np/mean (np/sum per-feature 1))))))
