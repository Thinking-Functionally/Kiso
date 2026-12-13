(ns jax.example.mathematics.probability
  "Runnable examples following D2L Chapter 24, Probability and Statistics.

  The examples connect empirical moments, Gaussian maximum likelihood, and a
  conjugate Beta-Bernoulli Bayesian update. These are the foundational objects
  behind sample uncertainty and the prediction-minus-observation gradients of
  exponential-family models."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn sample-moments
  "Returns population mean and maximum-likelihood variance of a sample."
  [samples]
  (jax/scoped
    (fn []
      (let [mean (np/mean samples)
            centered (np/subtract samples mean)]
        {:mean mean
         :variance (np/mean (np/square centered))}))))

(def gaussian-mle
  "Alias for the Gaussian MLE: sample mean and n-divided variance."
  sample-moments)

(defn bernoulli-posterior-mean
  "Beta(alpha,beta) posterior mean after successes/total Bernoulli trials."
  [alpha beta successes trials]
  (np/divide (np/add alpha successes)
             (np/add (np/add alpha beta) trials)))
