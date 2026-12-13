(ns jax.example.mathematics.calculus
  "Runnable examples following D2L Chapter 22, Calculus and Automatic Differentiation.

  The chapter's progression is represented by finite differences, exact
  reverse-mode gradients, directional derivatives/JVP, Jacobians, Hessian
  curvature, and a second-order Taylor model. All differentiable arithmetic is
  expressed through jax.numpy so traced values never pass through host JS math."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn quadratic
  "Scalar quadratic ||x||^2 or x^2, depending on input rank."
  [x]
  (np/sum (np/square x)))

(defn finite-difference
  "Central finite-difference derivative (f(x+eps)-f(x-eps))/(2eps)."
  [f x epsilon]
  (jax/scoped
    (fn []
      (np/divide
        (np/subtract (f (np/add x epsilon)) (f (np/subtract x epsilon)))
        (np/multiply 2 epsilon)))))

(def gradient-quadratic
  "Reverse-mode gradient of ||x||^2."
  (jax/grad quadratic))

(defn directional-derivative
  "Computes the forward-mode product grad f(x) dot direction."
  [x direction]
  (let [[_ tangent] (jax/jvp quadratic [x] [direction])]
    tangent))

(defn rotate
  "90-degree rotation represented as a matrix-vector product."
  [x]
  (np/matmul (np/array [[0 -1] [1 0]]) x))

(def jacobian-rotation
  "Forward-mode Jacobian of the 90-degree planar rotation."
  (jax/jacfwd rotate))

(def hessian-quadratic
  "Second derivative matrix of ||x||^2."
  (jax/hessian quadratic))

(defn taylor2
  "Second-order Taylor model f(c)+grad f(c)^T d+1/2 d^T H d."
  [center point]
  (jax/scoped
    (fn []
      (let [delta (np/subtract point center)
            gradient (gradient-quadratic center)
            hessian (hessian-quadratic center)
            linear (np/dot gradient delta)
            quadratic-term (np/multiply
                             0.5
                             (np/dot delta (np/matmul hessian delta)))]
        (np/add (quadratic center) linear quadratic-term)))))
