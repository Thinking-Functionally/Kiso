(ns jax.example.dlmath.foundations
  "Mathematical foundations for 《深度學習的數學》 (book chapters 1 and 4-10).

  This namespace is the code twin of the book's opening chapters:

    Ch. 1      the neuron:        unit-step, sigmoid, neuron
    Ch. 5      vectors:           cosine, cauchy-schwarz-gap
    Ch. 7-8    derivatives:       sigmoid-prime, central-difference, bowl, bowl-grad
    Ch. 9      approximation:     first-order-change
    Ch. 10     optimisation:      gradient-descent-table, newton-step

  Conventions used throughout the dlmath namespaces
  -------------------------------------------------
  * Arrays are jax arrays created and combined only through `jax.numpy`,
    aliased as `jnp` (never `np`). Plain Kiso numbers/vectors are used only
    for host-side data such as tables that are printed in the book.
  * A function that takes or returns jax arrays is differentiable by
    `jax/grad` as long as it only uses jnp/lax operations. That is why even
    the sigmoid is written out by hand: the book's formula, the code and the
    function that autodiff differentiates are literally the same object.
  * Ownership: every jnp call returns a new caller-owned array. Short
    computations are wrapped in `jax/scoped`, which frees every temporary
    and keeps only the arrays inside the returned value."
  (:require [jax.core :as jax]
            [jax.numpy :as jnp]
            [jax.numpy.linalg :as linalg]
            [jax.example.dlmath.data :as data]))

;; ===================================================================
;; Chapter 1 — activation functions and the single neuron (σ' in Ch. 7)
;; ===================================================================

(defn unit-step
  "Heaviside unit step u(x): 1 where x >= 0, otherwise 0.

  This is the activation of the original McCulloch–Pitts neuron: the cell
  either fires (1) or stays silent (0). Its derivative is 0 everywhere except
  at x = 0, where it does not exist — which is exactly why gradient-based
  learning replaces it with the smooth sigmoid below.

  Example:  (unit-step (jnp/array [-1 0 3]))  ;=> [0 1 1]

  `jnp/greater-equal` returns a boolean array; `jnp/astype ... :float32`
  turns true/false into 1.0/0.0 so the result can take part in arithmetic."
  [x]
  (jnp/astype (jnp/greater-equal x 0) :float32))

(defn sigmoid
  "Logistic sigmoid σ(x) = 1 / (1 + e^(-x)), applied element-wise.

  Properties the book relies on:
    * 0 < σ(x) < 1, so an output can be read as 'how strongly the neuron
      fires' or, later, as a probability;
    * σ(0) = 1/2 and σ(-x) = 1 - σ(x) (point symmetry around (0, 1/2));
    * it is a smooth version of unit-step: σ(kx) → u(x) as k → ∞.

  The formula is spelled out with jnp primitives (exp, add, reciprocal)
  instead of calling nn/sigmoid, so that the code on the page is the code
  being differentiated."
  [x]
  (jnp/reciprocal (jnp/add 1 (jnp/exp (jnp/negative x)))))

(defn sigmoid-prime
  "Closed-form derivative σ'(x) = σ(x)(1 - σ(x)).

  Derivation (shown in the book): with σ = (1 + e^-x)^-1,
    σ' = e^-x / (1 + e^-x)^2 = σ · (e^-x / (1 + e^-x)) = σ(1 - σ).
  The maximum value is σ'(0) = 1/4. Because every sigmoid layer multiplies
  the backward signal by at most 1/4, deep sigmoid networks suffer from
  vanishing gradients — the theme of Chapter 23.

  The test suite checks this formula against `jax/grad` of `sigmoid`."
  [x]
  (let [s (sigmoid x)]
    (jnp/multiply s (jnp/subtract 1 s))))

(defn neuron
  "Output of one artificial neuron: a = σ(w·x + b).

  w  weight vector — how much attention the neuron pays to each input
  x  input vector  — e.g. pixel values
  b  bias (scalar) — shifts the firing threshold; b = -θ where θ is the
     classical threshold of the step neuron

  z = w·x + b is called the weighted input; a = σ(z) is the activation."
  [w x b]
  (sigmoid (jnp/add (jnp/dot w x) b)))

;; ===================================================================
;; Chapter 5 — vectors
;; ===================================================================

(defn cosine
  "Cosine of the angle between vectors a and b: cos θ = a·b / (|a| |b|).

  The inner product measures how much two vectors point the same way. In a
  neuron, w·x is large when the input x 'looks like' the weight pattern w —
  this is the geometric meaning of a weight. Lengths are computed as
  |a| = sqrt(a·a)."
  [a b]
  (jnp/divide (jnp/dot a b)
              (jnp/multiply (jnp/sqrt (jnp/dot a a)) (jnp/sqrt (jnp/dot b b)))))

(defn cauchy-schwarz-gap
  "The non-negative quantity |a||b| - |a·b|.

  The Cauchy–Schwarz inequality states |a·b| <= |a||b|, with equality exactly
  when a and b are parallel (one is a scalar multiple of the other). The book
  uses it to justify gradient descent: among all steps Δp of fixed length,
  ∇f·Δp is most negative when Δp points opposite to ∇f."
  [a b]
  (jnp/subtract (jnp/multiply (jnp/sqrt (jnp/dot a a)) (jnp/sqrt (jnp/dot b b)))
                (jnp/abs (jnp/dot a b))))

;; ===================================================================
;; Chapters 7-9 — derivatives, partial derivatives, approximation
;; ===================================================================

(defn central-difference
  "Numerical derivative (f(x+h) - f(x-h)) / 2h of a host scalar function.

  This is the definition of the derivative with a finite h. The symmetric
  (central) form has error O(h²) instead of O(h) for the one-sided form.
  It is used as an independent check of automatic differentiation: if the
  two disagree, one of them is wrong. f takes and returns plain numbers."
  [f x h]
  (/ (- (f (+ x h)) (f (- x h))) (* 2 h)))

(defn bowl
  "z = x² + y², the running example of spreadsheet 2-11, on p = [x y].

  It is the simplest 'valley': a paraboloid with its minimum 0 at the origin.
  The partial derivatives are ∂z/∂x = 2x and ∂z/∂y = 2y, so the gradient is
  ∇z = 2p. `jnp/sum` reduces to a scalar, which `jax/grad` requires."
  [p]
  (jnp/sum (jnp/square p)))

(def bowl-grad
  "∇z of `bowl` computed by reverse-mode automatic differentiation.
  (bowl-grad (jnp/array [3 2])) ;=> [6 4], matching row 0 of spreadsheet 2-11."
  (jax/grad bowl))

(defn first-order-change
  "Compares the linear prediction of a change with the true change.

  Multivariable first-order (tangent-plane) approximation:
      f(p + Δp) - f(p)  ≈  ∇f(p) · Δp
  Returns {:predicted ∇f·Δp, :actual f(p+Δp) - f(p)} as jax scalars.
  For the bowl the difference is exactly |Δp|², i.e. second order in Δp,
  which shows why small steps are needed for the approximation to hold."
  [f p dp]
  (let [g ((jax/grad f) p)]
    {:predicted (jnp/dot g dp)
     :actual (jnp/subtract (f (jnp/add p dp)) (f p))}))

;; ===================================================================
;; Chapter 10 — gradient descent (spreadsheet 2-11) and Newton's method
;; ===================================================================

(defn gradient-descent-table
  "Runs gradient descent and returns one host map per iteration, laid out
  like the rows of spreadsheet 2-11.

  Update rule:   Δp = -η ∇f(p),   p_{i+1} = p_i + Δp
  Row i:         {:i i :x x_i :y y_i :gx ∂f/∂x :gy ∂f/∂y
                  :dx Δx :dy Δy :z f(p_i)}

  With the defaults (f = bowl, start [3 2], η = 0.1) every step multiplies p
  by (1 - 2η) = 0.8, so x_i = 3·0.8^i — a geometric sequence, which the book
  uses to connect gradient descent with recurrence relations.

  Ownership: each iteration runs inside `jax/scoped`; only the next point
  p' escapes the scope, and the previous p is disposed explicitly, so memory
  stays constant however many rows are requested."
  ([n] (gradient-descent-table bowl data/gd-start data/gd-eta n))
  ([f start eta n]
   (let [g (jax/grad f)]
     (loop [i 0 p (jnp/array start) rows []]
       (if (= i n)
         (do (jax/dispose p) rows)
         (let [[row p'] (jax/scoped
                          (fn []
                            (let [grad (g p)
                                  step (jnp/multiply grad (- eta))]
                              ;; to-clj copies the numbers to the host; the
                              ;; arrays themselves are freed when the scope ends.
                              [(jax/to-clj {:p p :grad grad :step step :z (f p)})
                               (jnp/add p step)])))
               {[x y] :p [gx gy] :grad [dx dy] :step z :z} row]
           (jax/dispose p)
           (recur (inc i) p' (conj rows {:i i :x x :y y :gx gx :gy gy
                                         :dx dx :dy dy :z z}))))))))

(defn newton-step
  "One step of Newton's method: p - H(p)⁻¹ ∇f(p).

  Gradient descent only uses the slope; Newton also uses the curvature
  (the Hessian H, the matrix of second partial derivatives). For a quadratic
  such as the bowl the second-order Taylor expansion is exact, so a single
  Newton step lands on the minimum. `linalg/solve` computes H⁻¹∇f without
  forming the inverse explicitly, which is cheaper and more accurate."
  [f p]
  (let [g ((jax/grad f) p)
        h ((jax/hessian f) p)]
    (jnp/subtract p (linalg/solve h g))))
