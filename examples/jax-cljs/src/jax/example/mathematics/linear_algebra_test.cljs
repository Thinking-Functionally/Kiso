(ns jax.example.mathematics.linear-algebra-test
  "Kiso assertions for D2L Chapter 21 (Linear Algebra).

  Vitest is only the test host. Every assertion is evaluated by Kiso source;
  each check disposes the jax arrays it creates, as the examples require."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.mathematics.linear-algebra :as la]))

(defn- host [x] (jax/to-clj x))

(defn- close? [expected actual digits]
  (< (abs (- expected actual)) (* 0.5 (js/Math.pow 10 (- digits)))))

(defn- projects-and-angle-check []
  (let [v (np/array [1 3])
        w (np/array [2 1])
        projected (la/projection v w)
        ok (and (= "[2 1]" (pr-str (host (:vector projected))))
                (close? 0 (host (:residual-dot projected)) 6)
                (close? (/ js/Math.PI 4) (host (la/angle v w)) 6))]
    (jax/dispose [v w projected])
    ok))

(defn- least-squares-check []
  (let [design (np/array [[1 0] [1 1] [1 2]])
        target (np/array [1 2 2])
        fit (la/least-squares design target)
        ok (and (= "[1.1666666269302368 0.5]"
                   (pr-str (host (:coefficients fit))))
                (< (host (:max-normal-equation-residual fit)) 1e-5))]
    (jax/dispose [design target fit])
    ok))

(defn- geometry-check []
  (let [v (np/array [1 2 3])
        w (np/array [3 0 1])
        basis (np/array [[1 0] [0 1] [0 0]])
        geometry (la/vector-geometry v)
        cauchy (la/cauchy-margin v w)
        subspace (la/projection-onto-subspace v basis)
        ok (and (close? 14 (host (:squared-norm geometry)) 6)
                (>= (host (:gap cauchy)) 0)
                (= "[1 2 0]" (pr-str (host subspace))))]
    (jax/dispose [v w basis geometry cauchy subspace])
    ok))

(defn- random-cosine-check []
  (let [cosine (la/random-cosine-magnitude 1000 500)]
    (< (abs (- cosine (/ 1 (js/Math.sqrt 500)))) 0.015)))

(defn- hyperplane-check []
  (let [normal (np/array [3 4])
        point (np/array [2 0])
        score (la/hyperplane-distance point normal -1)]
    (close? 1 (host score) 6)))

(defn- compose-check []
  (let [rotation (np/array [[0 -1] [1 0]])
        shear (np/array [[1 1] [0 1]])
        first-map (la/compose-maps rotation shear)
        second-map (la/compose-maps shear rotation)
        ok (and (= "[[0 -1] [1 1]]" (pr-str (host first-map)))
                (= "[[1 -1] [1 0]]" (pr-str (host second-map))))]
    (jax/dispose [rotation shear first-map second-map])
    ok))

(defn- orthogonality-check []
  (let [rotation (np/array [[0 -1] [1 0]])
        point (np/array [3 2])
        orthogonality (la/orthogonality-residual rotation point)
        ok (close? 0 (host orthogonality) 6)]
    (jax/dispose [rotation point orthogonality])
    ok))

(defn- inverse-volume-check []
  (let [matrix (np/array [[1 2] [-1 3]])
        point (np/array [2 -1])
        roundtrip (la/inverse-roundtrip matrix point)
        factor (la/volume-factor matrix)
        ok (and (= "[2 -1]" (pr-str (host roundtrip)))
                (close? 5 (host factor) 5))]
    (jax/dispose [matrix point roundtrip factor])
    ok))

(defn- power-gershgorin-check []
  (let [matrix (np/array [[2 1] [1 2]])
        start (np/array [1 0])
        result (la/power-iteration matrix start 24)
        radii (la/gershgorin-radii
                (np/array [[4 1 0] [-1 4 0.5] [0.5 0 1]]))
        ok (and (close? 3 (host (:eigenvalue result)) 5)
                (= "[1 1.5 0.5]" (pr-str (host radii))))]
    (jax/dispose [matrix start result radii])
    ok))

(defn- low-rank-check []
  (let [matrix (np/array [[3 0] [0 2]])
        approximation (la/low-rank matrix 1)
        ok (and (= "[[3 0] [0 0]]" (pr-str (host (:matrix approximation))))
                (close? (/ 2 (js/Math.sqrt 13))
                        (host (:relative-error approximation)) 5))]
    (jax/dispose [matrix approximation])
    ok))

(defn- markov-check []
  (let [p (np/array [[0.5 0.25] [0.5 0.75]])
        stationary (np/array [1 2])
        decaying (np/array [1 -1])
        initial (np/array [1 0])
        stationary-residual (la/eigenpair-residual p stationary 1)
        decaying-residual (la/eigenpair-residual p decaying 0.25)
        after-fifty (la/markov-power p initial 50)
        final (host after-fifty)
        ok (and (close? 0 (host stationary-residual) 6)
                (close? 0 (host decaying-residual) 6)
                (close? (/ 1 3) (nth final 0) 6)
                (close? (/ 2 3) (nth final 1) 6))]
    (jax/dispose [p stationary decaying initial stationary-residual
                  decaying-residual after-fifty])
    ok))

(defn- transient-growth-check []
  (let [jordan (np/array [[0.99 10] [0 0.99]])
        initial (np/array [0 1])
        transient (la/matrix-power-vector jordan initial 50)
        norm (la/pseudoresolvent-norm jordan 0.5)
        ok (and (> (host (nth (host transient) 0)) 1)
                (> (host norm) 1))]
    (jax/dispose [jordan initial transient norm])
    ok))

(defn- complex-eigenvalue-check []
  (let [matrix (np/array [[1 2] [-1 3]])
        eigenvalues (la/eigenvalues-2x2 matrix)
        jacobians [(np/array [[0.9 0.2] [0 1.1]])
                   (np/array [[1.1 0] [0.1 0.8]])]
        ok (and (close? 2 (:real-part eigenvalues) 6)
                (close? 1 (:imaginary-part eigenvalues) 6)
                (> (la/jacobian-product-norm jacobians) 0))]
    (jax/dispose (into [matrix] jacobians))
    ok))

(defn- svd-pseudoinverse-check []
  (let [matrix (np/array [[3 0] [0 2]])
        target (np/array [6 4])
        diagnostics (la/svd-diagnostics matrix)
        inverse (la/pseudoinverse matrix 1e-6)
        recovered (np/matmul inverse target)
        ok (and (close? 3 (host (:spectral-norm diagnostics)) 5)
                (close? (js/Math.sqrt 13) (host (:frobenius-norm diagnostics)) 5)
                (close? 1.5 (host (:condition-number diagnostics)) 5)
                (= "[2 2]" (pr-str (host recovered))))]
    (jax/dispose [matrix target diagnostics inverse recovered])
    ok))

;; Every D2L Chapter 21 check, in the original test order.
(def cases
  [["projects a vector and computes its angle with a clipped cosine" projects-and-angle-check]
   ["solves least squares by normal equations and gives an orthogonal residual" least-squares-check]
   ["covers vector geometry, Cauchy-Schwarz, and subspace projection" geometry-check]
   ["shows random high-dimensional cosine concentrates near 1/sqrt(d)" random-cosine-check]
   ["computes a signed hyperplane distance from a normal vector" hyperplane-check]
   ["composes linear maps in the documented right-to-left order" compose-check]
   ["measures orthogonal-transform preservation and determinant composition" orthogonality-check]
   ["round-trips an invertible map and exposes determinant volume scaling" inverse-volume-check]
   ["uses power iteration and Gershgorin bounds" power-gershgorin-check]
   ["constructs an Eckart-Young low-rank approximation from SVD" low-rank-check]
   ["checks eigendirections and Markov power convergence" markov-check]
   ["exposes non-normal transient growth despite stable eigenvalues" transient-growth-check]
   ["finds complex 2x2 eigenvalues and measures changing Jacobian products" complex-eigenvalue-check]
   ["derives SVD norms, condition number, and pseudoinverse" svd-pseudoinverse-check]])

(defn titles
  "Check titles as a JS array, in original order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
