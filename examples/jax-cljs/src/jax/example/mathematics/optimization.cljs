(ns jax.example.mathematics.optimization
  "Runnable examples following D2L Chapter 23, Optimization.

  A quadratic with Hessian diag(1,1000) exposes step-size stability and
  conditioning. The same objective is used to contrast plain gradient descent,
  momentum, and Newton preconditioning. Projection onto the nonnegative
  orthant demonstrates constrained optimization/KKT feasibility."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.numpy.linalg :as linalg]))

;; D2L 23.1 Gradient-Based Optimization: narrow-bowl running objective
(defn narrow-quadratic
  "Returns 1/2*(x1^2 + 1000*x2^2)."
  [point]
  (jax/scoped
    (fn []
      (np/multiply 0.5
        (np/dot point
                (np/multiply point (np/array [1 1000])))))))

;; D2L 23.1 exact gradient of the narrow quadratic
(def narrow-gradient
  "Gradient [x1, 1000*x2] of the narrow quadratic."
  (jax/grad narrow-quadratic))

;; D2L 23.1 Smoothness and the 2/L step bound
(defn safe-step-bound
  "Classical smooth-gradient descent bound eta<2/L."
  [smoothness]
  (np/divide 2 smoothness))

;; D2L 23.1.1 Gradient Descent and the step-size bound
(defn gradient-descent-step
  "One full-batch gradient descent step."
  [point learning-rate]
  (let [gradient (narrow-gradient point)]
    (np/subtract point (np/multiply learning-rate gradient))))

;; D2L 23.1.3 Momentum
(defn momentum-step
  "Returns [next-point next-velocity] for heavy-ball momentum."
  [point velocity learning-rate beta]
  (jax/scoped
    (fn []
      (let [gradient (narrow-gradient point)
            next-velocity (np/add (np/multiply beta velocity)
                                  (np/multiply learning-rate gradient))]
        [(np/subtract point next-velocity) next-velocity]))))

;; D2L 23.2.1 Newton's Method
(defn newton-step
  "One Newton/preconditioned step using the exact Hessian diag(1,1000)."
  [point]
  (let [gradient (narrow-gradient point)
        hessian (np/array [[1 0] [0 1000]])]
    (np/subtract point (linalg/solve hessian gradient))))

;; D2L 23.2.2 Quasi-Newton / BFGS inverse update
(defn bfgs-inverse-update
  "BFGS inverse-Hessian update satisfying the secant equation Hnew*y=s."
  [inverse displacement gradient-change]
  (jax/scoped
    (fn []
      (let [rho (np/reciprocal (np/dot gradient-change displacement))
            rank-one-sy (np/outer displacement gradient-change)
            rank-one-ys (np/outer gradient-change displacement)
            identity (np/identity (count (jax/shape inverse)))
            left (np/subtract identity (np/multiply rho rank-one-sy))
            right (np/subtract identity (np/multiply rho rank-one-ys))
            correction (np/multiply rho (np/outer displacement displacement))]
        (np/add (np/matmul (np/matmul left inverse) right) correction)))))

;; D2L 23.3 Convexity / Jensen gap
(defn convexity-gap
  "Returns theta*f(x)+(1-theta)*f(y)-f(theta*x+(1-theta)*y)."
  [x y theta]
  (jax/scoped
    (fn []
      (let [mixture (np/add (np/multiply theta x)
                            (np/multiply (np/subtract 1 theta) y))]
        (np/subtract
          (np/add (np/multiply theta (narrow-quadratic x))
                  (np/multiply (np/subtract 1 theta) (narrow-quadratic y)))
          (narrow-quadratic mixture))))))

;; D2L 23.4 Stochastic Gradient noise floor
(defn fixed-step-noise-floor
  "Approximate eta*sigma^2/(2*mu) fixed-step SGD excess loss floor."
  [learning-rate strong-convexity variance]
  (np/divide (np/multiply learning-rate variance)
             (np/multiply 2 strong-convexity)))

;; D2L 23.5 Adaptive Stochastic Methods / Adam
(defn adam-step
  "One Adam update returning [parameters, first-moment, second-moment]."
  [point first-moment second-moment learning-rate beta1 beta2 step epsilon]
  (jax/scoped
    (fn []
      (let [gradient (narrow-gradient point)
            next-m (np/add (np/multiply beta1 first-moment)
                           (np/multiply (np/subtract 1 beta1) gradient))
            next-v (np/add (np/multiply beta2 second-moment)
                           (np/multiply (np/subtract 1 beta2)
                                        (np/square gradient)))
            m-hat (np/divide next-m (- 1 (Math/pow beta1 step)))
            v-hat (np/divide next-v (- 1 (Math/pow beta2 step)))
            next-point (np/subtract
                         point
                         (np/divide
                           (np/multiply learning-rate m-hat)
                           (np/add (np/sqrt v-hat) epsilon)))]
        [next-point next-m next-v]))))

;; D2L 23.6.1 Euclidean Projection
(defn project-nonnegative
  "Euclidean projection onto the convex orthant x>=0."
  [point]
  (np/maximum 0 point))

;; D2L 23.6 KKT / Complementary Slackness
(defn kkt-residual
  "KKT complementary-slackness residual for projection onto x>=0."
  [point]
  (jax/scoped
    (fn []
      (let [projected (project-nonnegative point)
            multiplier (np/subtract projected point)]
        (np/sum (np/abs (np/multiply projected multiplier)))))))

;; D2L 23.7 Lagrangian Duality and stationarity
(defn quadratic-lagrangian-residual
  "KKT residual for min ||x||^2 subject to sum(x)=target.

  Stationarity is 2x+nu*1=0 and feasibility is sum(x)-target=0."
  [point target multiplier]
  (jax/scoped
    (fn []
      (let [stationarity (np/add (np/multiply 2 point) multiplier)
            feasibility (np/subtract (np/sum point) target)]
        (np/add (np/dot stationarity stationarity)
                (np/square feasibility))))))

;; D2L 23.8 Numerical Stability and Conditioning
(defn condition-number-diag
  "Condition number max(diag)/min(diag) for positive diagonal curvature."
  [diagonal]
  (np/divide (np/max diagonal) (np/min diagonal)))
