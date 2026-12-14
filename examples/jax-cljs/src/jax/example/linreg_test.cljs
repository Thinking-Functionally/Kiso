(ns jax.example.linreg-test
  "Kiso assertions for the jitted value-and-grad linear regression example.

  Vitest is only the test host."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.linreg :as linreg]))

(defn train-step-check []
  (let [params {:w (np/array [[0]]) :b (np/array [0])}
        xs (np/array [[0] [1]])
        ys (np/array [[1] [3]])
        step (linreg/train-step params xs ys)
        next-params (nth step 0)
        loss (nth step 1)
        loss-value (jax/to-clj loss)
        ok (and (= "[[0.30000001192092896]]" (pr-str (jax/to-clj (:w next-params))))
                (= "[0.4000000059604645]" (pr-str (jax/to-clj (:b next-params))))
                (= 5 loss-value))]
    (jax/dispose [params xs ys next-params loss])
    ok))

(def cases
  [["runs a jitted value-and-grad step over a params map" train-step-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
