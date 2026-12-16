(ns jax.example.jepa.losses
  "JEPA prediction and representation-collapse losses."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn invariance-loss
  "Computes JEPA prediction energy in representation space.

  For prediction P and EMA target T this returns mean(square(P - T)). No
  observation decoder or pixel loss is involved. The subtraction and square
  temporaries are disposed by the scope, and the returned scalar belongs to
  the caller."
  [prediction target]
  (jax/scoped #(np/mean (np/square (np/subtract prediction target)))))

(defn variance-loss
  "Computes the VICReg batch-variance hinge for a representation matrix.

  Standard deviation is measured over batch axis 0. Each feature with std below
  `gamma` contributes gamma - std, discouraging constant/collapsed dimensions.
  `epsilon` only stabilizes the square root. The one-argument form uses the
  documented reference defaults."
  ([representation] (variance-loss representation 1 1e-4))
  ([representation gamma epsilon]
   (jax/scoped
     (fn []
       (let [standard-deviation
             (np/sqrt (np/add (np/variance representation 0) epsilon))]
         (np/mean (np/maximum 0 (np/subtract gamma standard-deviation))))))))

(defn covariance-loss
  "Penalizes correlated feature dimensions through sample off-diagonal covariance.

  The batch is centered, X^T X / max(1, n-1) is formed, its diagonal is removed,
  and squared off-diagonal entries are averaged. Positive values reveal
  redundant dimensions even when each dimension individually has variance."
  [representation]
  (jax/scoped
    (fn []
      (let [centered (np/subtract representation (np/mean representation 0))
            count (first (jax/shape representation))
            covariance (np/divide (np/matmul (np/transpose centered) centered)
                                  (max 1 (dec count)))
            diagonal (np/diag (np/diag covariance))
            off-diagonal (np/subtract covariance diagonal)]
        (np/mean (np/square off-diagonal))))))

(defn representation-loss
  "Combines JEPA invariance, variance, and covariance regularizers.

  Variance and covariance are averaged across online prediction and EMA target
  representations so collapse on either side remains visible. `weights` supplies
  :variance and :covariance coefficients; the returned component map enables
  monitoring and debugging instead of exposing only an opaque total scalar."
  ([prediction target]
   (representation-loss prediction target {:variance 1 :covariance 1}))
  ([prediction target weights]
   (jax/scoped
     (fn []
       (let [invariance (invariance-loss prediction target)
             variance (np/multiply 0.5
                                   (np/add (variance-loss prediction)
                                           (variance-loss target)))
             covariance (np/multiply 0.5
                                     (np/add (covariance-loss prediction)
                                             (covariance-loss target)))
             total (np/add invariance
                           (np/multiply (:variance weights) variance)
                           (np/multiply (:covariance weights) covariance))]
         {:invariance invariance
          :variance variance
          :covariance covariance
          :total total})))))
