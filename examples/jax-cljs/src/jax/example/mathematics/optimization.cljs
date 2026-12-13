(ns jax.example.mathematics.optimization
  "Runnable examples following D2L Chapter 23, Optimization.

  A quadratic with Hessian diag(1,1000) exposes step-size stability and
  conditioning. The same objective is used to contrast plain gradient descent,
  momentum, and Newton preconditioning. Projection onto the nonnegative
  orthant demonstrates constrained optimization/KKT feasibility."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.numpy.linalg :as linalg]))

(defn narrow-quadratic
  "Returns 1/2*(x1^2 + 1000*x2^2)."
  [point]
  (jax/scoped
    (fn []
      (np/multiply 0.5
        (np/dot point
                (np/multiply point (np/array [1 1000])))))))

(def narrow-gradient
  "Gradient [x1, 1000*x2] of the narrow quadratic."
  (jax/grad narrow-quadratic))

(defn gradient-descent-step
  "One full-batch gradient descent step."
  [point learning-rate]
  (let [gradient (narrow-gradient point)]
    (np/subtract point (np/multiply learning-rate gradient))))

(defn momentum-step
  "Returns [next-point next-velocity] for heavy-ball momentum."
  [point velocity learning-rate beta]
  (jax/scoped
    (fn []
      (let [gradient (narrow-gradient point)
            next-velocity (np/add (np/multiply beta velocity)
                                  (np/multiply learning-rate gradient))]
        [(np/subtract point next-velocity) next-velocity]))))

(defn newton-step
  "One Newton/preconditioned step using the exact Hessian diag(1,1000)."
  [point]
  (let [gradient (narrow-gradient point)
        hessian (np/array [[1 0] [0 1000]])]
    (np/subtract point (linalg/solve hessian gradient))))

(defn project-nonnegative
  "Euclidean projection onto the convex orthant x>=0."
  [point]
  (np/maximum 0 point))
