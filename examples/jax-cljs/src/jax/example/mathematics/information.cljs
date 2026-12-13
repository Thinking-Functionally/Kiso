(ns jax.example.mathematics.information
  "Runnable examples following D2L Chapter 25, Information Theory.

  Probabilities are clamped only to a tiny positive epsilon before logarithms.
  Entropy is H(p), cross entropy is H(p,q), KL is their difference, and mutual
  information is sum p(x,y) log(p(x,y)/(p(x)p(y)))."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(def ^:private epsilon 1e-12)

(defn safe-log
  "Elementwise log with a lower bound for zero-probability terms."
  [p]
  (np/log (np/maximum p epsilon)))

(defn entropy
  "Shannon entropy in nats: -sum p log p."
  [p]
  (jax/scoped #(np/negative (np/sum (np/multiply p (safe-log p))))))

(defn cross-entropy
  "Cross entropy H(p,q)=-sum p log q."
  [p q]
  (jax/scoped #(np/negative (np/sum (np/multiply p (safe-log q))))))

(defn kl-divergence
  "KL(p||q)=sum p log(p/q), with finite zero-probability handling."
  [p q]
  (jax/scoped
    #(np/sum
       (np/multiply p (np/subtract (safe-log p) (safe-log q))))))

(defn mutual-information
  "Mutual information of a discrete joint table p(x,y)."
  [joint]
  (jax/scoped
    (fn []
      (let [px (np/sum joint 1)
            py (np/sum joint 0)
            px-expanded (np/expand-dims px 1)
            py-expanded (np/expand-dims py 0)
            independent (np/multiply px-expanded py-expanded)
            ratio (np/divide joint (np/maximum independent epsilon))]
        (np/sum (np/multiply joint (safe-log ratio)))))))
