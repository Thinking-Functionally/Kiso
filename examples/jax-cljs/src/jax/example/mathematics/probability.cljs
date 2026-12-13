(ns jax.example.mathematics.probability
  "Runnable examples following D2L Chapter 24, Probability and Statistics.

  The examples connect empirical moments, Gaussian maximum likelihood, and a
  conjugate Beta-Bernoulli Bayesian update. These are the foundational objects
  behind sample uncertainty and the prediction-minus-observation gradients of
  exponential-family models."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

;; D2L 24.1.1.1 From Bins to a Density
(defn bin-probability-to-density
  "D2L 24.1.1.1: dart CDF F(r)=r^2 and density at a bin center.

  For every width epsilon, the centered interval probability is
  (r+epsilon/2)^2-(r-epsilon/2)^2 and its probability-per-width limit is 2r.
  Returned plain maps are intended for reporting exact reference values."
  [radius widths]
  (mapv
    (fn [width]
      (let [lower (- radius (/ width 2))
            upper (+ radius (/ width 2))
            probability (- (* upper upper) (* lower lower))]
        {:width width
         :probability probability
         :density (/ probability width)}))
    widths))

;; D2L 24.5 Statistical Estimation: sample moments
(defn sample-moments
  "Returns population mean and maximum-likelihood variance of a sample."
  [samples]
  (jax/scoped
    (fn []
      (let [mean (np/mean samples)
            centered (np/subtract samples mean)]
        {:mean mean
         :variance (np/mean (np/square centered))}))))

;; D2L 24.6.1 Maximum Likelihood Gaussian parameters
(def gaussian-mle
  "Alias for the Gaussian MLE: sample mean and n-divided variance."
  sample-moments)

;; D2L 24.8 Bayesian Computation: Beta-Bernoulli posterior mean
(defn bernoulli-posterior-mean
  "Beta(alpha,beta) posterior mean after successes/total Bernoulli trials."
  [alpha beta successes trials]
  (np/divide (np/add alpha successes)
             (np/add (np/add alpha beta) trials)))

;; D2L 24.6.1 Gaussian Maximum Likelihood
(defn gaussian-log-likelihood
  "Summed log N(x|mu,variance) likelihood for one univariate Gaussian."
  [samples mean-value variance]
  (jax/scoped
    (fn []
      (let [n (np/call "size" samples)
            squared (np/sum (np/square (np/subtract samples mean-value)))]
        (np/subtract
          (np/multiply -0.5
            (np/add (np/multiply n (np/log (np/multiply 2 js/Math.PI variance)))
                    (np/divide squared variance)))
          0)))))

;; D2L 24.6.2 Fisher Information
(defn bernoulli-fisher-information
  "Fisher information for n Bernoulli(p) observations."
  [p trials]
  (np/divide trials (np/multiply p (np/subtract 1 p))))

;; D2L 24.5.1 Statistical Error Bars / Standard Error
(defn standard-error
  "Unbiased sample standard deviation divided by sqrt(n)."
  [samples]
  (jax/scoped
    (fn []
      (let [n (np/call "size" samples)
            mean-value (np/mean samples)
            centered (np/subtract samples mean-value)
            sample-variance (np/divide
                              (np/sum (np/square centered))
                              (np/subtract n 1))]
        (np/divide (np/sqrt sample-variance) (np/sqrt n))))))

;; D2L 24.9.2 Hoeffding Concentration
(defn hoeffding-tail-bound
  "Hoeffding two-sided bound 2*exp(-2*n*eps^2/(b-a)^2)."
  [trials epsilon lower upper]
  (jax/scoped
    (fn []
      (let [width (np/subtract upper lower)]
        (np/multiply 2
          (np/exp
            (np/negative
              (np/divide
                (np/multiply 2 trials (np/square epsilon))
                (np/square width)))))))))

;; D2L 24.7 Latent Variables, ELBO, and EM
(defn toy-elbo
  "Evidence bound -KL(N(qmean,qvar)||N(priormean,1)) for a toy model."
  [qmean prior-mean qvar]
  (jax/scoped
    #(np/negative
       (np/multiply 0.5
         (np/add
           (np/subtract (np/add qvar (np/square (np/subtract qmean prior-mean))) 1)
           (np/negative (np/log qvar)))))))

;; D2L 24.11 Naive Bayes: Gaussian decision path
(defn gaussian-naive-bayes
  "Two-class Gaussian Naive Bayes prediction from dense labeled examples.

  Priors, means, and diagonal variances are computed for labels 0 and 1. A
  variance floor prevents zero-width likelihoods for this small demonstration."
  [x y query]
  (jax/scoped
    (fn []
      (let [one y
            zero (np/subtract 1 y)
            n0 (np/sum zero)
            n1 (np/sum one)
            mean0 (np/divide (np/sum (np/multiply (np/expand-dims zero 1) x) 0) n0)
            mean1 (np/divide (np/sum (np/multiply (np/expand-dims one 1) x) 0) n1)
            centered0 (np/subtract x mean0)
            centered1 (np/subtract x mean1)
            variance0 (np/add 1e-6
                       (np/divide
                         (np/sum (np/multiply (np/expand-dims zero 1)
                                              (np/square centered0)) 0)
                         n0))
            variance1 (np/add 1e-6
                       (np/divide
                         (np/sum (np/multiply (np/expand-dims one 1)
                                              (np/square centered1)) 0)
                         n1))
            prior0 (np/divide n0 (np/add n0 n1))
            prior1 (np/divide n1 (np/add n0 n1))
            q0 (np/sum
                 (np/add (np/log variance0)
                         (np/divide (np/square (np/subtract query mean0))
                                    variance0)) 1)
            q1 (np/sum
                 (np/add (np/log variance1)
                         (np/divide (np/square (np/subtract query mean1))
                                    variance1)) 1)
            score0 (np/subtract q0 (np/multiply 2 (np/log prior0)))
            score1 (np/subtract q1 (np/multiply 2 (np/log prior1)))]
        (np/call "argmin" (np/stack [score0 score1] 1) 1)))))

;; D2L 24.3 Named Distributions: Gaussian density
(defn gaussian-log-pdf
  "Univariate Gaussian log-density at x."
  [x mean-value variance]
  (jax/scoped
    #(np/multiply -0.5
       (np/add (np/log (np/multiply 2 js/Math.PI variance))
               (np/divide (np/square (np/subtract x mean-value)) variance)))))

;; D2L 24.3 Named Distributions: Bernoulli mass
(defn bernoulli-log-pmf
  "Elementwise Bernoulli log mass x*log(p)+(1-x)*log(1-p)."
  [x p]
  (jax/scoped
    #(np/add (np/multiply x (np/log p))
             (np/multiply (np/subtract 1 x) (np/log (np/subtract 1 p))))))

;; D2L 24.5.1 Confidence Intervals
(defn confidence-interval
  "Normal approximation mean +/- z * standard error."
  [samples z-value]
  (jax/scoped
    (fn []
      (let [mean-value (np/mean samples)
            radius (np/multiply z-value (standard-error samples))]
        {:mean mean-value
         :lower (np/subtract mean-value radius)
         :upper (np/add mean-value radius)}))))

;; D2L 24.7.2 Expectation-Maximization
(defn mixture-em-step
  "One EM update for a two-component 1D Gaussian mixture with shared variance.

  The E step computes softmax responsibilities from component densities. The
  M step updates mixing weights and means. This is a full dense E/M iteration,
  not a hidden optimizer approximation."
  [observations means weights variance]
  (jax/scoped
    (fn []
      (let [x (np/expand-dims observations 1)
            mu (np/expand-dims means 0)
            log-density (np/add
                          (np/log weights)
                          (np/multiply -0.5
                            (np/add
                              (np/log (np/multiply 2 js/Math.PI variance))
                              (np/divide (np/square (np/subtract x mu)) variance))))
            maxima (np/max log-density 1 {:keepdims true})
            stable (np/subtract log-density maxima)
            exp-stable (np/exp stable)
            responsibilities (np/divide exp-stable
                              (np/expand-dims (np/sum exp-stable 1) 1))
            counts (np/sum responsibilities 0)
            next-means (np/divide
                         (np/sum (np/multiply responsibilities x) 0)
                         counts)
            next-weights (np/divide counts (np/call "size" observations))]
        {:responsibilities responsibilities
         :means next-means
         :weights next-weights}))))

;; D2L 24.8.2 Markov Chain Monte Carlo / Metropolis-Hastings
(defn metropolis-normal-step
  "One symmetric-proposal Metropolis step targeting N(0,1).

  accept-uniform is supplied explicitly to make the kernel deterministic in
  tests. Production callers can draw it from a uniform random sampler."
  [current proposal accept-uniform]
  (let [log-ratio (* -0.5 (- (* proposal proposal) (* current current)))
        acceptance (min 1.0 (js/Math.exp log-ratio))]
    (if (< accept-uniform acceptance) proposal current)))

;; D2L 24.11.2.1 Maximum Likelihood and Smoothing
(defn fit-bernoulli-nb
  "D2L 24.11.2: fit a binary-feature Bernoulli Naive Bayes classifier.

  For class y, theta_iy=(n_iy+alpha)/(n_y+2alpha). alpha=0 is raw maximum
  likelihood; alpha=1 is Laplace smoothing. Priors are n_y/n."
  [x y alpha]
  (jax/scoped
    (fn []
      (let [rows (jax/shape x 0)
            features (jax/shape x 1)
            classes 2
            mask0 (np/astype (np/equal y 0) :int32)
            mask1 (np/astype (np/equal y 1) :int32)
            n0 (np/sum mask0)
            n1 (np/sum mask1)
            active0 (np/sum (np/multiply (np/expand-dims mask0 1) x) 0)
            active1 (np/sum (np/multiply (np/expand-dims mask1 1) x) 0)
            denom0 (np/add n0 (np/multiply 2 alpha))
            denom1 (np/add n1 (np/multiply 2 alpha))
            theta0 (np/divide (np/add active0 alpha) denom0)
            theta1 (np/divide (np/add active1 alpha) denom1)]
        {:classes classes
         :features features
         :priors (np/stack [(np/divide n0 rows) (np/divide n1 rows)] 0)
         :theta (np/stack [theta0 theta1] 0)}))))

;; D2L 24.11.2.2 Scores in Log Space
(defn bernoulli-nb-log-scores
  "D2L 24.11.2.2: log prior + sum_i log p(x_i|y) for each query and class."
  [model queries]
  (jax/scoped
    (fn []
      (let [theta (:theta model)
            priors (:priors model)
            weights (np/log (np/divide theta (np/subtract 1 theta)))
            offsets (np/add (np/log priors)
                            (np/sum (np/log (np/subtract 1 theta)) 1))]
        (np/squeeze
          (np/add (np/matmul queries (np/transpose weights))
                  (np/expand-dims offsets 0)))))))

;; D2L 24.11.2.3 Linear Decision Boundaries
(defn bernoulli-nb-weights
  "D2L 24.11.2.3 affine representation weights and offsets of class scores."
  [model]
  (jax/scoped
    (fn []
      (let [theta (:theta model)]
        {:weights (np/log (np/divide theta (np/subtract 1 theta)))
         :offsets (np/add (np/log (:priors model))
                          (np/sum (np/log (np/subtract 1 theta)) 1))}))))
