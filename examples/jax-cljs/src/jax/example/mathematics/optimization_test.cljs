(ns jax.example.mathematics.optimization-test
  "Kiso assertions for D2L Chapter 23 (Optimization).

  Vitest is only the test host. All assertions are evaluated by Kiso source.
  Each check runs in a jax scope so the arrays it creates are released."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.mathematics.optimization :as opt]))

(defn- close? [expected actual tolerance]
  (< (abs (- expected actual)) tolerance))

(defn- host [x] (jax/to-clj x))

;; toBeCloseTo(x, d) is |diff| < 0.5 * 10^-d
(defn- close-digits? [expected actual digits]
  (close? expected actual (* 0.5 (js/Math.pow 10 (- digits)))))

(defn- shows? [expected x] (= expected (pr-str (host x))))

(defn narrow-bowl-check []
  (jax/scoped
    (fn []
      (let [point (np/array [1 1])
            next (opt/gradient-descent-step point 0.001)]
        (and (close-digits? 500.5 (host (opt/narrow-quadratic point)) 5)
             (shows? "[0.9990000128746033 0]" next))))))

(defn newton-momentum-check []
  (jax/scoped
    (fn []
      (let [point (np/array [1 1])
            velocity (np/array [0 0])
            newton (opt/newton-step point)
            momentum (opt/momentum-step point velocity 0.001 0.9)]
        (and (shows? "[0 0]" newton)
             (shows? "[0.9990000128746033 0]" (nth momentum 0)))))))

(defn projection-check []
  (jax/scoped
    (fn []
      (shows? "[0 3]" (opt/project-nonnegative (np/array [-2 3]))))))

(defn convexity-kkt-adam-check []
  (jax/scoped
    (fn []
      (let [point (np/array [-2 3])
            other (np/array [4 -1])
            gap (opt/convexity-gap point other 0.25)
            kkt (opt/kkt-residual point)
            m (np/array [0 0])
            v (np/array [0 0])
            adam (opt/adam-step point m v 0.1 0.9 0.999 1 1e-8)]
        (and (>= (host gap) 0)
             (close-digits? 0 (host kkt) 5)
             (shows? "[-1.8999993801116943 2.8999993801116943]" (nth adam 0)))))))

(defn smoothness-check []
  (jax/scoped
    (fn []
      (let [condition (opt/condition-number-diag (np/array [1 1000]))
            safe (opt/safe-step-bound 1000)
            noise-floor (opt/fixed-step-noise-floor 0.001 1 4)
            lagrangian (opt/quadratic-lagrangian-residual (np/array [1 1]) 2 -2)]
        (and (close-digits? 1000 (host condition) 6)
             (close-digits? 0.002 (host safe) 6)
             (close-digits? 0.002 (host noise-floor) 6)
             (close-digits? 0 (host lagrangian) 6))))))

(defn bfgs-check []
  (jax/scoped
    (fn []
      (let [h0 (np/array [[1 0] [0 1]])
            h1 (opt/bfgs-inverse-update h0 (np/array [1 0]) (np/array [2 0]))]
        (shows? "[[0.5 0] [0 1]]" h1)))))

(def cases
  [["shows the narrow bowl and a safe gradient descent step" narrow-bowl-check]
   ["preconditions the bowl with Newton and momentum updates" newton-momentum-check]
   ["projects onto a convex nonnegative constraint set" projection-check]
   ["checks convexity, KKT projection, and Adam per-coordinate scaling" convexity-kkt-adam-check]
   ["reports smoothness, noise floor, conditioning, and equality dual residual" smoothness-check]
   ["performs the BFGS secant inverse-Hessian update" bfgs-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
