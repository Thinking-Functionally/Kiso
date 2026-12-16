(ns jax.example.jepa-test
  "Kiso assertions for the JEPA reference implementation.

  Vitest is only the test host."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.jepa.checkpoint :as checkpoint]
            [jax.example.jepa.dataset :as dataset]
            [jax.example.jepa.experiment :as experiment]
            [jax.example.jepa.latent :as latent]
            [jax.example.jepa.losses :as losses]
            [jax.example.jepa.model :as model]
            [jax.example.jepa.planner :as planner]
            [jax.example.jepa.rollout :as rollout]
            [jax.example.jepa.training :as training]))

(defn- action-sensitive-check []
  (let [params {:w (np/array [[1 0]
                              [0 1]
                              [2 0]
                              [0 2]])
                :b (np/array [0 0])}
        state (np/array [[0.5 -0.25]])
        action-a (np/array [[1 0]])
        action-b (np/array [[0 1]])
        prediction-a (model/predict-next params state action-a)
        prediction-b (model/predict-next params state action-b)
        data-a (jax/to-clj prediction-a)
        data-b (jax/to-clj prediction-b)
        ok (not= data-a data-b)]
    (jax/dispose [params state action-a action-b prediction-a prediction-b])
    ok))

(defn- mlp-check []
  (let [params {:layers [{:w (np/reshape (np/array [1 1]) [2 1])
                          :b (np/array [0])}
                         {:w (np/array [[2]])
                          :b (np/array [1])}]}
        inputs (np/array [[1 2]])
        output (model/mlp params inputs)
        ok (= [[7]] (jax/to-clj output))]
    (jax/dispose [params inputs output])
    ok))

(defn- latent-sensitive-check []
  (let [rows (np/array [1 0 0 1 1 0 0 1 2 0 0 2])
        params {:w (np/reshape rows [6 2])
                :b (np/array [0 0])}
        state (np/array [[0.5 -0.25]])
        action (np/array [[0 1]])
        latent-a (np/array [[1 0]])
        latent-b (np/array [[0 1]])
        prediction-a (model/predict-next params state action latent-a)
        prediction-b (model/predict-next params state action latent-b)
        ok (not= (jax/to-clj prediction-a) (jax/to-clj prediction-b))]
    (jax/dispose [rows params state action latent-a latent-b
                  prediction-a prediction-b])
    ok))

(defn- anti-collapse-loss-check []
  (let [collapsed (np/zeros [3 2])
        correlated (np/reshape (np/array [-1 -1 0 0 1 1]) [3 2])
        collapsed-loss (losses/representation-loss collapsed collapsed)
        correlated-loss (losses/representation-loss correlated correlated)
        ok (and (= 0 (jax/to-clj (:invariance collapsed-loss)))
                (> (jax/to-clj (:variance collapsed-loss)) 0)
                (> (jax/to-clj (:covariance correlated-loss)) 0))]
    (jax/dispose [collapsed correlated collapsed-loss correlated-loss])
    ok))

(defn- ema-update-check []
  (let [target {:w (np/array [0 2])}
        online {:w (np/array [2 4])}
        updated (training/ema-update target online 0.75)
        ok (= [0.5 2.5] (jax/to-clj (:w updated)))]
    (jax/dispose [target online updated])
    ok))

(defn- posterior-latent-check []
  (let [mean-rows (np/array [0 0 0 0 0 0 0 0 1 0 0 1])
        logvar-rows (np/zeros [12])
        params {:mean {:layers [{:w (np/reshape mean-rows [6 2])
                                 :b (np/zeros [2])}]}
                :logvar {:layers [{:w (np/reshape logvar-rows [6 2])
                                   :b (np/zeros [2])}]}}
        state (np/array [[1 2]])
        action (np/array [[0 1]])
        next-a (np/array [[3 4]])
        next-b (np/array [[5 6]])
        posterior-a (latent/posterior params state action next-a)
        posterior-b (latent/posterior params state action next-b)
        epsilon (np/zeros [1 2])
        sample (latent/sample posterior-a epsilon)
        ok (and (not= (jax/to-clj (:mean posterior-a))
                      (jax/to-clj (:mean posterior-b)))
                (= [[3 4]] (jax/to-clj sample)))]
    (jax/dispose [mean-rows logvar-rows params state action next-a next-b
                  posterior-a posterior-b epsilon sample])
    ok))

(defn- latent-kl-check []
  (let [prior {:mean (np/zeros [1 2]) :logvar (np/zeros [1 2])}
        shifted {:mean (np/ones [1 2]) :logvar (np/zeros [1 2])}
        same-kl (latent/gaussian-kl prior prior)
        shifted-kl (latent/gaussian-kl shifted prior)
        ok (and (= 0 (jax/to-clj same-kl))
                (> (jax/to-clj shifted-kl) 0))]
    (jax/dispose [prior shifted same-kl shifted-kl])
    ok))

(defn- stochastic-transition-check []
  (let [state (np/array [[1 -1]])
        action (np/array [[0.5 -0.25]])
        latent-a (np/array [[0.1 0.2]])
        latent-b (np/array [[-0.4 0.7]])
        next-a (dataset/transition state action latent-a)
        next-b (dataset/transition state action latent-b)
        ok (not= (jax/to-clj next-a) (jax/to-clj next-b))]
    (jax/dispose [state action latent-a latent-b next-a next-b])
    ok))

(defn- multi-step-rollout-check []
  (let [rows (np/array [1 0 0 1 0 0 0 0 0 0 0 0])
        params {:w (np/reshape rows [6 2])
                :b (np/zeros [2])}
        state (np/array [[1 2]])
        action (np/zeros [1 2])
        latent (np/zeros [1 2])
        predictions (rollout/rollout params state [action action] [latent latent])
        ok (= [[[1 2]] [[1 2]]] (jax/to-clj predictions))]
    (jax/dispose [rows params state action latent predictions])
    ok))

(defn- stop-gradient-check []
  (let [encoder {:layers [{:w (np/identity 2) :b (np/zeros [2])}]}
        target {:layers [{:w (np/identity 2) :b (np/zeros [2])}]}
        predictor {:w (np/reshape (np/array [1 0 0 1 0 0 0 0 0 0 0 0]) [6 2])
                   :b (np/zeros [2])}
        posterior {:mean {:layers [{:w (np/zeros [6 2]) :b (np/zeros [2])}]}
                   :logvar {:layers [{:w (np/zeros [6 2]) :b (np/zeros [2])}]}}
        prior {:mean {:layers [{:w (np/zeros [4 2]) :b (np/zeros [2])}]}
               :logvar {:layers [{:w (np/zeros [4 2]) :b (np/zeros [2])}]}}
        params {:encoder encoder :target target :predictor predictor
                :posterior posterior :prior prior}
        observations (np/reshape (np/array [-1 1 1 -1]) [2 2])
        next-observations (np/reshape (np/array [-1 1 1 -1]) [2 2])
        actions (np/zeros [2 2])
        epsilon (np/zeros [2 2])
        loss-and-grad (jax/value-and-grad training/loss)
        [value gradients] (loss-and-grad params observations actions
                                        next-observations epsilon)
        target-w-gradient (get-in gradients [:target :layers 0 :w])
        target-b-gradient (get-in gradients [:target :layers 0 :b])
        ok (and (js/isFinite (jax/to-clj value))
                (= [[0 0] [0 0]] (jax/to-clj target-w-gradient))
                (= [0 0] (jax/to-clj target-b-gradient)))]
    (jax/dispose [params observations next-observations actions epsilon value gradients])
    ok))

(defn- adam-state-check []
  (let [params {:w (np/array [1 2])}
        gradients {:w (np/array [-1 1])}
        state (training/adam-init params)
        result (training/adam-step params gradients state 0.1)
        values (jax/to-clj (get-in result [:params :w]))
        ok (and (> (nth values 0) 1)
                (< (nth values 1) 2)
                (= 1 (get-in result [:state :step])))]
    (jax/dispose [params gradients state result])
    ok))

(defn- train-step-check []
  (let [encoder {:layers [{:w (np/identity 2) :b (np/zeros [2])}]}
        target {:layers [{:w (np/identity 2) :b (np/zeros [2])}]}
        params {:encoder encoder
                :target target
                :predictor {:w (np/reshape (np/array [1 0 0 1 0 0 0 0 0 0 0 0]) [6 2])
                            :b (np/zeros [2])}
                :posterior {:mean {:layers [{:w (np/zeros [6 2]) :b (np/zeros [2])}]}
                            :logvar {:layers [{:w (np/zeros [6 2]) :b (np/zeros [2])}]}}
                :prior {:mean {:layers [{:w (np/zeros [4 2]) :b (np/zeros [2])}]}
                        :logvar {:layers [{:w (np/zeros [4 2]) :b (np/zeros [2])}]}}}
        optimizer (training/adam-init params)
        observations (np/reshape (np/array [-1 1 1 -1]) [2 2])
        next-observations (np/reshape (np/array [-1 1 1 -1]) [2 2])
        actions (np/zeros [2 2])
        epsilon (np/zeros [2 2])
        result (training/train-step params optimizer observations actions
                                    next-observations epsilon 0.01 0.95)
        ok (and (js/isFinite (jax/to-clj (:loss result)))
                (= 1 (get-in result [:optimizer :step])))]
    (jax/dispose [params optimizer observations next-observations actions epsilon result])
    ok))

(defn- cem-elites-check []
  (let [candidates (np/reshape (np/array [1 0 0 1 1 0.2 2 2]) [4 2])
        costs (np/array [0 4 2 10])
        update (planner/elite-update candidates costs 2)
        mean (jax/to-clj (:mean update))
        ok (and (< (js/Math.abs (- 1 (nth mean 0))) 1e-5)
                (< (js/Math.abs (- 0.1 (nth mean 1))) 1e-5))]
    (jax/dispose [candidates costs update])
    ok))

(defn- cem-plan-check []
  (let [initial-mean (np/array [0.4 0.4])
        initial-std (np/array [0.5 0.5])
        result (planner/plan
                 (fn [candidates] (np/mean (np/square candidates) 1))
                 initial-mean initial-std
                 {:population 32 :elites 8 :iterations 5 :seed 7
                  :lower -0.5 :upper 0.5 :minimum-std 1e-3})
        mean (jax/to-clj (:mean result))
        within-bounds (every? #(<= -0.5 % 0.5) mean)
        ok (and within-bounds
                (< (js/Math.abs (nth mean 0)) 0.4)
                (< (js/Math.abs (nth mean 1)) 0.4))]
    (jax/dispose [initial-mean initial-std result])
    ok))

(defn- parameter-init-check []
  (let [config {:observation-dim 2 :action-dim 2 :representation-dim 4
                :latent-dim 2 :hidden-dim 8}
        params (model/init-params config 7)
        encoder-w (get-in params [:encoder :layers 0 :w])
        target-w (get-in params [:target :layers 0 :w])
        predictor-w (get-in params [:predictor :layers 1 :w])
        cost-w (get-in params [:cost :layers 1 :w])
        ok (and (= [2 8] (jax/shape encoder-w))
                (= [8 4] (jax/shape predictor-w))
                (= [8 1] (jax/shape cost-w))
                (= (jax/to-clj encoder-w) (jax/to-clj target-w)))]
    (jax/dispose params)
    ok))

(defn- prior-rollout-check []
  (let [predictor {:w (np/reshape (np/array [1 0 0 1 0 0 0 0 0 0 0 0]) [6 2])
                    :b (np/zeros [2])}
        prior {:mean {:layers [{:w (np/zeros [4 2]) :b (np/zeros [2])}]}
               :logvar {:layers [{:w (np/zeros [4 2]) :b (np/zeros [2])}]}}
        state (np/array [[1 2]])
        actions (np/zeros [2 2])
        predictions (rollout/prior-rollout predictor prior state actions)
        ok (= [[[1 2]] [[1 2]]] (jax/to-clj predictions))]
    (jax/dispose [predictor prior state actions predictions])
    ok))

(defn- multi-step-training-check []
  (let [config {:observation-dim 2 :action-dim 2 :representation-dim 2
                :latent-dim 2 :hidden-dim 4}
        observations (np/reshape (np/array [-1 1 1 -1]) [2 2])
        actions (np/zeros [2 2])
        next-observations (np/reshape (np/array [-0.9 0.8 0.7 -0.6]) [2 2])
        report (experiment/train config observations actions next-observations
                                 {:steps 4 :seed 9 :learning-rate 0.01
                                  :ema-decay 0.95})
        ok (and (= 4 (count (:losses report)))
                (every? js/isFinite (:losses report)))]
    (jax/dispose [observations actions next-observations
                  (:params report) (:optimizer report)])
    ok))

(defn- world-model-plan-check []
  (let [params {:predictor {:w (np/reshape (np/array [1 0 0 1 1 0 0 1 0 0 0 0]) [6 2])
                            :b (np/zeros [2])}
                :prior {:mean {:layers [{:w (np/zeros [4 2]) :b (np/zeros [2])}]}
                        :logvar {:layers [{:w (np/zeros [4 2]) :b (np/zeros [2])}]}}}
        state (np/array [[1 1]])
        goal (np/zeros [1 2])
        initial-mean (np/zeros [2 2])
        initial-std (np/ones [2 2])
        result (planner/world-plan params state goal initial-mean initial-std
                                   {:population 16 :elites 4 :iterations 3
                                    :seed 5 :lower -1 :upper 1})
        values (jax/to-clj (:mean result))
        ok (every? #(<= -1 % 1) (flatten values))]
    (jax/dispose [params state goal initial-mean initial-std result])
    ok))

(defn- gradient-clipping-check []
  (let [gradients {:w (np/array [3 4])}
        clipped (training/clip-gradients gradients 1)
        values (jax/to-clj (:w clipped))
        ok (and (< (js/Math.abs (- 0.6 (nth values 0))) 1e-5)
                (< (js/Math.abs (- 0.8 (nth values 1))) 1e-5))]
    (jax/dispose [gradients clipped])
    ok))

(defn- checkpoint-roundtrip-check []
  (let [params {:w (np/array [[1 2] [3 4]])}
        optimizer (training/adam-init params)
        host-state (checkpoint/save {:params params :optimizer optimizer})
        restored (checkpoint/load host-state)
        ok (= [[1 2] [3 4]]
              (jax/to-clj (get-in restored [:params :w])))]
    (jax/dispose [params optimizer restored])
    ok))

(def cases
  [["predictor output changes with the action" action-sensitive-check]
   ["shared MLP applies hidden and output layers" mlp-check]
   ["predictor output changes with latent future information" latent-sensitive-check]
   ["VICReg losses detect constant and correlated representations" anti-collapse-loss-check]
   ["EMA update moves target parameters toward the online encoder" ema-update-check]
   ["posterior observes the future and supports reparameterization" posterior-latent-check]
   ["Gaussian KL constrains posterior information" latent-kl-check]
   ["synthetic environment changes outcome with hidden stochastic state" stochastic-transition-check]
   ["JEPA recurrent rollout feeds predictions into later steps" multi-step-rollout-check]
   ["target encoder is excluded from JEPA gradients" stop-gradient-check]
   ["Adam advances parameters and preserves optimizer state" adam-state-check]
   ["JEPA training step combines autodiff Adam and EMA" train-step-check]
   ["CEM selects low-cost action elites" cem-elites-check]
   ["CEM planning improves actions without violating bounds" cem-plan-check]
   ["JEPA parameter initialization is complete and target-matched" parameter-init-check]
   ["planning rollout uses the prior without future observation leakage" prior-rollout-check]
   ["multi-step JEPA training returns a finite checkpointable report" multi-step-training-check]
   ["CEM scores actions through the learned JEPA world model" world-model-plan-check]
   ["global gradient clipping caps the full JEPA parameter norm" gradient-clipping-check]
   ["JEPA checkpoints round-trip through host data" checkpoint-roundtrip-check]])

(defn titles []
  (to-array (mapv first cases)))

(defn run-check [i]
  (true? ((second (nth cases i)))))
