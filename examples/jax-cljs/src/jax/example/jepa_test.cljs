(ns jax.example.jepa-test
  "Kiso assertions for the JEPA reference implementation.

  Vitest is only the test host."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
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

(def cases
  [["predictor output changes with the action" action-sensitive-check]
   ["shared MLP applies hidden and output layers" mlp-check]])

(defn titles []
  (to-array (mapv first cases)))

(defn run-check [i]
  (true? ((second (nth cases i)))))
