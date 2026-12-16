(ns jax.example.jepa-test
  "Kiso assertions for the JEPA reference implementation.

  Vitest is only the test host."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.jepa.losses :as losses]
            [jax.example.jepa.model :as model]))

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

(def cases
  [["predictor output changes with the action" action-sensitive-check]
   ["shared MLP applies hidden and output layers" mlp-check]
   ["predictor output changes with latent future information" latent-sensitive-check]
   ["VICReg losses detect constant and correlated representations" anti-collapse-loss-check]])

(defn titles []
  (to-array (mapv first cases)))

(defn run-check [i]
  (true? ((second (nth cases i)))))
