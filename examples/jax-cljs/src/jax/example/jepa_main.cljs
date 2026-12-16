(ns jax.example.jepa-main
  "Browser entry point for the synthetic action-conditioned JEPA reference.

  The page demonstrates the complete small-model loop without claiming to
  reproduce a pretrained large-scale V-JEPA model. It initializes jax-js,
  generates a stochastic transition batch, trains online/target encoders with
  latent inference and VICReg, then plans a bounded action sequence through
  prior-only world-model rollout. All temporary jax-js arrays are disposed."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.jepa.dataset :as dataset]
            [jax.example.jepa.experiment :as experiment]
            [jax.example.jepa.model :as model]
            [jax.example.jepa.planner :as planner]))

(def config
  {:observation-dim 2
   :action-dim 2
   :representation-dim 4
   :latent-dim 2
   :hidden-dim 8})

(defn- element [id]
  (.getElementById js/document id))

(defn- set-text! [id value]
  (set! (.-textContent (element id)) value))

(defn- json [value]
  (.stringify js/JSON (clj->js value) nil 2))

(defn run-demo
  "Runs the bounded synthetic JEPA training and planning experiment.

  The environment is intentionally small: two-dimensional state, two actions,
  a hidden Gaussian transition mode, and an MLP encoder. Those assumptions make
  the formulas and tensor lifecycle visible while preserving the same parameter
  contracts used by future CNN, ViT, video, or hierarchical encoder adapters."
  [backend]
  (let [observations (np/reshape (np/array [-1 1 1 -1]) [2 2])
        actions (np/zeros [2 2])
        hidden-mode (np/array [[0.1 -0.2] [-0.15 0.3]])
        next-observations (dataset/transition observations actions hidden-mode)
        report (experiment/train
                 config observations actions next-observations
                 {:steps 12 :seed 2026 :learning-rate 0.005 :ema-decay 0.95})
        planning-observation (np/array [[0.8 -0.6]])
        goal-observation (np/zeros [1 2])
        current-state (model/mlp (:encoder (:params report)) planning-observation)
        goal (model/mlp (:encoder (:params report)) goal-observation)
        initial-mean (np/zeros [3 2])
        initial-std (np/full [3 2] 0.4)
        plan (planner/world-plan
               (:params report) current-state goal initial-mean initial-std
               {:population 16 :elites 4 :iterations 3 :seed 19
                :lower -1 :upper 1 :minimum-std 1e-3})
        losses (:losses report)
        final-loss (last losses)]
    (set-text! "backend" (name backend))
    (set-text! "status" "Training and prior-only CEM planning complete")
    (set-text! "losses" (json losses))
    (set-text! "final-loss" (.toFixed final-loss 6))
    (set-text! "plan" (json (jax/to-clj (:mean plan))))
    (jax/dispose [observations actions hidden-mode next-observations
                  planning-observation goal-observation
                  (:params report) (:optimizer report)
                  current-state goal initial-mean initial-std plan])))

(defn start []
  (set-text! "status" "Selecting backend...")
  (-> (jax/init-best)
      (.then run-demo)
      (.catch (fn [error]
                (set-text! "status" (str "JEPA demo failed: " error))
                (.error js/console error)))))

(start)
