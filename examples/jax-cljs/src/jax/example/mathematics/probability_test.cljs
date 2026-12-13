(ns jax.example.mathematics.probability-test
  "Kiso assertions for D2L 24.1.1.1.

  Vitest is only the test host. Density probabilities, iteration, and all
  assertions are evaluated by Kiso source."
  (:require [jax.example.mathematics.probability :as probability]))

(defn- close? [expected actual tolerance]
  (< (abs (- expected actual)) tolerance))

(defn bins-to-density-check []
  (let [bins (probability/bin-probability-to-density
               0.5 [0.1 0.01 0.001])]
    (and
      (= 3 (count bins))
      (every?
        (fn [bin]
          (and
            (close? (:width bin) (:probability bin) 1e-10)
            (close? 1 (:density bin) 1e-10)))
        bins))))
