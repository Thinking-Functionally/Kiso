(ns jax.test-suites
  "Central Kiso test registry consumed by the single Vitest transport."
  (:require [jax.contract-test :as contract]
            [jax.example.book.book-test :as book]
            [jax.example.dlmath.dlmath-test :as dlmath]
            [jax.example.gpu-smoke-test :as gpu-smoke]
            [jax.example.jepa-test :as jepa]
            [jax.example.linreg-test :as linreg]
            [jax.example.mathematics.calculus-test :as calculus]
            [jax.example.mathematics.dynamics-test :as dynamics]
            [jax.example.mathematics.information-test :as information]
            [jax.example.mathematics.linear-algebra-test :as linear-algebra]
            [jax.example.mathematics.optimization-test :as optimization]
            [jax.example.mathematics.probability-test :as probability]
            [jax.example.svm-test :as svm]
            [jax.gpu-primitives-test :as gpu-primitives]
            [jax.nn-random-test :as nn-random]
            [jax.numpy-test :as numpy]
            [jax.runtime-test :as runtime]))

(def suites
  [["@jax-js/jax public exports" contract/titles contract/run-check]
   ["jax.numpy wrapper" numpy/titles numpy/run-check]
   ["jax runtime ownership" runtime/titles runtime/run-check]
   ["jax nn and random wrappers" nn-random/titles nn-random/run-check]
   ["GPU-oriented primitives" gpu-primitives/titles gpu-primitives/run-check]
   ["GPU smoke workload" gpu-smoke/titles gpu-smoke/run-check]
   ["Kiso linear regression example" linreg/titles linreg/run-check]
   ["linear SVM example" svm/titles svm/run-check]
   ["D2L 21 linear algebra" linear-algebra/titles linear-algebra/run-check]
   ["D2L 22 calculus and autodiff" calculus/titles calculus/run-check]
   ["D2L 23 optimization" optimization/titles optimization/run-check]
   ["Kiso D2L probability tests" probability/titles probability/run-check]
   ["Kiso D2L information theory tests" information/titles information/run-check]
   ["D2L 26 dynamics and flows" dynamics/titles dynamics/run-check]
   ["Kiso JEPA reference implementation" jepa/titles jepa/run-check]
   ["Deep learning book companion code" book/titles book/run-check]
   ["深度學習的數學 companion code" dlmath/titles dlmath/run-check]])

(defn suite-names []
  (to-array (mapv first suites)))

(defn suite-titles [suite-index]
  ((second (nth suites suite-index))))

(defn run-suite-check [suite-index check-index]
  ((nth (nth suites suite-index) 2) check-index))
