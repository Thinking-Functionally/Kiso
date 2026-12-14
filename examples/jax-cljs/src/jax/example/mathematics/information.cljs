(ns jax.example.mathematics.information
  "Runnable examples following D2L Chapter 25, Information Theory.

  Probabilities are clamped only to a tiny positive epsilon before logarithms.
  Entropy is H(p), cross entropy is H(p,q), KL is their difference, and mutual
  information is sum p(x,y) log(p(x,y)/(p(x)p(y)))."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(def ^:private epsilon 1e-12)

;; D2L 25.1 finite-log helper for density/entropy experiments
(defn safe-log
  "Elementwise log with a lower bound for zero-probability terms."
  [p]
  (np/log (np/maximum p epsilon)))

;; D2L 25.1 Shannon Entropy
(defn entropy
  "Shannon entropy in nats: -sum p log p."
  [p]
  (jax/scoped #(np/negative (np/sum (np/multiply p (safe-log p))))))

;; D2L 25.1 Cross-Entropy
(defn cross-entropy
  "Cross entropy H(p,q)=-sum p log q."
  [p q]
  (jax/scoped #(np/negative (np/sum (np/multiply p (safe-log q))))))

;; D2L 25.2 Coding, Compression, and Perplexity
(defn perplexity
  "exp(H(p,q)), the equivalent uniform vocabulary size for cross-entropy."
  [p q]
  (np/exp (cross-entropy p q)))

;; D2L 25.3 KL Divergence
(defn kl-divergence
  "KL(p||q)=sum p log(p/q), with finite zero-probability handling."
  [p q]
  (jax/scoped
    #(np/sum
       (np/multiply p (np/subtract (safe-log p) (safe-log q))))))

;; D2L 25.3 Divergences and Distances: total variation
(defn total-variation
  "Bounded distance 1/2*sum |p-q|."
  [p q]
  (jax/scoped #(np/multiply 0.5 (np/sum (np/abs (np/subtract p q))))))

;; D2L 25.3 Jensen-Shannon Divergence
(defn jensen-shannon
  "Symmetric, bounded Jensen-Shannon divergence with log base e."
  [p q]
  (jax/scoped
    (fn []
      (let [m (np/multiply 0.5 (np/add p q))]
        (np/multiply 0.5
          (np/add (kl-divergence p m) (kl-divergence q m)))))))

;; D2L 25.4 Test Functions and Optimal Transport: 1D W1
(defn wasserstein-1d
  "Empirical 1D W1 distance: mean absolute quantile difference."
  [source target]
  (jax/scoped
    #(np/mean (np/abs (np/subtract (np/sort source) (np/sort target))))))

;; D2L 25.5 Scores / Hyvärinen Score Matching
(defn score-matching-1d
  "1D Hyvärinen objective for linear score s(x)=alpha*x: 0.5*s^2+s'."
  [samples alpha]
  (jax/scoped
    (fn []
      (let [score (np/multiply alpha samples)]
        (np/mean (np/add (np/multiply 0.5 (np/square score)) alpha))))))

;; D2L 25.6 Mutual Information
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

;; D2L 25.6 Fano's Inequality
(defn fano-bound
  "Fano lower bound H_b(error)+error*log(classes-1) for a classifier."
  [error-rate classes]
  (jax/scoped
    (fn []
      (let [success (np/subtract 1 error-rate)
            entropy-value (np/negative
                            (np/add
                              (np/multiply error-rate (safe-log error-rate))
                              (np/multiply success (safe-log success))))]
        (np/add entropy-value
                (np/multiply error-rate (np/log (np/subtract classes 1))))))))

;; D2L 25.7 InfoNCE and MI lower bound
(defn infonce-loss
  "Mean softmax cross-entropy for paired positives on the matrix diagonal."
  [similarities]
  (jax/scoped
    (fn []
      (let [positive (np/diag similarities)
            log-partition (np/log (np/sum (np/exp similarities) 1))]
        (np/mean (np/subtract log-partition positive))))))
