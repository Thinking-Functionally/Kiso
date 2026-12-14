(ns jax.example.mathematics.linear-algebra
  "Runnable examples following D2L Chapter 21, Linear Algebra.

  The examples cover geometric projection and least squares (21.1), matrices as
  maps and composition (21.2), eigendirections via power iteration (21.3-21.4),
  and SVD/Eckart-Young low-rank approximation (21.5). Full general eig for
  non-symmetric matrices is not exported by jax-js, so the chapter's practical
  dominant-eigenpair experiment is implemented with matrix-vector products."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.numpy.linalg :as linalg]
            [jax.random :as random]))

;; D2L 21.1.1 Vectors and Their Geometry
(defn vector-geometry
  "D2L 21.1.1: dot-product length facts."
  [v]
  (jax/scoped
    (fn []
      (let [squared-norm (np/dot v v)]
        {:squared-norm squared-norm
         :norm (np/sqrt squared-norm)}))))

;; D2L 21.1.1.2 Projection onto a Line
(defn projection
  "D2L 21.1.1.2: projection onto span(w) and orthogonal residual."
  [v w]
  (jax/scoped
    (fn []
      (let [coefficient (np/divide (np/dot v w) (np/dot w w))
            projected (np/multiply coefficient w)
            residual (np/subtract v projected)]
        {:vector projected
         :residual residual
         :residual-dot (np/dot residual w)}))))

;; D2L 21.1.1.3 Cauchy-Schwarz and the Angle
(defn cauchy-margin
  "D2L 21.1.1.3: Cauchy-Schwarz upper-bound gap."
  [v w]
  (jax/scoped
    (fn []
      (let [lhs (np/multiply (np/dot v v) (np/dot w w))
            rhs (np/square (np/dot v w))]
        {:gap (np/subtract lhs rhs)
         :tight? (np/less-equal (np/abs (np/subtract lhs rhs)) 1e-6)}))))

;; D2L 21.1.1.3 Cauchy-Schwarz and the Angle
(defn angle
  "D2L 21.1.1.3: vector angle from clipped cosine."
  [v w]
  (jax/scoped
    (fn []
      (let [cosine (np/divide (np/dot v w)
                              (np/multiply (linalg/norm v) (linalg/norm w)))]
        (np/call "arccos" (np/clip cosine -1 1))))))

;; D2L 21.1.2 Subspaces and Least Squares
(defn projection-onto-subspace
  "D2L 21.1.2: projection onto a basis's column space."
  [v basis]
  (jax/scoped
    (fn []
      (let [basis-t (np/transpose basis)
            coordinates (linalg/solve (np/matmul basis-t basis)
                                      (np/matmul basis-t v))]
        (np/matmul basis coordinates)))))

;; D2L 21.1.2.3 Least Squares
(defn least-squares
  "Solves min ||A x-b||^2 with normal equations and checks orthogonality."
  [design target]
  (jax/scoped
    (fn []
      (let [design-t (np/transpose design)
            gram (np/matmul design-t design)
            rhs (np/matmul design-t target)
            coefficients (linalg/solve gram rhs)
            fitted (np/matmul design coefficients)
            residual (np/subtract target fitted)
            normal-equation-residual (np/matmul design-t residual)]
        {:coefficients coefficients
         :fitted fitted
         :residual residual
         :max-normal-equation-residual
         (np/max (np/abs normal-equation-residual))}))))

;; D2L 21.1.3 High-dimensional geometry
(defn random-cosine-magnitude
  "D2L 21.1.3: high-dimensional random cosine concentration."
  [sample-count dimension]
  (let [a (random/normal (random/key 11) [sample-count dimension])
        b (random/normal (random/key 29) [sample-count dimension])
        result (jax/scoped
                 (fn []
                   (let [dots (np/sum (np/multiply a b) 1)
                         norms (np/multiply
                                 (np/sqrt (np/sum (np/square a) 1))
                                 (np/sqrt (np/sum (np/square b) 1)))]
                     (np/mean (np/abs (np/divide dots norms))))))]
    (let [value (jax/to-clj result)]
      (jax/dispose [a b result])
      value)))

;; D2L 21.1.3 Hyperplanes and signed distance
(defn hyperplane-distance
  "D2L 21.1.3: signed Euclidean hyperplane distance."
  [point normal bias]
  (jax/scoped
    #(np/divide (np/add (np/dot normal point) bias)
                (linalg/norm normal))))

;; D2L 21.2.1.2 Composition
(defn compose-maps
  "Returns A*B, meaning apply B first and A second."
  [a b]
  (np/matmul a b))

;; D2L 21.2.1.3 Orthogonal Matrices
(defn orthogonality-residual
  "D2L 21.2.1.3: norm-preservation residual for an orthogonal map."
  [matrix point]
  (jax/scoped
    #(let [transformed (np/matmul matrix point)]
       (np/subtract (np/dot transformed transformed)
                    (np/dot point point)))))

;; D2L 21.2.2 Invertibility
(defn inverse-roundtrip
  "Computes A^-1(Ax), checking the undoable-map interpretation."
  [matrix point]
  (jax/scoped
    #(linalg/solve matrix (np/matmul matrix point))))

;; D2L 21.2.3 Determinants
(defn volume-factor
  "Returns absolute determinant, the volume scaling of a linear map."
  [matrix]
  (np/abs (linalg/det matrix)))

;; D2L 21.3.1.1 Eigenvectors and Eigenvalues
(defn eigenpair-residual
  "Returns ||A v-lambda v||, a direct eigenpair equation check."
  [matrix vector eigenvalue]
  (jax/scoped
    #(linalg/norm
       (np/subtract (np/matmul matrix vector)
                    (np/multiply eigenvalue vector)))))

;; D2L 21.3.1.2 Characteristic Polynomial
(defn eigenvalues-2x2
  "Closed-form eigenvalue pair of a real 2x2 matrix."
  [matrix]
  (let [rows (jax/to-clj matrix)
        [a b] (nth rows 0)
        [c d] (nth rows 1)
        real (/ (+ a d) 2)
        discriminant (- (* (- a d) (- a d)) (* -4 b c))]
    {:real-part real
     :imaginary-part (if (neg? discriminant)
                       (js/Math.sqrt (/ (- discriminant) 4))
                       0)
     :real-offset (if (neg? discriminant)
                    0
                    (js/Math.sqrt (/ discriminant 4)))}))

;; D2L 21.3.1.3 Powers and Diagonalization
(defn markov-power
  "Applies a Markov matrix k times, disposing each prior intermediate state."
  [matrix initial iterations]
  (loop [state initial index 0]
    (if (>= index iterations)
      state
      (let [next-state (np/matmul matrix state)]
        (when (pos? index) (jax/dispose state))
        (recur next-state (inc index))))))

;; D2L 21.4.1.1 Gershgorin Discs
(defn gershgorin-radii
  "Returns each row's off-diagonal absolute-value sum."
  [matrix]
  (jax/scoped
    (fn []
      (np/subtract (np/sum (np/abs matrix) 1)
                   (np/abs (np/call "diag" matrix))))))

;; D2L 21.4.1.2 Power Iteration
(defn power-iteration
  "Estimates a dominant eigenpair using normalized matrix-vector products.

  The jax arrays produced at every iteration are disposed before replacement;
  only the final vector and Rayleigh quotient remain caller-owned."
  [matrix initial iterations]
  (loop [v (np/divide initial (linalg/norm initial))
         index 0]
    (if (>= index iterations)
      (let [matrix-v (np/matmul matrix v)
            eigenvalue (np/divide (np/dot v matrix-v)
                                  (np/dot v v))]
        (jax/dispose matrix-v)
        {:vector v :eigenvalue eigenvalue})
      (let [matrix-v (np/matmul matrix v)
            next-v (np/divide matrix-v (linalg/norm matrix-v))]
        (when (pos? index) (jax/dispose v))
        (recur next-v (inc index))))))

;; D2L 21.4.2.3 Transient Growth
(defn matrix-power-vector
  "Applies the same matrix repeatedly to expose transient behavior."
  [matrix vector exponent]
  (markov-power matrix vector exponent))

;; D2L 21.4.2.4 Pseudospectra / Resolvent
(defn pseudoresolvent-norm
  "Returns ||(A-zI)^-1||_2=1/sigma_min(A-zI) for a real z."
  [matrix z]
  (let [shifted (np/subtract matrix
                            (np/multiply z (np/identity (count (jax/shape matrix)))))
        [_ singular-values _] (linalg/svd shifted)]
    (jax/scoped
      #(np/divide 1 (np/min singular-values)))))

;; D2L 21.4.2.5 Products of Jacobians
(defn jacobian-product-norm
  "Spectral norm of a product of changing Jacobians in application order."
  [jacobians]
  (let [product (reduce np/matmul jacobians)
        [_ singular-values _] (linalg/svd product)
        result (np/max singular-values)]
    (let [value (jax/to-clj result)]
      (jax/dispose [product singular-values result])
      value)))

;; D2L 21.5.1 and 21.5.3 SVD norms and conditioning
(defn svd-diagnostics
  "Returns singular-value-derived spectral/Frobenius norms and condition."
  [matrix]
  (let [[_ singular-values _] (linalg/svd matrix)]
    (jax/scoped
      (fn []
        (let [largest (np/max singular-values)
              smallest (np/min singular-values)]
          {:singular-values singular-values
           :spectral-norm largest
           :frobenius-norm (np/sqrt (np/sum (np/square singular-values)))
           :condition-number (np/divide largest smallest)})))))

;; D2L 21.5.2 Eckart-Young / Low-Rank Approximation
(defn low-rank
  "Returns the Eckart-Young rank-r SVD truncation and relative Frobenius error."
  [matrix rank]
  (let [[u singular-values vh] (linalg/svd matrix)]
    (jax/scoped
      (fn []
        (let [indices (range rank)
              u-r (np/call "take" u indices 1)
              s-r (np/call "take" singular-values indices)
              vh-r (np/call "take" vh indices 0)
              reconstruction (np/matmul
                               (np/multiply u-r s-r)
                               vh-r)
              error (np/divide
                      (linalg/norm (np/subtract matrix reconstruction))
                      (linalg/norm matrix))]
          (jax/dispose [u singular-values vh])
          {:matrix reconstruction
           :relative-error error
           :singular-values s-r})))))

;; D2L 21.5.3 Pseudoinverse
(defn pseudoinverse
  "Moore-Penrose pseudoinverse V*diag(1/sigma)*U^T with a cutoff."
  [matrix tolerance]
  (let [[u singular-values vh] (linalg/svd matrix)
        inverse-values (np/where (np/greater singular-values tolerance)
                                (np/reciprocal singular-values) 0)]
    (jax/scoped
      #(np/matmul (np/transpose vh)
                  (np/multiply inverse-values (np/transpose u))))))
