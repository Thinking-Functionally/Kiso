(ns jax.example.mathematics.probability-test
  "Kiso assertions for D2L Chapter 24 (Probability and Statistical Learning).

  Vitest is only the test host. Density probabilities, iteration, and all
  assertions are evaluated by Kiso source. Each check runs in a jax scope so
  the arrays it creates are released afterwards."
  (:require [jax.core :as jax]
            [jax.nn :as nn]
            [jax.numpy :as np]
            [jax.random :as random]
            [jax.example.mathematics.probability :as probability]))

(defn- close? [expected actual tolerance]
  (< (abs (- expected actual)) tolerance))

(defn- flat [x]
  (if (sequential? x) (vec (mapcat flat x)) [x]))

(defn- close-all? [expected actual tolerance]
  (let [e (flat expected)
        a (flat actual)]
    (and (= (count e) (count a))
         (every? true? (map #(close? %1 %2 tolerance) e a)))))

(defn- host [x] (jax/to-clj x))

;; Same semantics as vitest toBeCloseTo(expected, digits).
(defn- close-to? [expected actual digits]
  (< (abs (- expected actual)) (* 0.5 (js/Math.pow 10 (- digits)))))

(defn- ints [xs] (np/astype (np/array xs) :int32))

(defn- sign-rows [n]
  (vec (for [i (range (js/Math.pow 2 n))]
         (vec (for [b (range n)]
                (if (odd? (js/Math.floor (/ i (js/Math.pow 2 b)))) 1 -1))))))

(defn- standard-normal-pdf [x]
  (np/divide (np/exp (np/multiply -0.5 (np/square x)))
             (js/Math.sqrt (* 2 js/Math.PI))))

(defn bins-to-density-check []
  (let [bins (probability/bin-probability-to-density
               0.5 [0.1 0.01 0.001])]
    (and
      (= 3 (count bins))
      (every?
        (fn [bin]
          (and
            (close? (:width bin) (:probability bin) 1e-10)
            (close? 1 (:density bin) 1e-10)))
        bins))))

;; D2L 24.2 Joint Distributions and Transformations
(defn dart-densities-check []
  (jax/scoped
    (fn []
      (let [x (np/array 0.6)]
        (and (close? (* (/ 2 js/Math.PI) 0.8)
                     (host (probability/dart-marginal-density x)) 1e-5)
             (close? 0.625 (host (probability/dart-conditional-density x)) 1e-5))))))

(defn total-variance-check []
  (jax/scoped
    (fn []
      (let [r (host (probability/total-variance
                     (np/array [0.2 0.8]) (np/array [3 -1]) (np/array [1 1])))]
        (and (close? -0.2 (:mean r) 1e-5)
             (close? 1 (:within r) 1e-5)
             (close? 2.56 (:between r) 1e-5)
             (close? 3.56 (:total r) 1e-5))))))

(defn discrete-covariance-check []
  (jax/scoped
    (fn []
      (let [theta 0.3
            probs (np/array [(/ theta 2) (/ (- 1 theta) 2)
                             (/ (- 1 theta) 2) (/ theta 2)])
            r (host (probability/discrete-covariance
                     (np/array [1 1 3 3]) (np/array [-1 3 -1 3]) probs))]
        (and (close? (- (* 4 theta) 2) (:covariance r) 1e-5)
             (close? (- (* 2 theta) 1) (:correlation r) 1e-5)
             (close? 3.4 (host (probability/variance-of-sum 1 4 (:covariance r))) 1e-5))))))

(defn covariance-matrix-check []
  (jax/scoped
    (fn []
      (let [x (np/array [[1 0] [-1 0] [0 2] [0 -2]])
            sigma (probability/covariance-matrix x)]
        (and (close-all? [[0.5 0] [0 2]] (host sigma) 1e-5)
             (close? 2.5 (host (probability/projection-variance
                                sigma (np/array [1 1]))) 1e-5))))))

(defn change-of-variables-check []
  (jax/scoped
    (fn []
      (let [square (probability/change-of-variables-density
                     standard-normal-pdf #(np/multiply 2 %) (np/array [2 -2]))
            via-exp (probability/change-of-variables-density
                      standard-normal-pdf np/exp (np/array [(js/Math.log 2)]))]
        (and (close? (* 0.5 0.05399097) (host square) 1e-5)
             (close? (host (probability/lognormal-density (np/array 2)))
                     (host via-exp) 1e-5)
             (close? 0.6577 (host (probability/lognormal-density
                                   (np/array (js/Math.exp -1)))) 1e-3))))))

(defn jacobian-log-density-check []
  (jax/scoped
    (fn []
      (let [log-px (fn [x] (np/negative
                             (np/add (np/multiply 0.5 (np/sum (np/square x)))
                                     (js/Math.log (* 2 js/Math.PI)))))
            scale (fn [x] (np/multiply x (np/array [2 3])))
            polar (fn [p]
                    (let [r (np/sum (np/multiply p (np/array [1 0])))
                          t (np/sum (np/multiply p (np/array [0 1])))]
                      (np/stack [(np/multiply r (np/cos t))
                                 (np/multiply r (np/sin t))])))
            x (np/array [1 1])]
        (and (close? (js/Math.log 6)
                     (host (probability/log-abs-det-jacobian scale x)) 1e-4)
             (close? (- (host (log-px x)) (js/Math.log 6))
                     (host (probability/jacobian-log-density log-px scale x)) 1e-4)
             (close? (js/Math.log 2)
                     (host (probability/log-abs-det-jacobian polar (np/array [2 0.5])))
                     1e-4))))))

;; D2L 24.4 The Exponential Family
(defn exponential-form-check []
  (jax/scoped
    (fn []
      (let [eta (probability/bernoulli-natural-parameter (np/array (/ 9 13)))
            a (probability/bernoulli-log-partition eta)
            poisson (probability/poisson-natural-form 4 3)
            gauss (probability/gaussian-natural-form 0.5 2)
            x (np/array 1.3)]
        (and (close? (js/Math.log 2.25) (host eta) 1e-5)
             (close? (js/Math.log 3.25) (host a) 1e-5)
             (close? (js/Math.log (/ 9 13))
                     (host (probability/exponential-family-log-density
                            0 (np/array 1) eta a)) 1e-5)
             (close? (- (* 3 (js/Math.log 4)) 4 (js/Math.log 6))
                     (host (probability/exponential-family-log-density
                            (:log-h poisson) (np/array 3)
                            (:eta poisson) (:log-partition poisson))) 1e-4)
             (close? (host (probability/gaussian-log-pdf
                            x (np/array 0.5) (np/array 2)))
                     (host (probability/exponential-family-log-density
                            (:log-h gauss) ((:sufficient gauss) x)
                            (:eta gauss) (:log-partition gauss))) 1e-4))))))

(defn log-partition-table-check []
  (jax/scoped
    (fn []
      (and (close? (js/Math.log (+ (js/Math.exp 1) (js/Math.exp 2) (js/Math.exp 3)))
                   (host (probability/categorical-log-partition (np/array [1 2 3])))
                   1e-4)
           (close? (- (js/Math.log 2))
                   (host (probability/exponential-log-partition (np/array -2))) 1e-5)
           (close? (js/Math.log 4)
                   (host (probability/laplace-log-partition (np/array -0.5))) 1e-5)
           (close? 0.9 (host (probability/uniform-mle (np/array [0.1 0.2 0.9]))) 1e-6)
           (close? 0.8 (host (probability/uniform-moment-estimate
                              (np/array [0.1 0.2 0.9]))) 1e-6)))))

(defn max-entropy-die-check []
  (let [tilt (probability/max-entropy-tilt [1 2 3 4 5 6] 4.5)
        q [0 0 0.25 0.25 0.25 0.25]
        gap (probability/entropy-deficit q (:probs tilt))]
    (and (close? 0.371 (:eta tilt) 2e-3)
         (close? 0.347 (nth (:probs tilt) 5) 1e-3)
         (close? 1.614 (:entropy tilt) 2e-3)
         (close? (:entropy-q gap) (- (:entropy-p gap) (:kl gap)) 1e-6))))

(defn log-partition-moments-check []
  (jax/scoped
    (fn []
      (let [bern (host (probability/log-partition-moments
                        nn/softplus (np/array (js/Math.log 2.25))))
            pois (host (probability/log-partition-moments
                        np/exp (np/array (js/Math.log 4))))]
        (and (close? (/ 9 13) (:mean bern) 1e-4)
             (close? (/ 36 169) (:variance bern) 1e-4)
             (close? 4 (:mean pois) 1e-3)
             (close? 4 (:variance pois) 1e-3))))))

(defn moment-matching-mle-check []
  (jax/scoped
    (fn []
      (let [eta (np/array (js/Math.log 2.25))
            nll (fn [e heads] (host (probability/exponential-family-nll
                                     nn/softplus (np/array e) 13 heads)))]
        (and (close? (- (* 13 (js/Math.log 3.25)) (* 9 (js/Math.log 2.25)))
                     (nll (js/Math.log 2.25) 9) 1e-3)
             (close? (/ 36 13)
                     (host (probability/exponential-family-curvature
                            nn/softplus eta 13)) 1e-3)
             (close? 0.0875 (nll 5 13) 1e-3))))))

(defn glm-gradient-check []
  (jax/scoped
    (fn []
      (let [x (np/array [1 2])
            w (np/array [0.3 -0.1])
            nll (fn [v] (np/subtract
                          (nn/softplus (np/sum (np/multiply v x)))
                          (np/sum (np/multiply v x))))
            logit (np/expand-dims (np/sum (np/multiply w x)) 0)
            mu (probability/glm-mean :logistic logit)
            ours (probability/glm-gradient x mu (np/array [1]))
            poisson (probability/glm-gradient
                      (np/array [1]) (np/array [3]) (np/array [5]))]
        (and (close-all? (host ((jax/grad nll) w)) (host ours) 1e-5)
             (close-all? [[-2]] (host poisson) 1e-5)
             (close-all? [0.5 0.5] (host (probability/glm-mean
                                          :softmax (np/array [1 1]))) 1e-5)
             (close-all? [(js/Math.exp 1)] (host (probability/glm-mean
                                                  :poisson (np/array [1]))) 1e-4))))))

(defn gumbel-max-check []
  (jax/scoped
    (fn []
      (let [logits (np/array [0 1 2])
            u (random/uniform (random/key 0) [20000 3])
            choice (probability/gumbel-max-choice
                     logits (probability/gumbel-noise u))
            freq (mapv #(host (np/mean (np/astype (np/equal choice %) :float32)))
                       [0 1 2])]
        (and (close-all? (host (nn/softmax logits)) freq 0.02)
             (close-all? [0.2 0.8]
                         (host (probability/temperature-softmax
                                (np/array [0 (* 2 (js/Math.log 4))]) 2)) 1e-5))))))

;; D2L 24.5 Statistics
(defn estimator-check []
  (jax/scoped
    (fn []
      (let [x (np/array [1 2 3 4])
            mse (probability/shrunk-mean-mse 1 4 30 1)
            c (probability/optimal-shrinkage 1 4 30)]
        (and (close? 1.25 (host (probability/sample-variance x 0)) 1e-5)
             (close? (/ 5 3) (host (probability/sample-variance x 1)) 1e-5)
             (close? 0.5333 mse 1e-3)
             (close? 0.652 c 1e-3)
             (close? 0.348 (probability/shrunk-mean-mse 1 4 30 c) 1e-3)
             (close? 0.5333 (probability/chebyshev-consistency-bound 16 30 1) 1e-3))))))

(defn monte-carlo-integral-check []
  (jax/scoped
    (fn []
      (let [u (random/uniform (random/key 1) [100000])
            r (host (probability/monte-carlo-integral
                     #(np/exp (np/negative (np/square %))) u))]
        (and (close? 0.746824 (:estimate r) 5e-3)
             (< (:standard-error r) 1e-3))))))

(defn permutation-test-check []
  (jax/scoped
    (fn []
      (let [values (np/array [1 2 3 10 11 12])
            labels (np/array [0 0 0 1 1 1])
            perms (ints [[3 4 5 0 1 2] [0 3 2 1 4 5] [1 0 2 3 5 4] [0 3 4 1 2 5]])
            observed (host (probability/group-gap values labels))
            gaps (probability/permutation-gaps values labels perms)]
        (and (close? 9 observed 1e-5)
             (close-all? [-9 (/ 11 3) 9 (- (/ 5 3))] (host gaps) 1e-4)
             (close? 0.6 (host (probability/permutation-p-value observed gaps)) 1e-6))))))

(defn z-test-check []
  (jax/scoped
    (fn []
      (let [t (probability/z-test 0.2 1 100)]
        (and (close? 2 (host (:statistic t)) 1e-5)
             (close? 0.0455 (host (:p-value t)) 1e-3)
             (close? 0.00316 (probability/two-sample-standard-error 0.01 20) 1e-5)
             (close? 0.516 (host (probability/z-test-power 0.2 100 1.96)) 2e-3)
             (close? 0.72 (host (probability/two-sample-power 0.8 20 1.96)) 1e-2)
             (close? 0.24 (host (probability/two-sample-power 0.8 5 1.96)) 1e-2)
             (close? 7.85 (probability/required-sample-size 1.96 0.8416 1) 1e-2)
             (close? 24.5 (probability/two-group-sample-size 1.96 0.8416 0.8) 0.1))))))

(defn paired-comparison-check []
  (jax/scoped
    (fn []
      (let [diffs (np/array [1 1 1 1])
            signs (np/array [[1 1 1 1] [1 -1 1 1] [-1 -1 -1 -1] [1 -1 -1 1]])]
        (and (close? 0.6 (host (probability/sign-flip-p-value diffs signs)) 1e-6)
             (close? 0.0064 (probability/paired-standard-error 25 16 1000) 1e-4)
             (close? 0.21 (probability/mcnemar-exact-p 16 25) 0.02))))))

(defn multiple-testing-check []
  (and (close? 0.6415 (probability/family-wise-error 0.05 20) 1e-3)
       (close? 0.0025 (probability/bonferroni-level 0.05 20) 1e-9)
       (close? 0.0488 (probability/family-wise-error 0.0025 20) 1e-3)))

(defn wald-and-delta-check []
  (jax/scoped
    (fn []
      (let [a (probability/wald-interval 912 1000 1.96)
            b (probability/wald-interval 9 13 1.96)
            logit (fn [p] (np/log (np/divide p (np/subtract 1 p))))
            samples (random/normal (random/key 2) [20000 5])]
        (and (close? 0.894 (:lower a) 1e-3)
             (close? 0.930 (:upper a) 1e-3)
             (close? 0.441 (:lower b) 1e-3)
             (close? 0.943 (:upper b) 1e-3)
             (close? 0.1056 (host (probability/delta-method-standard-error
                                   logit (np/array 0.9) 0.0095)) 1e-3)
             (close? 0.878 (host (probability/interval-coverage samples 0 1.96))
                     0.015))))))

(defn bootstrap-check []
  (jax/scoped
    (fn []
      (let [samples (np/concatenate [(np/ones [912]) (np/zeros [88])])
            indices (random/call "randint" (random/key 3)
                                 {:minval 0 :maxval 1000 :shape [2000 1000]})
            reps (probability/bootstrap-means samples indices)
            ci (probability/percentile-interval
                 (np/array (vec (range 1 101))) 0.025 0.975)]
        (and (close? 0.0090 (host (probability/bootstrap-standard-error reps)) 8e-4)
             (close? 3 (:lower ci) 1e-6)
             (close? 97 (:upper ci) 1e-6))))))

;; D2L 24.10 Uniform Convergence and Generalization
(defn finite-class-bounds-check []
  (and (close? 0.1358 (probability/uniform-convergence-radius 1 100 0.05) 1e-3)
       (close? 0.2302 (probability/uniform-convergence-radius 1000 100 0.05) 1e-3)
       (close? 0.0136 (probability/uniform-convergence-radius 1 10000 0.05) 1e-4)
       (close? 0.0238 (probability/uniform-convergence-radius 2000 10000 0.05) 5e-4)
       (close? 1 (probability/chebyshev-union-radius 2000 10000 0.05) 1e-9)
       (close? 100 (probability/required-samples 1000 0.2302 0.05) 0.5)
       (close? 0.75 (host (probability/best-coin-frequency
                           (np/array [[1 0 1 1] [0 0 1 0] [1 1 1 0]]))) 1e-6)))

(defn rademacher-check []
  (jax/scoped
    (fn []
      (let [two (np/array [[1 1] [-1 -1]])
            four (np/array [[1 1 1 1] [-1 -1 -1 -1]])
            r2 (probability/rademacher-complexity two (np/array (sign-rows 2)))
            r4 (probability/rademacher-complexity four (np/array (sign-rows 4)))]
        (and (close? 0.5 (host r2) 1e-5)
             (close? 0.375 (host r4) 1e-5)
             (close? 0.5887 (probability/massart-bound 2 4) 1e-3)
             (< (host r4) (probability/massart-bound 2 4)))))))

(defn uniform-convergence-bound-check []
  (and (close? 0.3224 (probability/uniform-convergence-bound 0.1 0.05 100 0.05) 1e-3)
       (close? 0.6074 (probability/empirical-uniform-convergence-bound
                        0.1 0.05 100 0.05) 1e-3)))

(defn margin-bound-check []
  (jax/scoped
    (fn []
      (let [identity-x (np/array [[1 0 0 0] [0 1 0 0] [0 0 1 0] [0 0 0 1]])
            estimate (probability/linear-rademacher-estimate
                       identity-x 2 (np/array (sign-rows 4)))]
        (and (close? 0.6 (probability/linear-rademacher-bound 2 3 100) 1e-9)
             (close-all? [1 0.5 0] (host (probability/ramp-loss
                                          (np/array [-0.5 0.5 2]) 1)) 1e-6)
             (close? 0.0949 (probability/margin-bound 0 1 5 0.5 50000 0.05) 5e-4)
             (close? (/ 0.05 12) (probability/radius-confidence 0.05 3) 1e-9)
             (close? 1 (host estimate) 1e-5))))))

;; D2L 24.11.3 Naive Bayes: Templates and Checks
(def ^:private pixels [[1 0 1] [1 1 0] [0 0 1] [0 0 0]])

(defn bernoulli-templates-check []
  (jax/scoped
    (fn []
      (let [model (probability/fit-bernoulli-nb-classes
                    (np/array pixels) (ints [0 0 1 1]) 2)]
        (and (close-all? [[0.75 0.5 0.5] [0.25 0.25 0.5]] (host (:theta model)) 1e-5)
             (close-all? [0.5 0.5] (host (:priors model)) 1e-5)
             (close-all? [0 2] (host (probability/never-inked-counts model)) 1e-6)
             (close-all? [0 1 0 1] (host (probability/binarize
                                          (np/array [0 0.3 0 255]))) 1e-6))))))

(defn template-statistics-check []
  (jax/scoped
    (fn []
      (let [x (np/array pixels)
            drawn (probability/sample-from-templates
                    (np/array [0.75 0.5 0.5])
                    (np/array [[0.1 0.6 0.4] [0.8 0.2 0.9]]))]
        (and (close-all? [[1 0 1] [0 1 0]] (host drawn) 1e-6)
             (close-all? [2] (host (probability/row-switches
                                    (np/array [[1 0 1 1 1 1]]) 2 3)) 1e-6)
             (close-all? [0.125 0.25]
                         (let [g (host (probability/pair-independence x 0 1))]
                           [(:product g) (:joint g)]) 1e-6))))))

(defn nb-scores-check []
  (jax/scoped
    (fn []
      (let [scores (np/array [[-200 -300] [-50 -60]])]
        (and (close? 0.5 (host (probability/underflow-fraction scores -149)) 1e-6)
             (close? 0 (host (probability/underflow-fraction scores -1022)) 1e-6)
             (close? (/ -200 (js/Math.log 10))
                     (nth (first (host (probability/scores-to-log10 scores))) 0) 1e-3)
             (close? (/ 2 3) (host (probability/classification-accuracy
                                    (np/array [[2 1] [0 3] [5 1]]) (ints [0 1 1])))
                     1e-5))))))

;; D2L 24.11.4 Naive Bayes: Evaluation
(defn accuracy-interval-check []
  (jax/scoped
    (fn []
      (let [correct (np/concatenate [(np/ones [706]) (np/zeros [294])])
            indices (random/call "randint" (random/key 4)
                                 {:minval 0 :maxval 1000 :shape [2000 1000]})
            ci (probability/bootstrap-accuracy-interval correct indices)]
        (and (close? 0.004555 (probability/accuracy-standard-error 0.706 10000) 1e-5)
             (< (:lower ci) 0.706 (:upper ci))
             (close? 0.056 (- (:upper ci) (:lower ci)) 0.012))))))

(defn confusion-check []
  (jax/scoped
    (fn []
      (let [conf (probability/confusion-matrix
                   (ints [0 1 1 2 2 2]) (ints [0 1 2 2 1 1]) 3)]
        (and (close-all? [[1 0 0] [0 1 1] [0 2 1]] (host conf) 1e-6)
             (close-all? [1 (/ 1 3) 0.5]
                         (host (probability/per-class-accuracy conf)) 1e-5)
             (= {:predicted 2 :actual 1 :count 2}
                (probability/largest-confusion conf)))))))

(defn softmax-step-check []
  (jax/scoped
    (fn []
      (let [w (probability/softmax-regression-step
                (np/zeros [2 2]) (np/array [[1 0]]) (ints [0]) 1)]
        (and (close-all? [[0.5 0] [-0.5 0]] (host w) 1e-5)
             (close-all? [2 3] (host (probability/weight-difference
                                      (np/array [[1 2] [3 5] [0 1]]) 1 0)) 1e-6))))))

(defn marginalized-score-check []
  (jax/scoped
    (fn []
      (let [model (probability/fit-bernoulli-nb-classes
                    (np/array pixels) (ints [0 0 1 1]) 2)
            s (host (probability/marginalized-log-score
                     model (np/array [1 0 1]) (np/array [1 0 1])))
            l js/Math.log]
        (close-all? [(+ (l 0.5) (l 0.75) (l 0.5))
                     (+ (l 0.5) (l 0.25) (l 0.5))] s 1e-4)))))

(defn calibration-check []
  (jax/scoped
    (fn []
      (let [conf (np/array [0.6 0.8 0.95 0.99])
            ok (np/array [1 0 1 1])
            r (probability/expected-calibration-error conf ok [0 0.9 1])]
        (and (close? 0.115 (:ece r) 1e-5)
             (= [2 2] (mapv :count (:bins r)))
             (close? 0.5 (:achieved (first (:bins r))) 1e-6)
             (close-all? [0.5 0.5] (host (probability/nb-posterior
                                          (np/array [3 3]))) 1e-6))))))

(defn duplicated-evidence-check []
  (let [p (fn [prior k] (probability/duplicated-evidence-posterior prior 4 k))]
    (and (close-all? [0.8 0.941 0.985 0.996 0.999] (mapv #(p 1 %) [1 2 3 4 5]) 1e-3)
         (< (p 0.2 1) 0.5)
         (> (p 0.2 2) 0.5))))


;; D2L 24.4.4 Gumbel noise, Boltzmann, and conjugate priors
(defn choice-probability-check []
  (jax/scoped
    (fn []
      (let [z [2 1 0.1 -1]]
        (and (close? 0.7311 (host (probability/logistic-choice-probability 2 1)) 1e-3)
             (close? 0.7602 (host (probability/probit-choice-probability 2 1 1)) 1e-3)
             (close? (js/Math.log (reduce + (map js/Math.exp z)))
                     (host (probability/gumbel-max-location (np/array z))) 1e-4))))))

(defn boltzmann-check []
  (jax/scoped
    (fn []
      (let [z (np/array [2 1 0.1 -1])
            avg #(host (probability/average-logit z %))]
        (and (close-all? [0.638 0.235 0.095 0.032]
                         (host (probability/boltzmann-distribution (np/negative z) 1))
                         2e-3)
             (close? 1.49 (avg 1) 5e-3)
             (close? 0.525 (avg 1e4) 5e-3)
             (close? 2 (avg 0.01) 1e-3)
             (< (avg 5) (avg 2) (avg 1) (avg 0.5)))))))

(defn softmax-gradient-check []
  (jax/scoped
    (fn []
      (let [z (np/array [2 1 0.1 -1])
            y (np/array [0 1 0 0])
            nll (fn [l] (np/subtract (nn/logsumexp l) (np/sum (np/multiply y l))))]
        (close-all? (host ((jax/grad nll) z))
                    (host (probability/softmax-nll-gradient z y)) 1e-5)))))

(defn beta-posterior-check []
  (let [post (probability/beta-posterior 1 1 9 13)
        sd #(js/Math.sqrt (probability/beta-variance %1 %2))]
    (and (= [10 5] [(:alpha post) (:beta post)])
         (close? (/ 2 3) (probability/beta-mean 10 5) 1e-9)
         (close? (/ 9 13) (probability/beta-mode 10 5) 1e-9)
         (close? 0.118 (sd 10 5) 1e-3)
         (close? 0.689 (probability/beta-mean 91 41) 1e-3)
         (close? 0.040 (sd 91 41) 1e-3))))

(defn grid-posterior-check []
  (jax/scoped
    (fn []
      (let [flat-prior #(np/zeros-like %)
            logit-prior (fn [theta]
                          (let [eta (np/log (np/divide theta (np/subtract 1 theta)))]
                            (np/subtract (np/multiply -0.5 (np/square eta))
                                         (np/log (np/multiply theta (np/subtract 1 theta))))))
            a (probability/grid-posterior-summary flat-prior 9 13 20000)
            b (probability/grid-posterior-summary logit-prior 9 13 20000)]
        (and (close-all? [0.667 0.118 0.692] [(:mean a) (:sd a) (:mode a)] 3e-3)
             (close-all? [0.644 0.111 0.665] [(:mean b) (:sd b) (:mode b)] 3e-3))))))

(defn conjugate-update-check []
  (let [flips (concat (repeat 9 1) (repeat 4 0))
        update (probability/conjugate-update 1 2 flips)
        gamma (probability/gamma-poisson-posterior 1 1 [3 2 4])]
    (and (= [10 15] [(:nu update) (:kappa update)])
         (= [10 4] [(:shape gamma) (:rate gamma)])
         (= [4 1 2] (probability/dirichlet-posterior [1 1 1] [3 0 1]))
         (close-all? [(/ 4 7) (/ 1 7) (/ 2 7)]
                     (probability/dirichlet-mean [4 1 2]) 1e-9))))

;; D2L 24.5.2.7 Multiple testing
(defn benjamini-hochberg-check []
  (let [first-run (probability/benjamini-hochberg
                    [0.001 0.008 0.039 0.041 0.042 0.06 0.074 0.205 0.212 0.216] 0.05)
        second-run (probability/benjamini-hochberg [0.03 0.02 0.5 0.004 0.021] 0.05)]
    (and (= [0 1] (:rejected first-run))
         (= [3 1 4 0] (:rejected second-run)))))

;; D2L 24.5.4 Bootstrap: medians and failures
(defn median-bootstrap-check []
  (jax/scoped
    (fn []
      (let [medians #(host (probability/bootstrap-medians (np/array [10 20 30 40 50]) (ints %)))
            u (random/uniform (random/key 5) [200] {:minval 1e-6 :maxval 1})
            sample (np/negative (np/log u))
            indices (random/call "randint" (random/key 6)
                                 {:minval 0 :maxval 200 :shape [2000 200]})
            se (host (probability/bootstrap-standard-error
                       (probability/bootstrap-medians sample indices)))]
        (and (close-all? [25 35] (medians [[0 1 2 3] [4 4 0 1]]) 1e-5)
             (close-all? [30 50] (medians [[0 1 2 3 4] [4 4 4 0 1]]) 1e-5)
             (close? 0.0707 (probability/median-standard-error 0.5 200) 1e-4)
             (< 0.04 se 0.11))))))

(defn bootstrap-failure-check []
  (jax/scoped
    (fn []
      (let [values (np/array [[1 1] [3 3] [5 5]])
            means (host (probability/cluster-bootstrap-means
                          values (ints [[0 0 0] [2 2 1]])))]
        (and (close? 0.75 (probability/max-bootstrap-tie-probability 2) 1e-9)
             (close? 0.632 (probability/max-bootstrap-tie-probability 1000) 1e-3)
             (close? 1.703 (probability/clustered-variance-inflation 20 0.1) 1e-3)
             (close-all? [1 (/ 13 3)] means 1e-5))))))

;; D2L 24.10.2.4 and 24.10.3 Interpolation and double descent
(defn min-norm-interpolant-check []
  (jax/scoped
    (fn []
      (let [wide (np/array [[1 0 1] [0 1 1]])
            tall (np/array [[1 0] [0 1] [1 1]])
            w (probability/svd-interpolant wide (np/array [1 2]))]
        (and (close-all? [0 1 1] (host w) 1e-4)
             (close-all? [(/ 4 3) (/ 7 3)]
                         (host (probability/svd-interpolant tall (np/array [1 2 4]))) 1e-4)
             (close? (js/Math.sqrt 2) (host (probability/capacity-product w wide)) 1e-4)
             (close? 1.0102 (probability/interpolation-weight-norm 50 100) 1e-3)
             (close? 0.00625 (probability/ols-expected-error 0.01 15 40) 1e-6)
             (close-all? [1 0 0]
                         (host (probability/relu-features
                                 (np/array [[1 -1]]) (np/array [[1 0] [0 1] [1 1]])))
                         1e-6))))))

(defn benign-overfitting-check []
  (jax/scoped
    (fn []
      (let [phi (np/array [[1 0 1] [0 1 1]])
            phi-test (np/array [[1 1 0] [0 1 2]])
            parts (probability/test-error-parts
                    phi phi-test (np/array [1 2]) (np/array [1 2]) 0.25)]
        (and (close? 0.5 (:clean parts) 1e-4)
             (close? (/ (* 0.25 19) 18) (:noise parts) 1e-4)
             (close? (:noise parts)
                     (host (probability/noise-part-by-direction phi phi-test 0.25)) 1e-4))))))

(defn double-descent-check []
  (jax/scoped
    (fn []
      (let [n 20
            beta (np/divide (np/array [1 -1 0.5 2 -0.5]) (js/Math.sqrt 6.5))
            x (random/normal (random/key 7) [n 5])
            x-test (random/normal (random/key 8) [300 5])
            v (np/divide (random/normal (random/key 9) [200 5]) (js/Math.sqrt 5))
            y-clean (np/matmul x beta)
            y (np/add y-clean (np/multiply 0.1 (random/normal (random/key 10) [n])))
            phi (probability/relu-features x v)
            phi-test (probability/relu-features x-test v)
            row #(probability/double-descent-row
                   phi phi-test y (np/matmul x-test beta) %)
            under (row 10) edge (row n) over (row 200)]
        (and (> (:test edge) (:test under))
             (> (:test edge) (:test over))
             (> (:norm edge) (:norm over))
             (< (:s-min edge) (:s-min over))
             (< (:train edge) 1e-3)
             (< (:train over) 1e-3)
             (> (:train under) 1e-3))))))

;; D2L 24 checks migrated from the former JS-asserted probability.test.js
(defn sample-moments-check []
  (jax/scoped
    (fn []
      (let [moments (probability/sample-moments (np/array [1 2 3 4]))]
        (and (close-to? 2.5 (host (:mean moments)) 6)
             (close-to? 1.25 (host (:variance moments)) 6))))))

(defn gaussian-mle-check []
  (jax/scoped
    (fn []
      (let [mle (probability/gaussian-mle (np/array [1 2 3 4]))]
        (and (close-to? 2.5 (host (:mean mle)) 6)
             (close-to? 1.25 (host (:variance mle)) 6))))))

(defn likelihood-fisher-concentration-check []
  (jax/scoped
    (fn []
      (let [samples (np/array [1 2 3 4])
            likelihood (probability/gaussian-log-likelihood samples 2.5 1.25)
            fisher (probability/bernoulli-fisher-information 0.5 100)
            se (probability/standard-error samples)
            bound (probability/hoeffding-tail-bound 100 0.1 0 1)]
        (and (js/Number.isFinite (host likelihood))
             (close-to? 400 (host fisher) 6)
             (close-to? (/ (js/Math.sqrt (/ 5 3)) 2) (host se) 5)
             (close-to? (* 2 (js/Math.exp -2)) (host bound) 5))))))

(defn toy-elbo-naive-bayes-check []
  (jax/scoped
    (fn []
      (let [elbo (probability/toy-elbo 2 3 0.5)
            train-x (np/array [[0 0] [0.1 -0.1] [3 3] [2.9 3.1]])
            train-y (np/array [0 0 1 1])
            query (np/array [[0.05 0] [3.05 3]])
            prediction (probability/gaussian-naive-bayes train-x train-y query)]
        (and (<= (host elbo) 0.01)
             (= "[0 1]" (pr-str (host prediction))))))))

(defn named-densities-em-check []
  (jax/scoped
    (fn []
      (let [log-pdf (probability/gaussian-log-pdf (np/array 0) 0 1)
            log-pmf (probability/bernoulli-log-pmf (np/array 1) 0.7)
            interval (probability/confidence-interval (np/array [1 2 3 4]) 1.96)
            em (probability/mixture-em-step
                 (np/array [0 0.2 9.8 10]) (np/array [0 10]) (np/array [0.5 0.5]) 1)
            means (host (:means em))]
        (and (close-to? (* -0.5 (js/Math.log (* 2 js/Math.PI))) (host log-pdf) 5)
             (close-to? (js/Math.log 0.7) (host log-pmf) 5)
             (< (host (:lower interval)) 2.5)
             (close-to? 0.1 (nth means 0) 1)
             (close-to? 9.9 (nth means 1) 1))))))

(defn beta-bernoulli-posterior-check []
  (jax/scoped
    (fn []
      (close-to? (/ 10 15) (host (probability/bernoulli-posterior-mean 1 1 9 13)) 6))))

(defn metropolis-step-check []
  (and (= 0.5 (probability/metropolis-normal-step 0 0.5 0.5))
       (= 0 (probability/metropolis-normal-step 0 5 0.99))))

(defn bernoulli-nb-counting-check []
  (jax/scoped
    (fn []
      (let [x (np/array [[1 0] [1 0] [1 0] [0 0] [1 0]
                         [0 1] [0 1] [0 1] [0 1] [0 0]])
            y (np/array [1 1 1 1 0 0 0 0 0 0])
            smoothed (probability/fit-bernoulli-nb x y 1)
            unsmoothed (probability/fit-bernoulli-nb x y 0)
            query (np/array [[1 1] [1 0]])
            smoothed-theta (host (:theta smoothed))
            unsmoothed-theta (host (:theta unsmoothed))
            scores (probability/bernoulli-nb-log-scores smoothed query)
            affine (probability/bernoulli-nb-weights smoothed)]
        (and (close-to? (/ 4 6) (nth (nth smoothed-theta 1) 0) 6)
             (close-to? (/ 1 6) (nth (nth smoothed-theta 1) 1) 6)
             (close-to? 0 (nth (nth unsmoothed-theta 1) 1) 6)
             (js/Number.isFinite (nth (nth (host scores) 0) 0))
             (some? (:weights affine)))))))

;; Every D2L Chapter 24 check, ordered by section number.
(def cases
  [
   ["24.1.1.1 bins to density" bins-to-density-check]
   ["24.2 dart marginal and conditional densities" dart-densities-check]
   ["24.2.1.3 conditional expectation and total variance" total-variance-check]
   ["24.2.2 covariance and correlation" discrete-covariance-check]
   ["24.2.2.3 covariance matrix" covariance-matrix-check]
   ["24.2.3.1 change of variables" change-of-variables-check]
   ["24.2.3.2 Jacobian log-density" jacobian-log-density-check]
   ["24.4.1 exponential-family forms" exponential-form-check]
   ["24.4.1 log-partition table and non-members" log-partition-table-check]
   ["24.4.2 maximum-entropy loaded die" max-entropy-die-check]
   ["24.4.3.1 moment property" log-partition-moments-check]
   ["24.4.3.2 MLE as moment matching" moment-matching-mle-check]
   ["24.4.3.3 prediction minus observation" glm-gradient-check]
   ["24.4.4 Gumbel-max and temperature" gumbel-max-check]
   ["24.4.4.1 logistic, probit, Gumbel shift" choice-probability-check]
   ["24.4.4.2 Boltzmann average logit" boltzmann-check]
   ["24.4.4.3 softmax gradient" softmax-gradient-check]
   ["24.4.5.1 Beta posterior" beta-posterior-check]
   ["24.4.5.1 grid posterior and prior reparametrization" grid-posterior-check]
   ["24.4.5.2 conjugate updates" conjugate-update-check]
   ["24.5.1 estimators" estimator-check]
   ["24.5.1 computes sample mean and variance" sample-moments-check]
   ["24.5.1.7 Monte Carlo integration" monte-carlo-integral-check]
   ["24.5.2.2 permutation test" permutation-test-check]
   ["24.5.2 z-test, power, sample size" z-test-check]
   ["24.5.2.6 paired comparisons" paired-comparison-check]

   ["24.5.2.7 multiple testing" multiple-testing-check]
   ["24.5.2.7 Benjamini-Hochberg" benjamini-hochberg-check]
   ["24.5.3 Wald, delta method, coverage" wald-and-delta-check]
   ["24.5.4 bootstrap" bootstrap-check]
   ["24.5.4.2 median bootstrap" median-bootstrap-check]
   ["24.5.4.3 bootstrap failures" bootstrap-failure-check]
   ["24.6.1 computes Gaussian maximum-likelihood parameters" gaussian-mle-check]
   ["24.6.2 connects likelihood, Fisher information, uncertainty, and concentration" likelihood-fisher-concentration-check]
   ["24.7 computes a toy ELBO and Gaussian Naive Bayes decision" toy-elbo-naive-bayes-check]
   ["24.7.2 covers named densities, confidence intervals, and EM updates" named-densities-em-check]
   ["24.8 updates a beta prior for Bernoulli observations" beta-bernoulli-posterior-check]
   ["24.8.2 performs a deterministic Metropolis-Hastings kernel step" metropolis-step-check]
   ["24.10.1 finite-class bounds" finite-class-bounds-check]
   ["24.10.2.1 Rademacher complexity" rademacher-check]
   ["24.10.2.2 uniform convergence bound" uniform-convergence-bound-check]
   ["24.10.2.3 margin bound" margin-bound-check]
   ["24.10.2.4 minimum-norm interpolant" min-norm-interpolant-check]
   ["24.10.3.2 double descent sweep" double-descent-check]
   ["24.10.3.3 benign overfitting decomposition" benign-overfitting-check]
   ["24.11.2 implements Bernoulli Naive Bayes counting and log scores" bernoulli-nb-counting-check]
   ["24.11.3 Bernoulli templates" bernoulli-templates-check]
   ["24.11.3 template statistics" template-statistics-check]
   ["24.11.3.4 scores and underflow" nb-scores-check]
   ["24.11.4.1 accuracy error bars" accuracy-interval-check]
   ["24.11.4.2 confusions" confusion-check]
   ["24.11.4.2 softmax regression step" softmax-step-check]
   ["24.11.4.2 missing-pixel marginalization" marginalized-score-check]
   ["24.11.4.3 calibration" calibration-check]
   ["24.11.4.3 duplicated evidence" duplicated-evidence-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
