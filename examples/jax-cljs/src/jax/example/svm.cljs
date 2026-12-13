(ns jax.example.svm
  "Linear and kernel C-SVM training/inference over jax-js.

  The linear estimator minimizes hinge loss plus L2 regularization on w. The
  kernel estimator solves the classical dual QP by projected gradient ascent:
  maximize 1^T alpha - 1/2*(alpha*y)^T*K*(alpha*y), subject to 0<=alpha<=C
  and y^T alpha=0. A fixed-iteration bisection projects each update onto the
  box/equality feasible set. This is a complete dense C-SVM formulation, not
  the LIBSVM SMO implementation or an unconstrained representer approximation."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(declare decision)

(defn predict
  "Returns -1, 0, or 1 labels and disposes the intermediate decision score."
  [params x]
  (jax/scoped #(np/sign (decision params x))))

(defn decision
  "Returns signed scores w*x + b for a matrix of samples."
  [{:keys [w b]} x]
  (np/add (np/matmul x w) b))

(defn loss
  "Returns mean max(0, 1-y*f(x)) plus lambda/2 * ||w||^2.

  Scalar arithmetic uses np/multiply because lambda is a tracer inside JIT. A
  host-language multiplication would coerce that tracer to a JavaScript number."
  [params x y lambda]
  (let [margins (np/multiply y (decision params x))
        hinge (np/mean (np/maximum 0 (np/subtract 1 margins)))
        regularizer (np/multiply (np/multiply 0.5 lambda)
                                 (np/dot (:w params) (:w params)))]
    (np/add hinge regularizer)))

(def loss-and-grad
  "Value-and-gradient transform for the linear SVM objective."
  (jax/value-and-grad loss))

(def train-step
  "Jitted one-step primal SVM update for params, X, y, lambda, and learning rate."
  (jax/jit
    (fn [params x y lambda learning-rate]
      (let [[value gradients] (loss-and-grad params x y lambda)
            next-params (jax/tree-map
                          (fn [parameter gradient]
                            (np/subtract parameter (np/multiply learning-rate gradient)))
                          params
                          gradients)]
        [next-params value]))))

(defn rbf-gram
  "Computes K(a,b)=exp(-gamma*||a-b||^2) without a sample-pair loop.

  Squared distances use the identity ||a||^2 + ||b||^2 - 2*a.b. Axis sums are
  expanded into column/row tensors for broadcasting. Small negative distances
  from float32 cancellation are clamped before exponentiation. The internal
  scope disposes square, sum, matmul, subtraction, and clamp intermediates."
  [a b gamma]
  (jax/scoped
    (fn []
      (let [a-squared (np/expand-dims (np/sum (np/square a) 1) 1)
            b-squared (np/expand-dims (np/sum (np/square b) 1) 0)
            cross (np/matmul a (np/transpose b))
            distances (np/maximum 0
                        (np/subtract
                          (np/add a-squared b-squared)
                          (np/multiply 2 cross)))]
        (np/exp (np/multiply (np/negative gamma) distances))))))

(def kernel-decision
  "Jitted RBF support-vector decision function K(X, support-vectors) @ alpha-y + b."
  (jax/jit
    (fn [x support-vectors alpha-y intercept gamma]
      (np/add
        (np/matmul (rbf-gram x support-vectors gamma) alpha-y)
        intercept))))

(defn kernel-predict
  "Returns labels and disposes the intermediate kernel decision scores."
  [x support-vectors alpha-y intercept gamma]
  (jax/scoped
    #(np/sign
       (kernel-decision x support-vectors alpha-y intercept gamma))))

(defn train-linear-svm
  "Trains a primal linear SVM for a fixed number of full-batch steps.

  The caller retains ownership of initial-params, x, and y. Each generated step
  result owns the next state. Previous generated params and loss are disposed
  before advancing, so long training runs retain only current state plus data.
  A zero-epoch call returns the original params with a nil loss."
  [initial-params x y lambda learning-rate epochs]
  (loop [params initial-params
         previous-loss nil
         step-index 0]
    (if (>= step-index epochs)
      [params previous-loss]
      (let [[next-params next-loss]
            (train-step params x y lambda learning-rate)]
        (when (pos? step-index)
          (jax/dispose [params previous-loss]))
        (recur next-params next-loss (inc step-index))))))

(defn project-dual-alpha
  "Projects candidate multipliers onto 0<=alpha<=C and y^T alpha=0.

  Projection is solved as a one-dimensional Lagrange-multiplier search:
  alpha(tau)=clip(candidate-tau*y,0,C). A fixed 48-step bisection is fully
  traceable and deterministic; larger tau decreases y^T alpha."
  [candidate y c]
  (let [limit (np/add c (np/max (np/abs candidate)))]
    (loop [low (np/negative limit)
           high limit
           iteration 0]
      (if (= iteration 48)
        (np/clip (np/subtract candidate
                              (np/multiply (np/multiply 0.5 (np/add low high)) y))
                 0 c)
        (let [middle (np/multiply 0.5 (np/add low high))
              projected (np/clip
                          (np/subtract candidate (np/multiply middle y))
                          0 c)
              positive? (np/greater (np/sum (np/multiply y projected)) 0)
              next-low (np/where positive? middle low)
              next-high (np/where positive? high middle)]
          (recur next-low next-high (inc iteration)))))))

(defn dual-objective
  "Evaluates 1^T alpha - 1/2*(alpha*y)^T*K*(alpha*y)."
  [alpha gram y]
  (let [alpha-y (np/multiply alpha y)
        k-alpha-y (np/matmul gram alpha-y)]
    (np/subtract (np/sum alpha)
                 (np/multiply 0.5 (np/dot alpha-y k-alpha-y)))))

(def dual-train-step
  "Jitted projected-gradient ascent step for the C-SVM dual."
  (jax/jit
    (fn [alpha gram y c learning-rate]
      (let [alpha-y (np/multiply alpha y)
            gradient (np/subtract 1
                      (np/multiply y (np/matmul gram alpha-y)))
            candidate (np/add alpha (np/multiply learning-rate gradient))
            next-alpha (project-dual-alpha candidate y c)]
        [next-alpha (dual-objective next-alpha gram y)]))))

(defn dual-intercept
  "Computes the C-SVM intercept from free support vectors (0<alpha<C).

  If no numerical free support vector exists, the fallback averages all margin
  targets. This handles the degenerate bound-only case deterministically."
  [gram alpha y c]
  (jax/scoped
    (fn []
      (let [scores (np/matmul gram (np/multiply alpha y))
            targets (np/subtract y scores)
            epsilon 1e-5
            free (np/logical-and
                   (np/greater alpha epsilon)
                   (np/less alpha (np/subtract c epsilon)))
            count (np/sum (np/where free 1 0))
            mean-free (np/divide
                        (np/sum (np/where free targets 0))
                        (np/maximum count 1))
            fallback (np/mean targets)]
        (np/where (np/greater count 0) mean-free fallback)))))

(defn train-dual-svm
  "Solves the constrained dense C-SVM dual by projected gradient ascent.

  Caller-owned initial alpha, Gram matrix, and labels remain valid. Generated
  alpha/objective values from previous iterations are disposed. The returned
  alpha satisfies box and equality constraints up to floating-point tolerance."
  [initial-alpha gram y c learning-rate epochs]
  (loop [alpha initial-alpha
         previous-objective nil
         step-index 0]
    (if (>= step-index epochs)
      [alpha previous-objective]
      (let [[next-alpha objective]
            (dual-train-step alpha gram y c learning-rate)]
        (when (pos? step-index)
          (jax/dispose [alpha previous-objective]))
        (recur next-alpha objective (inc step-index))))))

(defn support-indices
  "Reads alpha once and returns Kiso indices with alpha greater than epsilon.

  This is a model-export/inspection operation, not an inner training loop, so
  one device-to-host readback is intentional. Prediction continues on device."
  [alpha epsilon]
  (->> (jax/to-clj alpha)
       (keep-indexed (fn [index value]
                       (when (> value epsilon) index)))
       vec))

(defn extract-support-vectors
  "Builds deployment data from trained multipliers.

  Returns :indices, :vectors X_sv, and :coefficients (alpha*y)_sv. The returned
  arrays are caller-owned and can be used directly by kernel-decision/predict."
  [x y alpha epsilon]
  (let [indices (support-indices alpha epsilon)]
    {:indices indices
     :vectors (np/call "take" x indices 0)
     :coefficients (np/call "take" (np/multiply alpha y) indices 0)}))
