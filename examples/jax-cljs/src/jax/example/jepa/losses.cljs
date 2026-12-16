(ns jax.example.jepa.losses
  "JEPA prediction and representation-collapse losses."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn invariance-loss
  "Mean squared prediction error in representation space."
  [prediction target]
  (jax/scoped #(np/mean (np/square (np/subtract prediction target)))))

(defn variance-loss
  "VICReg hinge penalty for feature dimensions below gamma standard deviation."
  ([representation] (variance-loss representation 1 1e-4))
  ([representation gamma epsilon]
   (jax/scoped
     (fn []
       (let [standard-deviation
             (np/sqrt (np/add (np/variance representation 0) epsilon))]
         (np/mean (np/maximum 0 (np/subtract gamma standard-deviation))))))))

(defn covariance-loss
  "Mean squared off-diagonal covariance over a representation batch."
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
  "Returns JEPA invariance and VICReg anti-collapse components."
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
