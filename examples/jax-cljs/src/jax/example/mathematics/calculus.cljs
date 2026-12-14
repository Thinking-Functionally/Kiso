(ns jax.example.mathematics.calculus
  "Runnable examples following D2L Chapter 22, Calculus and Automatic Differentiation.

  The chapter's progression is represented by finite differences, exact
  reverse-mode gradients, directional derivatives/JVP, Jacobians, Hessian
  curvature, and a second-order Taylor model. All differentiable arithmetic is
  expressed through jax.numpy so traced values never pass through host JS math."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

;; D2L 22.1 Single-Variable Calculus running scalar example
(defn quadratic
  "Scalar quadratic ||x||^2 or x^2, depending on input rank."
  [x]
  (np/sum (np/square x)))

;; D2L 22.1.1.1 Difference Quotient
(defn finite-difference
  "Central finite-difference derivative (f(x+eps)-f(x-eps))/(2eps)."
  [f x epsilon]
  (jax/scoped
    (fn []
      (np/divide
        (np/subtract (f (np/add x epsilon)) (f (np/subtract x epsilon)))
        (np/multiply 2 epsilon)))))

;; D2L 22.1.2.4 The Softplus, Sigmoid, and Logit
(defn softplus
  "Softplus log(1+exp(x)), implemented with jax operations."
  [x]
  (np/log (np/add 1 (np/exp x))))

;; D2L 22.1.2.4 Softplus, Sigmoid, and Logit derivatives
(defn softplus-derivatives
  "Returns first and second derivatives of softplus at x."
  [x]
  (let [first ((jax/grad softplus) x)
        second ((jax/grad (jax/grad softplus)) x)]
    {:first first :second second}))

;; D2L 22.1.5 Newton's Method in one variable
(defn newton-scalar
  "Newton iteration x-f(x)/f'(x), with exact reverse-mode derivative."
  [initial f iterations]
  (let [derivative (jax/grad f)
        x0 (np/array initial)]
    (loop [x x0 index 0]
      (if (>= index iterations)
        x
        (let [next-x (np/subtract x (np/divide (f x) (derivative x)))]
          (jax/dispose x)
          (recur next-x (inc index)))))))

;; D2L 22.2.1.2 Gradient
(def gradient-quadratic
  "Reverse-mode gradient of ||x||^2."
  (jax/grad quadratic))

;; D2L 22.2.1.2 and 22.7 Log-sum-exp / softmax
(defn logsumexp
  "Basic log-sum-exp; use a stable max-shift in numerically extreme workloads."
  [x]
  (np/log (np/sum (np/exp x))))

;; D2L 22.2.1.2 Gradient of log-sum-exp
(def logsumexp-gradient
  "Gradient of log-sum-exp, equal to softmax."
  (jax/grad logsumexp))

(defn- index32 [values index]
  (np/reshape
    (np/call "take" values (np/array [index] {:dtype :int32}))
    []))

;; D2L 22.2.1.3 Directional Derivatives
(defn directional-derivative
  "Computes the forward-mode product grad f(x) dot direction."
  [x direction]
  (let [[_ tangent] (jax/jvp quadratic [x] [direction])]
    tangent))

;; D2L 22.2.3 Hessians and the shape of a derivative
(def hessian-quadratic
  "Second derivative matrix of ||x||^2."
  (jax/hessian quadratic))

;; D2L 22.2.3.2 Second-Order Taylor Approximation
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

;; D2L 22.3.1 Chain Rule as a Sum over Paths
(defn graph-output
  "D2L 22.3 scalar path graph over four inputs."
  [inputs]
  (let [w (index32 inputs 0)
        x (index32 inputs 1)
        y (index32 inputs 2)
        z (index32 inputs 3)
        a (np/square (np/add w x y z))
        b (np/square (np/subtract (np/add w x) (np/add y z)))
        u (np/square (np/add a b))
        v (np/square (np/subtract a b))]
    (np/square (np/add u v))))

;; D2L 22.3.2.2 Adjoints and the Backward Pass
(def graph-gradient (jax/grad graph-output))

;; D2L 22.3.2.2 Backpropagation output and gradient
(defn graph-output-and-gradient
  "Returns graph output and reverse-mode gradient together."
  [inputs]
  [(graph-output inputs) (graph-gradient inputs)])

;; D2L 22.4.1.1 Jacobian best linear approximation
(defn rotate
  "90-degree rotation represented as a matrix-vector product."
  [x]
  (np/matmul (np/array [[0 -1] [1 0]]) x))

;; D2L 22.4.1.1 Jacobian
(def jacobian-rotation
  "Forward-mode Jacobian of the 90-degree planar rotation."
  (jax/jacfwd rotate))

;; D2L 22.4.2.2 Jacobian of a ReLU Network
(defn relu-network-output
  "D2L 22.4 two-input, two-ReLU-unit, one-output network."
  [x]
  (jax/scoped
    (fn []
      (let [w1 (np/array [[1 2] [3 -1]])
            bias (np/array [0 -4])
            w2 (np/array [2 -1])]
        (np/dot w2 (np/maximum 0 (np/add (np/matmul w1 x) bias)))))))

;; D2L 22.4.3 Layer backward rule / matrix calculus
(def relu-network-gradient
  "Input gradient of the ReLU network; zero derivative is used at inactive units."
  (jax/grad relu-network-output))

;; D2L 22.4.3.5 Backward Rule for a Matrix Product
(defn matrix-product-vjp
  "Gradient w.r.t. X of sum(XW), namely 1*W^T."
  [x weights]
  ((jax/grad (fn [matrix] (np/sum (np/matmul matrix weights)))) x))

;; D2L 22.5.1.1 Dual Numbers
(defn dual-number
  "Constructs a D2L dual number a+b*epsilon with epsilon^2=0."
  [value tangent]
  {:value value :tangent tangent})

;; D2L 22.5.1.1 Dual-number addition
(defn dual-add
  "Adds dual numbers using tangent addition."
  [left right]
  {:value (+ (:value left) (:value right))
   :tangent (+ (:tangent left) (:tangent right))})

;; D2L 22.5.1.1 Dual-number multiplication / product rule
(defn dual-mul
  "Multiplies dual numbers using the product rule."
  [left right]
  {:value (* (:value left) (:value right))
   :tangent (+ (* (:value left) (:tangent right))
               (* (:tangent left) (:value right)))})

;; D2L 22.5.1.1 Elementary dual-number exp
(defn dual-exp
  "Applies exp and its derivative to a dual number."
  [x]
  (let [value (js/Math.exp (:value x))]
    {:value value :tangent (* value (:tangent x))}))

;; D2L 22.5.1.1 Elementary dual-number sin
(defn dual-sin
  "Applies sin and its derivative to a dual number."
  [x]
  {:value (js/Math.sin (:value x))
   :tangent (* (js/Math.cos (:value x)) (:tangent x))})

;; D2L 22.5.1.1 Elementary dual-number log
(defn dual-log
  "Applies log and its derivative to a positive dual number."
  [x]
  {:value (js/Math.log (:value x))
   :tangent (/ (:tangent x) (:value x))})

;; D2L 22.6.1.1 Riemann Sums
(defn left-riemann-sum
  "Numerically integrates f on [a,b] with left-endpoint rectangles.

  This is a host-controlled experiment; the vectorized function evaluation and
  reduction remain on jax-js. The returned JS number is a reporting readback."
  [f a b width]
  (let [count (js/Math.round (/ (- b a) width))
        grid (np/linspace a (np/subtract b width) count)
        result (np/multiply width (np/sum (f grid)))]
    (let [value (jax/to-clj result)]
      (jax/dispose [grid result])
      value)))

;; D2L 22.6.2.3 Gaussian Integral
(defn normal-integral
  "Riemann integral of the standard-normal density on [lower,upper]."
  [lower upper width]
  (left-riemann-sum
    (fn [x]
      (np/divide
        (np/exp (np/multiply -0.5 (np/square x)))
        (Math/sqrt (* 2 js/Math.PI))))
    lower upper width))

;; D2L 22.7.2.2 Leibniz Rule for a moving support
(defn leibniz-uniform-derivative
  "Derivative pieces for E[X], X~Uniform(0,theta).

  The integrand is x/theta, so differentiating only inside the integral gives
  -1/2; the moving upper boundary contributes +1. Their sum is the true +1/2."
  [theta]
  (let [interior (- (/ theta (* 2 theta)))
        boundary (/ theta theta)]
    {:interior interior
     :boundary boundary
     :total (+ interior boundary)}))

;; D2L 22.7.3.1 Score-Function Estimator
(defn score-function-estimate
  "Single-batch REINFORCE-style estimate for E[X^2], X=theta+Z."
  [noise theta]
  (jax/scoped
    (fn []
      (let [samples (np/add theta noise)
            score (np/subtract samples theta)]
        (np/mean (np/multiply (np/square samples) score))))))

;; D2L 22.7.3.2 Pathwise Estimator
(defn pathwise-estimate
  "Reparameterized gradient estimate mean(2(theta+Z))."
  [noise theta]
  (jax/scoped
    #(np/mean (np/multiply 2 (np/add theta noise)))))
