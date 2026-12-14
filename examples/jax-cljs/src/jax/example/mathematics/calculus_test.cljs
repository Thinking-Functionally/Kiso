(ns jax.example.mathematics.calculus-test
  "Kiso assertions for D2L Chapter 22 (Calculus and Automatic Differentiation).

  Vitest is only the test host. Every numeric expectation is evaluated by
  Kiso source, inside a jax scope so the arrays it creates are released."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.mathematics.calculus :as calculus]))

(defn- close? [expected actual tolerance]
  (< (abs (- expected actual)) tolerance))

;; Equivalent of vitest toBeCloseTo(expected, digits).
(defn- close-digits? [expected actual digits]
  (close? expected actual (* 0.5 (js/Math.pow 10 (- digits)))))

(defn- host [x] (jax/to-clj x))

(defn finite-difference-check []
  (jax/scoped
    (fn []
      (let [x (np/array 2)
            numerical (host (calculus/finite-difference np/square x 1e-3))
            exact (host (calculus/gradient-quadratic x))]
        (and (close-digits? 4 numerical 3)
             (close-digits? 4 exact 6))))))

(defn directional-check []
  (jax/scoped
    (fn []
      (let [x (np/array [1 2])
            direction (np/array [3 4])
            directional (calculus/directional-derivative x direction)
            jacobian (calculus/jacobian-rotation x)
            hessian (calculus/hessian-quadratic x)]
        (and (close-digits? 22 (host directional) 5)
             (= "[[0 -1] [1 0]]" (pr-str (host jacobian)))
             (= "[[2 0] [0 2]]" (pr-str (host hessian))))))))

(defn taylor-check []
  (jax/scoped
    (fn []
      (let [center (np/array [1 1])
            point (np/array [1.25 0.75])
            approximation (calculus/taylor2 center point)]
        (close-digits? 2.125 (host approximation) 5)))))

(defn softplus-check []
  (jax/scoped
    (fn []
      (let [point (np/array 0)
            softplus (calculus/softplus-derivatives point)
            xy (np/array [0 (js/Math.log 2)])
            gradient (host (calculus/logsumexp-gradient xy))]
        (and (close-digits? 0.5 (host (:first softplus)) 6)
             (close-digits? 0.25 (host (:second softplus)) 6)
             (close-digits? (/ 1 3) (nth gradient 0) 6)
             (close-digits? (/ 2 3) (nth gradient 1) 6))))))

(defn graph-backprop-check []
  (jax/scoped
    (fn []
      (let [inputs (np/array [1 1 -2 1])
            graph (calculus/graph-output-and-gradient inputs)
            x (np/array [1 1])
            relu-gradient (calculus/relu-network-gradient x)]
        (and (close-digits? 26896 (host (nth graph 0)) 4)
             (= "[73472 73472 -68224 -68224]" (pr-str (host (nth graph 1))))
             (= "[2 4]" (pr-str (host relu-gradient))))))))

(defn integration-check []
  (let [integral (calculus/left-riemann-sum
                   (fn [x] (np/divide x (np/add 1 (np/square x))))
                   0 2 1e-3)
        samples (np/array [-1.25 0 1.25])
        score (calculus/score-function-estimate samples 1.5)
        pathwise (calculus/pathwise-estimate samples 1.5)
        ok (and (close-digits? (/ (js/Math.log 5) 2) integral 3)
                (close-digits? 3 (host pathwise) 5)
                (js/Number.isFinite (host score)))]
    (jax/dispose [samples])
    ok))

(defn newton-check []
  (let [root (calculus/newton-scalar
               2 (fn [x] (np/subtract (np/square x) 2)) 5)
        x (np/array [[1 2]])
        weights (np/array [[3] [4]])
        vjp (calculus/matrix-product-vjp x weights)
        gaussian (calculus/normal-integral -1 1 0.002)
        ok (and (close-digits? (js/Math.sqrt 2) (host root) 6)
                (= "[[3 4]]" (pr-str (host vjp)))
                (close-digits? 0.682689 gaussian 3))]
    (jax/dispose [x weights vjp])
    ok))

(defn dual-number-check []
  (let [x (calculus/dual-number 1.3 1)
        x2 (calculus/dual-mul x x)
        result (calculus/dual-add (calculus/dual-sin x2) (calculus/dual-exp x))
        exact (+ (* 2 1.3 (js/Math.cos (* 1.3 1.3))) (js/Math.exp 1.3))]
    (and (close-digits? (+ (js/Math.sin (* 1.3 1.3)) (js/Math.exp 1.3))
                        (:value result) 12)
         (close-digits? exact (:tangent result) 12))))

(defn leibniz-check []
  (let [derivative (calculus/leibniz-uniform-derivative 2)]
    (and (close-digits? -0.5 (:interior derivative) 12)
         (close-digits? 1 (:boundary derivative) 12)
         (close-digits? 0.5 (:total derivative) 12))))

(def ^:private cases
  [["compares finite differences with exact autodiff" finite-difference-check]
   ["computes directional derivatives, Jacobians, and Hessians" directional-check]
   ["builds the second-order Taylor approximation" taylor-check]
   ["checks softplus derivatives and D2L log-sum-exp softmax gradients" softplus-check]
   ["evaluates scalar graph backprop and a matrix/ReLU layer gradient" graph-backprop-check]
   ["integrates a function numerically and compares expectation gradients" integration-check]
   ["checks Newton, matrix VJP, and Gaussian integration" newton-check]
   ["implements D2L dual-number forward mode from scratch" dual-number-check]
   ["adds the moving-boundary term from the Leibniz rule" leibniz-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
