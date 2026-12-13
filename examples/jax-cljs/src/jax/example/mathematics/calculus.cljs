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

(defn softplus
  "Softplus log(1+exp(x)), implemented with jax operations."
  [x]
  (np/log (np/add 1 (np/exp x))))

(defn softplus-derivatives
  "Returns first and second derivatives of softplus at x."
  [x]
  (let [first ((jax/grad softplus) x)
        second ((jax/grad (jax/grad softplus)) x)]
    {:first first :second second}))

(defn logsumexp
  "Basic log-sum-exp; use a stable max-shift in numerically extreme workloads."
  [x]
  (np/log (np/sum (np/exp x))))

(def logsumexp-gradient
  "Gradient of log-sum-exp, equal to softmax."
  (jax/grad logsumexp))

(defn- index32 [values index]
  (np/reshape
    (np/call "take" values (np/array [index] {:dtype :int32}))
    []))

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

(def graph-gradient (jax/grad graph-output))

(defn graph-output-and-gradient
  "Returns graph output and reverse-mode gradient together."
  [inputs]
  [(graph-output inputs) (graph-gradient inputs)])

(defn relu-network-output
  "D2L 22.4 two-input, two-ReLU-unit, one-output network."
  [x]
  (jax/scoped
    (fn []
      (let [w1 (np/array [[1 2] [3 -1]])
            bias (np/array [0 -4])
            w2 (np/array [2 -1])]
        (np/dot w2 (np/maximum 0 (np/add (np/matmul w1 x) bias)))))))

(def relu-network-gradient
  "Input gradient of the ReLU network; zero derivative is used at inactive units."
  (jax/grad relu-network-output))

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

(defn score-function-estimate
  "Single-batch REINFORCE-style estimate for E[X^2], X=theta+Z."
  [noise theta]
  (jax/scoped
    (fn []
      (let [samples (np/add theta noise)
            score (np/subtract samples theta)]
        (np/mean (np/multiply (np/square samples) score))))))

(defn pathwise-estimate
  "Reparameterized gradient estimate mean(2(theta+Z))."
  [noise theta]
  (jax/scoped
    #(np/mean (np/multiply 2 (np/add theta noise)))))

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

(defn matrix-product-vjp
  "Gradient w.r.t. X of sum(XW), namely 1*W^T."
  [x weights]
  ((jax/grad (fn [matrix] (np/sum (np/matmul matrix weights)))) x))

(defn normal-integral
  "Riemann integral of the standard-normal density on [lower,upper]."
  [lower upper width]
  (left-riemann-sum
    (fn [x]
      (np/divide
        (np/exp (np/multiply -0.5 (np/square x)))
        (Math/sqrt (* 2 js/Math.PI))))
    lower upper width))

(defn dual-number
  "Constructs a D2L dual number a+b*epsilon with epsilon^2=0."
  [value tangent]
  {:value value :tangent tangent})

(defn dual-add
  "Adds dual numbers using tangent addition."
  [left right]
  {:value (+ (:value left) (:value right))
   :tangent (+ (:tangent left) (:tangent right))})

(defn dual-mul
  "Multiplies dual numbers using the product rule."
  [left right]
  {:value (* (:value left) (:value right))
   :tangent (+ (* (:value left) (:tangent right))
               (* (:tangent left) (:value right)))})

(defn dual-exp
  "Applies exp and its derivative to a dual number."
  [x]
  (let [value (js/Math.exp (:value x))]
    {:value value :tangent (* value (:tangent x))}))

(defn dual-sin
  "Applies sin and its derivative to a dual number."
  [x]
  {:value (js/Math.sin (:value x))
   :tangent (* (js/Math.cos (:value x)) (:tangent x))})

(defn dual-log
  "Applies log and its derivative to a positive dual number."
  [x]
  {:value (js/Math.log (:value x))
   :tangent (/ (:tangent x) (:value x))})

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
