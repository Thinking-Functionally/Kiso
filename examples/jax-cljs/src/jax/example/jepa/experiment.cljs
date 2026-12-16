(ns jax.example.jepa.experiment
  "Reference JEPA experiment driver with deterministic restart and cleanup."
  (:require [jax.core :as jax]
            [jax.random :as random]
            [jax.example.jepa.model :as model]
            [jax.example.jepa.training :as training]))

(defn train
  "Trains one fixed stochastic-dynamics batch for the configured step count.

  The returned map contains host-number loss history plus the final caller-owned
  parameter and Adam pytrees. Each iteration derives a new latent epsilon from
  `seed`, executes one autodiff/Adam/EMA step, reads the scalar loss, and disposes
  superseded checkpoints and temporary epsilon tensors. The fixed batch keeps
  the reference experiment small enough for WASM while isolating model behavior;
  a real data loader can replace the four batch inputs without changing the
  checkpoint or training-step contracts."
  [config observations actions next-observations options]
  (let [steps (get options :steps 50)
        seed (get options :seed 0)
        learning-rate (get options :learning-rate 1e-3)
        ema-decay (get options :ema-decay 0.99)
        batch-size (first (jax/shape observations))
        latent-dim (:latent-dim config)
        initial-params (model/init-params config seed)]
    (loop [step 0
           params initial-params
           optimizer (training/adam-init initial-params)
           losses []]
      (if (= step steps)
        {:params params :optimizer optimizer :losses losses}
        (let [epsilon (random/normal (random/key (+ seed 1000 step))
                                     [batch-size latent-dim])
              result (training/train-step
                       params optimizer observations actions next-observations
                       epsilon learning-rate ema-decay)
              value (jax/to-clj (:loss result))]
          (jax/dispose [params optimizer epsilon (:loss result)])
          (recur (inc step) (:params result) (:optimizer result)
                 (conj losses value)))))))
