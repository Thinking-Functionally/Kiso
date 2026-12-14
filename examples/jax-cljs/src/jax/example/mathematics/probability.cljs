(ns jax.example.mathematics.probability
  "Runnable examples following D2L Chapter 24, Probability and Statistics.

  The examples connect empirical moments, Gaussian maximum likelihood, and a
  conjugate Beta-Bernoulli Bayesian update. These are the foundational objects
  behind sample uncertainty and the prediction-minus-observation gradients of
  exponential-family models."
  (:require [jax.core :as jax]
            [jax.lax :as lax]
            [jax.nn :as nn]
            [jax.numpy :as np]
            [jax.numpy.linalg :as linalg]))

(defn- arr [x]
  (if (number? x) (np/array x) x))

(defn- dim [x axis]
  (nth (jax/shape x) axis))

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

;; D2L 24.2.1.1 Joint and Marginal Densities
(defn dart-marginal-density
  "D2L 24.2.1.1: marginal of the uniform unit-disk density 1/pi, (2/pi)sqrt(1-x^2)."
  [x]
  (jax/scoped
    #(np/multiply (/ 2 js/Math.PI) (np/sqrt (np/subtract 1 (np/square x))))))

;; D2L 24.2.1.2 Conditional Densities
(defn dart-conditional-density
  "D2L 24.2.1.2: p(x|y)=p(x,y)/p(y) for the unit disk, 1/(2 sqrt(1-y^2))."
  [y]
  (jax/scoped
    #(np/divide 1 (np/multiply 2 (np/sqrt (np/subtract 1 (np/square y)))))))

;; D2L 24.2.1.3 Conditional Expectation
(defn total-variance
  "D2L 24.2.1.3: law of total variance for a discrete mixture.

  Mixture weights, component means, and component variances give the overall
  mean, E[Var(X|Z)] (:within), Var(E[X|Z]) (:between), and their sum."
  [weights means variances]
  (jax/scoped
    (fn []
      (let [mean (np/sum (np/multiply weights means))
            within (np/sum (np/multiply weights variances))
            between (np/sum (np/multiply weights (np/square (np/subtract means mean))))]
        {:mean mean :within within :between between
         :total (np/add within between)}))))

;; D2L 24.2.2.1 Covariance and 24.2.2.2 Correlation
(defn discrete-covariance
  "D2L 24.2.2: covariance and correlation of a finite joint distribution.

  xs, ys, and probs list the support points and their joint probabilities."
  [xs ys probs]
  (jax/scoped
    (fn []
      (let [dx (np/subtract xs (np/sum (np/multiply probs xs)))
            dy (np/subtract ys (np/sum (np/multiply probs ys)))
            covariance (np/sum (np/multiply probs (np/multiply dx dy)))
            sx (np/sqrt (np/sum (np/multiply probs (np/square dx))))
            sy (np/sqrt (np/sum (np/multiply probs (np/square dy))))]
        {:covariance covariance
         :correlation (np/divide covariance (np/multiply sx sy))}))))

(defn variance-of-sum
  "D2L 24.2.2.1: Var(X+Y)=Var(X)+Var(Y)+2Cov(X,Y)."
  [variance-x variance-y covariance]
  (+ variance-x variance-y (* 2 covariance)))

;; D2L 24.2.2.3 Covariance Matrix
(defn covariance-matrix
  "D2L 24.2.2.3: E[(X-mu)(X-mu)^T] over the rows of x."
  [x]
  (jax/scoped
    (fn []
      (let [centered (np/subtract x (np/mean x 0))]
        (np/divide (np/matmul (np/transpose centered) centered)
                   (dim x 0))))))

(defn projection-variance
  "D2L 24.2.2.3: variance a^T Sigma a of the projection a^T X."
  [sigma a]
  (jax/scoped #(np/dot a (np/matmul sigma a))))

;; D2L 24.2.3.1 Change of Variables in One Dimension
(defn change-of-variables-density
  "D2L 24.2.3.1: p_Y(y)=sum over preimages x of p_X(x)/|g'(x)|.

  density and derivative are functions of an array of preimages of y."
  [density derivative preimages]
  (jax/scoped
    #(np/sum (np/divide (density preimages) (np/abs (derivative preimages))))))

(defn lognormal-density
  "D2L 24.2.3.1: density of Y=exp(X) for standard normal X."
  [y]
  (jax/scoped
    #(np/divide
       (np/exp (np/multiply -0.5 (np/square (np/log y))))
       (np/multiply y (js/Math.sqrt (* 2 js/Math.PI))))))

;; D2L 24.2.3.2 Multivariate Change of Variables
(defn log-abs-det-jacobian
  "D2L 24.2.3.2: log|det J_g(x)| from forward-mode autodiff."
  [g x]
  (jax/scoped
    #(np/log (np/abs (linalg/det ((jax/jacfwd g) x))))))

(defn jacobian-log-density
  "D2L 24.2.3.2: log p_Y(g(x)) = log p_X(x) - log|det J_g(x)|."
  [log-px g x]
  (jax/scoped
    #(np/subtract (log-px x) (log-abs-det-jacobian g x))))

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

;; D2L 24.4.1.1 Bernoulli in Exponential Form
(defn bernoulli-natural-parameter
  "D2L 24.4.1.1: natural parameter eta=log(p/(1-p))."
  [p]
  (jax/scoped #(np/log (np/divide p (np/subtract 1 p)))))

(defn bernoulli-log-partition
  "D2L 24.4.1.1: A(eta)=log(1+exp(eta)); its derivative is sigmoid(eta)."
  [eta]
  (nn/softplus eta))

;; D2L 24.4.1.2 Definition and Members
(defn exponential-family-log-density
  "D2L 24.4.1.2: log p(x|eta)=log h(x)+eta.T(x)-A(eta)."
  [log-h sufficient eta log-partition]
  (jax/scoped
    #(np/subtract
       (np/add log-h (np/sum (np/multiply sufficient eta)))
       log-partition)))

(defn poisson-natural-form
  "D2L 24.4.1.2: Poisson with eta=log(lambda), A=exp(eta), h=1/k!, T=k."
  [lambda k]
  {:eta (np/array (js/Math.log lambda))
   :log-partition (np/array lambda)
   :log-h (- (reduce + (map #(js/Math.log %) (range 1 (inc k)))))})

(defn gaussian-natural-form
  "D2L 24.4.1.2: Gaussian with T=(x,x^2), eta=(mu/s2,-1/(2 s2)) and
  A=-eta1^2/(4 eta2)-log(-2 eta2)/2. :sufficient maps x to T(x)."
  [mu variance]
  (let [eta1 (/ mu variance)
        eta2 (/ -1 (* 2 variance))]
    {:eta (np/array [eta1 eta2])
     :log-partition (np/array (- (/ (* eta1 eta1) (* -4 eta2))
                                 (* 0.5 (js/Math.log (* -2 eta2)))))
     :log-h (* -0.5 (js/Math.log (* 2 js/Math.PI)))
     :sufficient (fn [x] (np/stack [x (np/square x)] 0))}))

(defn categorical-log-partition
  "D2L 24.4.1.2: A(eta)=logsumexp(eta) for the categorical distribution."
  [eta]
  (nn/logsumexp eta))

(defn exponential-log-partition
  "D2L 24.4.1.2: exponential distribution, eta=-lambda, A=-log(-eta)."
  [eta]
  (jax/scoped #(np/negative (np/log (np/negative eta)))))

(defn laplace-log-partition
  "D2L 24.4.1.2: Laplace with fixed location, eta=-1/b, A=log(-2/eta)."
  [eta]
  (jax/scoped #(np/log (np/divide -2 eta))))

;; D2L 24.4.1.3 Distributions Outside the Family
(defn uniform-mle
  "D2L 24.4.1.3: the maximum-likelihood bound of U(0,theta) is max(x)."
  [samples]
  (np/max samples))

(defn uniform-moment-estimate
  "D2L 24.4.1.3: moment matching 2*mean(x), which can fall below max(x)."
  [samples]
  (jax/scoped #(np/multiply 2 (np/mean samples))))

;; D2L 24.4.2.1 Entropy and the Loaded Die
(defn- tilted-probabilities [values eta]
  (let [weights (mapv #(js/Math.exp (* eta %)) values)
        total (reduce + weights)]
    (mapv #(/ % total) weights)))

(defn- distribution-mean [values probs]
  (reduce + (map * values probs)))

(defn- entropy-of [probs]
  (- (reduce + (map #(if (pos? %) (* % (js/Math.log %)) 0) probs))))

(defn max-entropy-tilt
  "D2L 24.4.2.1: maximum-entropy p_k proportional to exp(eta v_k) whose mean
  is target-mean, with eta found by bisection."
  [values target-mean]
  (loop [lo -10.0 hi 10.0 i 0]
    (let [eta (/ (+ lo hi) 2)
          probs (tilted-probabilities values eta)]
      (if (= i 100)
        {:eta eta :probs probs :entropy (entropy-of probs)}
        (if (< (distribution-mean values probs) target-mean)
          (recur eta hi (inc i))
          (recur lo eta (inc i)))))))

;; D2L 24.4.2.2 The Maximum-Entropy Property
(defn entropy-deficit
  "D2L 24.4.2.2: H(q), H(p), and KL(q||p). When q and p share the moments
  of an exponential-family p with h=1, H(q)=H(p)-KL(q||p)."
  [q p]
  {:entropy-q (entropy-of q)
   :entropy-p (entropy-of p)
   :kl (reduce + (map #(if (pos? %1) (* %1 (js/Math.log (/ %1 %2))) 0) q p))})

;; D2L 24.4.3.1 The Moment Property
(defn log-partition-moments
  "D2L 24.4.3.1: A'(eta)=E[T] and A''(eta)=Var(T) via nested autodiff."
  [log-partition eta]
  (jax/scoped
    (fn []
      {:mean ((jax/grad log-partition) eta)
       :variance ((jax/grad (jax/grad log-partition)) eta)})))

;; D2L 24.4.3.2 Maximum Likelihood as Moment Matching
(defn exponential-family-nll
  "D2L 24.4.3.2: n A(eta) - eta*sum(T), the NLL up to the log h terms."
  [log-partition eta n sum-t]
  (jax/scoped
    #(np/subtract (np/multiply n (log-partition eta)) (np/multiply eta sum-t))))

(defn exponential-family-curvature
  "D2L 24.4.3.2: NLL curvature n A''(eta)."
  [log-partition eta n]
  (jax/scoped
    #(np/multiply n ((jax/grad (jax/grad log-partition)) eta))))

;; D2L 24.4.3.3 Generalized Linear Models
(defn glm-mean
  "D2L 24.4.3.3: mean response mu(eta) for a canonical link.

  :linear, :logistic, :softmax, or :poisson."
  [link eta]
  (case link
    :linear (jax/scoped #(np/add eta 0))
    :logistic (nn/sigmoid eta)
    :softmax (nn/softmax eta)
    :poisson (np/exp eta)))

(defn glm-gradient
  "D2L 24.4.3.3: NLL gradient x (mu(x)-T(y))^T, prediction minus observation."
  [x mu observed]
  (jax/scoped #(np/outer x (np/subtract mu observed))))

;; D2L 24.4.4.1 Gumbel Noise and the Softmax
(defn gumbel-noise
  "D2L 24.4.4.1: Gumbel noise -log(-log(u)) from uniform samples."
  [uniforms]
  (jax/scoped #(np/negative (np/log (np/negative (np/log uniforms))))))

(defn gumbel-max-choice
  "D2L 24.4.4.1: argmax(z+noise) over the last axis, distributed as softmax(z)."
  [logits noise]
  (jax/scoped #(np/call "argmax" (np/add logits noise) -1)))

(defn temperature-softmax
  "D2L 24.4.4.1: softmax(z/T)."
  [logits temperature]
  (jax/scoped #(nn/softmax (np/divide logits temperature))))

(defn logistic-choice-probability
  "D2L 24.4.4.1: with logistic noise, P(option 1 wins)=sigmoid(z1-z2)."
  [z1 z2]
  (jax/scoped #(nn/sigmoid (np/subtract (arr z1) (arr z2)))))

(defn probit-choice-probability
  "D2L 24.4.4.1: with N(0,s^2) noise, P(option 1 wins)=Phi((z1-z2)/(sqrt(2) s))."
  [z1 z2 s]
  (jax/scoped
    #(np/multiply
       0.5
       (np/add 1 (lax/call "erf" (np/divide (np/subtract (arr z1) (arr z2))
                                            (* 2 s)))))))

(defn gumbel-max-location
  "D2L 24.4.4.1: max_j(z_j+noise_j) is Gumbel shifted by logsumexp(z)."
  [logits]
  (jax/scoped #(nn/logsumexp logits)))

;; D2L 24.4.4.2 Boltzmann Distribution
(defn boltzmann-distribution
  "D2L 24.4.4.2: p_k proportional to exp(-E_k/T)."
  [energies temperature]
  (jax/scoped #(nn/softmax (np/divide (np/negative energies) temperature))))

(defn average-logit
  "D2L 24.4.4.2: sum_k p_k z_k under softmax(z/T); it rises from the plain mean
  (T large) to the maximum (T near zero)."
  [logits temperature]
  (jax/scoped
    #(np/sum (np/multiply (nn/softmax (np/divide logits temperature)) logits))))

;; D2L 24.4.4.3 The Categorical Distribution as an Exponential Family
(defn softmax-nll-gradient
  "D2L 24.4.4.3: gradient softmax(z)-y of the categorical NLL in the logits."
  [logits observed]
  (jax/scoped #(np/subtract (nn/softmax logits) observed)))

;; D2L 24.4.5.1 The Beta Prior
(defn beta-posterior
  "D2L 24.4.5.1: Beta(a,b) after `successes` of `trials` is Beta(a+x,b+n-x)."
  [a b successes trials]
  {:alpha (+ a successes) :beta (+ b (- trials successes))})

(defn beta-mean
  "D2L 24.4.5.1: a/(a+b)."
  [a b]
  (/ a (+ a b)))

(defn beta-variance
  "D2L 24.4.5.1: ab/((a+b)^2 (a+b+1))."
  [a b]
  (/ (* a b) (* (+ a b) (+ a b) (+ a b 1))))

(defn beta-mode
  "D2L 24.4.5.1: (a-1)/(a+b-2) for a, b > 1."
  [a b]
  (/ (dec a) (- (+ a b) 2)))

(defn grid-posterior-summary
  "D2L 24.4.5.1: posterior mean, standard deviation and mode of a Bernoulli
  rate on a grid of interior points, from any log prior density over theta."
  [log-prior successes trials points]
  (jax/scoped
    (fn []
      (let [theta (np/astype (np/divide (np/arange 1 (inc points)) (inc points))
                             :float32)
            log-post (np/add (log-prior theta)
                             (np/add (np/multiply successes (np/log theta))
                                     (np/multiply (- trials successes)
                                                  (np/log (np/subtract 1 theta)))))
            weights (np/exp (np/subtract log-post (np/max log-post)))
            weights (np/divide weights (np/sum weights))
            mean (np/sum (np/multiply weights theta))
            spread (np/sum (np/multiply weights (np/square (np/subtract theta mean))))]
        {:mean (jax/to-clj mean)
         :sd (js/Math.sqrt (jax/to-clj spread))
         :mode (jax/to-clj (np/call "take" theta (np/call "argmax" log-post)))}))))

;; D2L 24.4.5.2 Conjugate Updates
(defn conjugate-update
  "D2L 24.4.5.2: exponential-family conjugate prior update nu+sum T(x_i),
  kappa+n. For Bernoulli data, Beta(a,b) has nu=a and kappa=a+b."
  [nu kappa statistics]
  {:nu (+ nu (reduce + statistics)) :kappa (+ kappa (count statistics))})

;; D2L 24.4.5.3 Gamma-Poisson and Dirichlet-Categorical
(defn gamma-poisson-posterior
  "D2L 24.4.5.3: Gamma(shape,rate) prior and Poisson counts give
  Gamma(shape+sum x, rate+n)."
  [shape rate counts]
  {:shape (+ shape (reduce + counts)) :rate (+ rate (count counts))})

(defn dirichlet-posterior
  "D2L 24.4.5.3: Dir(alpha) prior and category counts give Dir(alpha+counts)."
  [alpha counts]
  (mapv + alpha counts))

(defn dirichlet-mean
  "D2L 24.4.5.3: alpha_k/sum(alpha), the add-one smoothed estimate for ones."
  [alpha]
  (let [total (reduce + alpha)]
    (mapv #(/ % total) alpha)))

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

;; D2L 24.5.1.3 Sample Variance
(defn sample-variance
  "D2L 24.5.1.3: sum of squared deviations divided by n-ddof.

  ddof=1 is the unbiased estimator; ddof=0 is the plug-in estimator."
  [samples ddof]
  (jax/scoped
    #(np/divide (np/sum (np/square (np/subtract samples (np/mean samples))))
                (- (np/call "size" samples) ddof))))

;; D2L 24.5.1.4 Bias-Variance Decomposition and 24.5.1.5 Shrinkage
(defn shrunk-mean-mse
  "D2L 24.5.1.5: MSE of c*sample-mean, (1-c)^2 theta^2 + c^2 sigma^2/n."
  [theta sigma n c]
  (+ (* (- 1 c) (- 1 c) theta theta)
     (/ (* c c sigma sigma) n)))

(defn optimal-shrinkage
  "D2L 24.5.1.5: MSE-minimizing factor theta^2/(theta^2+sigma^2/n)."
  [theta sigma n]
  (/ (* theta theta) (+ (* theta theta) (/ (* sigma sigma) n))))

;; D2L 24.5.1.6 Consistency
(defn chebyshev-consistency-bound
  "D2L 24.5.1.6: P(|mean-theta|>=eps) <= sigma^2/(n eps^2)."
  [variance n epsilon]
  (/ variance (* n epsilon epsilon)))

;; D2L 24.5.1.7 Monte Carlo Estimation
(defn monte-carlo-integral
  "D2L 24.5.1.7: mean of f over uniform(0,1) draws and its standard error."
  [f uniforms]
  (jax/scoped
    (fn []
      (let [values (f uniforms)
            n (np/call "size" values)]
        {:estimate (np/mean values)
         :standard-error (np/divide (np/sqrt (sample-variance values 1))
                                    (js/Math.sqrt n))}))))

;; D2L 24.5.2.2 Permutation Test
(defn group-gap
  "D2L 24.5.2.2: mean(values | label 1) - mean(values | label 0).

  labels may be a vector or a matrix of rows of labels."
  [values labels]
  (jax/scoped
    (fn []
      (let [other (np/subtract 1 labels)]
        (np/subtract
          (np/divide (np/sum (np/multiply labels values) -1) (np/sum labels -1))
          (np/divide (np/sum (np/multiply other values) -1) (np/sum other -1)))))))

(defn permutation-gaps
  "D2L 24.5.2.2: group gaps after relabelling by each row of perms."
  [values labels perms]
  (jax/scoped #(group-gap values (np/call "take" labels perms))))

(defn permutation-p-value
  "D2L 24.5.2.2: (1+#{|gap_r|>=|observed|})/(R+1)."
  [observed gaps]
  (jax/scoped
    (fn []
      (let [extreme (np/greater-equal (np/abs gaps) (- (abs observed) 1e-5))]
        (np/divide (np/add 1 (np/sum (np/astype extreme :float32)))
                   (+ 1 (np/call "size" gaps)))))))

;; D2L 24.5.2.3 The z-Test
(defn normal-cdf
  "Standard normal CDF through the error function."
  [x]
  (jax/scoped
    #(np/multiply 0.5
       (np/add 1 (lax/call "erf" (np/divide (arr x) (js/Math.sqrt 2)))))))

(defn z-test
  "D2L 24.5.2.3: T=sqrt(n) mean/sigma and two-sided p=2(1-Phi(|T|))."
  [sample-mean sigma n]
  (jax/scoped
    (fn []
      (let [t (np/array (/ (* (js/Math.sqrt n) sample-mean) sigma))]
        {:statistic t
         :p-value (np/multiply 2 (np/subtract 1 (normal-cdf (np/abs t))))}))))

(defn two-sample-standard-error
  "D2L 24.5.2.3: standard error sigma sqrt(2/k) of a gap between two groups."
  [sigma k]
  (* sigma (js/Math.sqrt (/ 2 k))))

;; D2L 24.5.2.4 Errors and Power
(defn z-test-power
  "D2L 24.5.2.4: power Phi(delta sqrt(n) - z) of the one-sample z-test."
  [delta n critical-z]
  (normal-cdf (- (* delta (js/Math.sqrt n)) critical-z)))

(defn two-sample-power
  "D2L 24.5.2.4: power Phi(delta sqrt(k/2) - z) with k samples per group."
  [delta k critical-z]
  (normal-cdf (- (* delta (js/Math.sqrt (/ k 2))) critical-z)))

;; D2L 24.5.2.5 Choosing the Sample Size
(defn required-sample-size
  "D2L 24.5.2.5: n=(z_{1-alpha/2}+z_{1-beta})^2/delta^2."
  [z-alpha z-beta delta]
  (/ (* (+ z-alpha z-beta) (+ z-alpha z-beta)) (* delta delta)))

(defn two-group-sample-size
  "D2L 24.5.2.5: per-group size 2 (z_alpha+z_beta)^2/delta^2."
  [z-alpha z-beta delta]
  (* 2 (required-sample-size z-alpha z-beta delta)))

;; D2L 24.5.2.6 Paired Comparisons
(defn sign-flip-p-value
  "D2L 24.5.2.6: sign-flip permutation p-value of the paired differences.

  signs holds one row of +/-1 flips per resample."
  [diffs signs]
  (jax/scoped
    (fn []
      (let [observed (np/abs (np/sum diffs))
            flipped (np/abs (np/sum (np/multiply signs diffs) -1))
            extreme (np/greater-equal flipped (np/subtract observed 1e-5))]
        (np/divide (np/add 1 (np/sum (np/astype extreme :float32)))
                   (+ 1 (dim signs 0)))))))

(defn paired-standard-error
  "D2L 24.5.2.6: sqrt(only-a+only-b)/n for the paired accuracy gap."
  [only-a only-b n]
  (/ (js/Math.sqrt (+ only-a only-b)) n))

(defn mcnemar-exact-p
  "D2L 24.5.2.6: exact two-sided binomial p-value for the disagreements."
  [only-a only-b]
  (let [n (+ only-a only-b)
        k (min only-a only-b)
        tail (loop [i 0 pmf (js/Math.pow 0.5 n) total 0]
               (if (> i k)
                 total
                 (recur (inc i) (/ (* pmf (- n i)) (inc i)) (+ total pmf))))]
    (min 1 (* 2 tail))))

;; D2L 24.5.2.7 Multiple Testing
(defn family-wise-error
  "D2L 24.5.2.7: chance 1-(1-alpha)^m of at least one false positive."
  [alpha m]
  (- 1 (js/Math.pow (- 1 alpha) m)))

(defn bonferroni-level
  "D2L 24.5.2.7: Bonferroni per-test level alpha/m."
  [alpha m]
  (/ alpha m))

(defn benjamini-hochberg
  "D2L 24.5.2.7 (exercise): reject the k smallest p-values for the largest k
  with p_(k) <= k alpha/m. Returns the rejected indices, smallest p first."
  [p-values alpha]
  (let [m (count p-values)
        order (vec (sort-by #(nth p-values %) (range m)))
        passing (filter #(<= (nth p-values (nth order (dec %))) (/ (* % alpha) m))
                        (range 1 (inc m)))
        k (if (seq passing) (apply max passing) 0)]
    {:count k :rejected (subvec order 0 k)}))

;; D2L 24.5.3.2 Wald Interval for a Proportion
(defn wald-interval
  "D2L 24.5.3.2: p +/- z sqrt(p(1-p)/n)."
  [successes n z]
  (let [p (/ successes n)
        radius (* z (js/Math.sqrt (/ (* p (- 1 p)) n)))]
    {:lower (- p radius) :upper (+ p radius)}))

(defn interval-coverage
  "D2L 24.5.3.2: fraction of rows whose mean +/- z s/sqrt(n) contains the
  true mean. Rows of samples are independent trials."
  [samples true-mean z]
  (jax/scoped
    (fn []
      (let [n (dim samples 1)
            mean (np/mean samples 1)
            deviations (np/subtract samples (np/expand-dims mean 1))
            variance (np/divide (np/sum (np/square deviations) 1) (dec n))
            radius (np/multiply z (np/divide (np/sqrt variance) (js/Math.sqrt n)))
            covered (np/less-equal (np/abs (np/subtract mean true-mean)) radius)]
        (np/mean (np/astype covered :float32))))))

;; D2L 24.5.3.4 The Delta Method
(defn delta-method-standard-error
  "D2L 24.5.3.4: se(g(theta-hat)) is |g'(theta-hat)| se(theta-hat)."
  [g theta se]
  (jax/scoped #(np/multiply (np/abs ((jax/grad g) theta)) se)))

;; D2L 24.5.4.1 The Plug-in Principle
(defn bootstrap-means
  "D2L 24.5.4.1: sample means of resamples; each row of indices is a draw
  with replacement."
  [samples indices]
  (jax/scoped #(np/mean (np/call "take" samples indices) 1)))

(defn bootstrap-standard-error
  "D2L 24.5.4.1: standard deviation of the bootstrap replicates."
  [replicates]
  (jax/scoped #(np/std replicates)))

(defn percentile-interval
  "D2L 24.5.4.1: percentile bootstrap interval from sorted replicates."
  [replicates lower-quantile upper-quantile]
  (let [sorted (jax/scoped #(jax/to-clj (np/sort replicates)))
        at (fn [q] (nth sorted (js/Math.floor (* q (dec (count sorted))))))]
    {:lower (at lower-quantile) :upper (at upper-quantile)}))

;; D2L 24.5.4.2 Bootstrapping a Median
(defn bootstrap-medians
  "D2L 24.5.4.2: median of each resample; each row of indices is a draw with
  replacement."
  [samples indices]
  (jax/scoped
    (fn []
      (let [sorted (np/sort (np/call "take" samples indices) 1)
            n (dim sorted 1)
            middle (np/astype (np/array [(quot (dec n) 2) (quot n 2)]) :int32)]
        (np/mean (np/call "take" sorted middle 1) 1)))))

(defn median-standard-error
  "D2L 24.5.4.2: asymptotic se 1/(2 f(m) sqrt(n)) for density f at the median."
  [density-at-median n]
  (/ 1 (* 2 density-at-median (js/Math.sqrt n))))

;; D2L 24.5.4.3 When the Bootstrap Fails
(defn max-bootstrap-tie-probability
  "D2L 24.5.4.3: chance 1-(1-1/n)^n that a resample contains the sample
  maximum, so the bootstrap maximum equals it (tends to 1-1/e)."
  [n]
  (- 1 (js/Math.pow (- 1 (/ 1 n)) n)))

(defn clustered-variance-inflation
  "D2L 24.5.4.3: standard-error factor sqrt(1+(m-1)rho) for clusters of size m
  with intra-cluster correlation rho."
  [m rho]
  (js/Math.sqrt (+ 1 (* (dec m) rho))))

(defn cluster-bootstrap-means
  "D2L 24.5.4.3: resample whole clusters. Rows of values are clusters; each row
  of indices lists the clusters drawn."
  [values indices]
  (jax/scoped #(bootstrap-means (np/mean values 1) indices)))

;; D2L 24.6.1 Maximum Likelihood Gaussian parameters
(def gaussian-mle
  "Alias for the Gaussian MLE: sample mean and n-divided variance."
  sample-moments)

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

;; D2L 24.8 Bayesian Computation: Beta-Bernoulli posterior mean
(defn bernoulli-posterior-mean
  "Beta(alpha,beta) posterior mean after successes/total Bernoulli trials."
  [alpha beta successes trials]
  (np/divide (np/add alpha successes)
             (np/add (np/add alpha beta) trials)))

;; D2L 24.8.2 Markov Chain Monte Carlo / Metropolis-Hastings
(defn metropolis-normal-step
  "One symmetric-proposal Metropolis step targeting N(0,1).

  accept-uniform is supplied explicitly to make the kernel deterministic in
  tests. Production callers can draw it from a uniform random sampler."
  [current proposal accept-uniform]
  (let [log-ratio (* -0.5 (- (* proposal proposal) (* current current)))
        acceptance (min 1.0 (js/Math.exp log-ratio))]
    (if (< accept-uniform acceptance) proposal current)))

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

;; D2L 24.10.1.1 Best of Many Coins
(defn best-coin-frequency
  "D2L 24.10.1.1: largest empirical head frequency among coins (rows)."
  [flips]
  (jax/scoped #(np/max (np/mean flips 1))))

;; D2L 24.10.1.2 Finite Classes and the Union Bound
(defn uniform-convergence-radius
  "D2L 24.10.1.2: sqrt(log(2|F|/delta)/(2n)); |F|=1 is Hoeffding's radius."
  [class-size n delta]
  (js/Math.sqrt (/ (js/Math.log (/ (* 2 class-size) delta)) (* 2 n))))

(defn chebyshev-union-radius
  "D2L 24.10.1.2: the weaker Chebyshev-plus-union radius sqrt(|F|/(4 n delta))."
  [class-size n delta]
  (js/Math.sqrt (/ class-size (* 4 n delta))))

(defn required-samples
  "D2L 24.10.1.2: n=(log(2/delta)+log|F|)/(2 t^2) for deviation t."
  [class-size t delta]
  (/ (+ (js/Math.log (/ 2 delta)) (js/Math.log class-size)) (* 2 t t)))

;; D2L 24.10.2.1 Correlation with Random Signs
(defn rademacher-complexity
  "D2L 24.10.2.1: empirical Rademacher complexity.

  values has one row of outputs per function and one column per sample; signs
  has one +/-1 vector per row. Returns the sign-averaged maximum correlation."
  [values signs]
  (jax/scoped
    (fn []
      (let [n (dim values 1)
            correlations (np/divide (np/matmul signs (np/transpose values)) n)]
        (np/mean (np/max correlations 1))))))

(defn massart-bound
  "D2L 24.10.2.1: Rademacher complexity of |F| functions is at most
  sqrt(2 log|F| / n) for outputs in [-1,1]."
  [class-size n]
  (js/Math.sqrt (/ (* 2 (js/Math.log class-size)) n)))

;; D2L 24.10.2.2 The Uniform Convergence Theorem
(defn uniform-convergence-bound
  "D2L 24.10.2.2: R <= R-hat + 2 complexity + sqrt(log(1/delta)/(2n))."
  [empirical-risk complexity n delta]
  (+ empirical-risk (* 2 complexity)
     (js/Math.sqrt (/ (js/Math.log (/ 1 delta)) (* 2 n)))))

(defn empirical-uniform-convergence-bound
  "D2L 24.10.2.2: the same bound with the empirical complexity, whose
  confidence term becomes 3 sqrt(log(2/delta)/(2n))."
  [empirical-risk empirical-complexity n delta]
  (+ empirical-risk (* 2 empirical-complexity)
     (* 3 (js/Math.sqrt (/ (js/Math.log (/ 2 delta)) (* 2 n))))))

;; D2L 24.10.2.3 Linear Classes and Margins
(defn linear-rademacher-bound
  "D2L 24.10.2.3: complexity of ||w||<=B on ||x||<=r is at most B r/sqrt(n)."
  [b r n]
  (/ (* b r) (js/Math.sqrt n)))

(defn ramp-loss
  "D2L 24.10.2.3: phi_gamma(u)=min(1,max(0,1-u/gamma)) at margins u."
  [margins gamma]
  (jax/scoped
    #(np/minimum 1 (np/maximum 0 (np/subtract 1 (np/divide margins gamma))))))

(defn margin-bound
  "D2L 24.10.2.3: ramp-risk + 2 B r/(gamma sqrt(n)) + sqrt(log(1/delta)/(2n))
  bounds the probability of a non-positive margin."
  [ramp-risk b r gamma n delta]
  (uniform-convergence-bound
    ramp-risk (/ (linear-rademacher-bound b r n) gamma) n delta))

(defn radius-confidence
  "D2L 24.10.2.3: delta_j=delta/(j(j+1)) for the radius ladder B_j=2^j."
  [delta j]
  (/ delta (* j (inc j))))

;; D2L 24.10.2.4 Rademacher Complexity in Numbers
(defn linear-rademacher-estimate
  "D2L 24.10.2.4: sign-averaged B ||sum_i eps_i x_i|| / n for a linear class.

  x holds one sample per row; signs holds one +/-1 vector of length n per row."
  [x b signs]
  (jax/scoped
    (fn []
      (let [sums (np/matmul signs x)
            norms (np/sqrt (np/sum (np/square sums) 1))]
        (np/divide (np/multiply b (np/mean norms)) (dim x 0))))))

(defn interpolation-weight-norm
  "D2L 24.10.2.4: typical norm sqrt(n/(p-n-1)) of the minimum-norm fit of a
  random sign vector with p>n+1 standard Gaussian features."
  [n p]
  (js/Math.sqrt (/ n (- p n 1))))

;; D2L 24.10.3.1 The Minimum-Norm Interpolant
(defn pseudoinverse
  "D2L 24.10.3.1: sum_i v_i u_i^T / sigma_i for a full-rank matrix."
  [phi]
  (jax/scoped
    (fn []
      (let [[u s vt] (linalg/svd phi)]
        (np/matmul (np/transpose vt)
                   (np/multiply (np/expand-dims (np/divide 1 s) 1)
                                (np/transpose u)))))))

(defn svd-interpolant
  "D2L 24.10.3.1: w = sum_i <u_i,y>/sigma_i v_i; least squares for p<n and the
  minimum-norm interpolant for p>n."
  [phi y]
  (jax/scoped #(np/matmul (pseudoinverse phi) y)))

(defn capacity-product
  "D2L 24.10.3.1: ||w|| max_i ||phi(x_i)|| / sqrt(n), a diagnostic B r/sqrt(n)."
  [w phi]
  (jax/scoped
    #(np/divide (np/multiply (linalg/norm w)
                             (np/max (np/sqrt (np/sum (np/square phi) 1))))
                (js/Math.sqrt (dim phi 0)))))

(defn relu-features
  "D2L 24.10.3.2: random-features map ReLU(x V^T) with frozen V."
  [x v]
  (jax/scoped #(nn/relu (np/matmul x (np/transpose v)))))

(defn ols-expected-error
  "D2L 24.10.3.2: expected test error noise-variance d/(n-d-1) of least
  squares on d raw inputs."
  [noise-variance d n]
  (/ (* noise-variance d) (- n d 1)))

;; D2L 24.10.3.2 A Double-Descent Sweep
(defn double-descent-row
  "D2L 24.10.3.2: statistics of the fit on the first p nested features: test
  and train MSE, ||w||, smallest singular value, and capacity product."
  [phi-all phi-test-all labels test-labels p]
  (jax/scoped
    (fn []
      (let [prefix (np/astype (np/arange p) :int32)
            phi (np/call "take" phi-all prefix 1)
            phi-test (np/call "take" phi-test-all prefix 1)
            w (svd-interpolant phi labels)
            mse (fn [features target]
                  (jax/to-clj (np/mean (np/square (np/subtract (np/matmul features w)
                                                               target)))))]
        {:test (mse phi-test test-labels)
         :train (mse phi labels)
         :norm (jax/to-clj (linalg/norm w))
         :s-min (jax/to-clj (np/min (linalg/svdvals phi)))
         :capacity (jax/to-clj (capacity-product w phi))}))))

;; D2L 24.10.3.3 Benign Overfitting
(defn test-error-parts
  "D2L 24.10.3.3: expected test MSE splits into the clean part, the error of
  fitting noise-free labels, and the noise part sigma^2 ||Phi_te Phi^+||_F^2/n_te."
  [phi phi-test clean-labels test-labels noise-variance]
  (jax/scoped
    (fn []
      (let [pinv (pseudoinverse phi)
            residual (np/subtract (np/matmul phi-test (np/matmul pinv clean-labels))
                                  test-labels)
            gain (np/matmul phi-test pinv)]
        {:clean (jax/to-clj (np/mean (np/square residual)))
         :noise (jax/to-clj (np/multiply noise-variance
                                         (np/divide (np/sum (np/square gain))
                                                    (dim phi-test 0))))}))))

(defn test-train-energy-ratios
  "D2L 24.10.3.3: along each right singular direction v_i, mean-square test
  feature energy over mean-square training feature energy."
  [phi phi-test]
  (jax/scoped
    (fn []
      (let [[_ s vt] (linalg/svd phi)
            test-energy (np/divide (np/sum (np/square (np/matmul phi-test
                                                                  (np/transpose vt)))
                                           0)
                                   (dim phi-test 0))]
        (np/divide test-energy (np/divide (np/square s) (dim phi 0)))))))

(defn noise-part-by-direction
  "D2L 24.10.3.3: for p>=n the noise part equals the noise variance times the
  average test/train energy ratio."
  [phi phi-test noise-variance]
  (jax/scoped
    #(np/multiply noise-variance (np/mean (test-train-energy-ratios phi phi-test)))))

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

;; D2L 24.11.3.1 Binary Pixels
(defn binarize
  "D2L 24.11.3.1: x=(pixel>0) as 0/1 floats."
  [pixels]
  (jax/scoped #(np/astype (np/greater pixels 0) :float32)))

;; D2L 24.11.3.2 Templates and Samples
(defn fit-bernoulli-nb-classes
  "D2L 24.11.3.2: count-based Bernoulli Naive Bayes for any number of classes.

  theta_yi=(n_yi+1)/(n_y+2) with a Laplace pseudo-count; y holds int labels.
  :counts is the per-class feature count table n_yi."
  [x y classes]
  (jax/scoped
    (fn []
      (let [onehot (np/astype (nn/one-hot y classes) :float32)
            class-counts (np/sum onehot 0)
            counts (np/matmul (np/transpose onehot) x)]
        {:counts counts
         :priors (np/divide class-counts (dim x 0))
         :theta (np/divide (np/add counts 1)
                           (np/expand-dims (np/add class-counts 2) 1))}))))

(defn never-inked-counts
  "D2L 24.11.3.2: per-class number of features never active in training."
  [model]
  (jax/scoped
    #(np/sum (np/astype (np/equal (:counts model) 0) :float32) 1)))

(defn sample-from-templates
  "D2L 24.11.3.2: images drawn from per-feature probabilities theta, given
  uniform noise of the same shape."
  [theta uniforms]
  (jax/scoped #(np/astype (np/less uniforms theta) :float32)))

(defn row-switches
  "D2L 24.11.3.2: per-image count of 0/1 switches along pixel rows.

  images holds flattened height*width rows."
  [images height width]
  (jax/scoped
    (fn []
      (let [grid (np/reshape images [(dim images 0) height width])
            changes (np/abs (np/call "diff" grid 1 2))]
        (np/sum (np/sum changes 2) 1)))))

;; D2L 24.11.3.3 Checking the Independence Assumption
(defn pair-independence
  "D2L 24.11.3.3: P(i)P(j) versus the joint P(i,j) for two binary features."
  [x i j]
  (jax/scoped
    (fn []
      (let [d (dim x 1)
            column (fn [k] (np/matmul x (np/array (assoc (vec (repeat d 0)) k 1))))
            xi (column i)
            xj (column j)]
        {:product (np/multiply (np/mean xi) (np/mean xj))
         :joint (np/mean (np/multiply xi xj))}))))

;; D2L 24.11.3.4 Test Accuracy and Underflow
(defn scores-to-log10
  "D2L 24.11.3.4: natural-log numerators expressed as base-10 exponents."
  [scores]
  (jax/scoped #(np/divide scores (js/Math.log 10))))

(defn underflow-fraction
  "D2L 24.11.3.4: fraction of rows whose best score is below 2^min-exponent
  (-149 for float32 subnormals, -1022 for float64 normals)."
  [scores min-exponent]
  (jax/scoped
    #(np/mean
       (np/astype
         (np/less (np/max scores 1) (* min-exponent (js/Math.log 2)))
         :float32))))

(defn classification-accuracy
  "D2L 24.11.3.4: fraction of rows whose highest score matches the label."
  [scores labels]
  (jax/scoped
    #(np/mean
       (np/astype
         (np/equal (np/astype (np/call "argmax" scores 1) :int32) labels)
         :float32))))

;; D2L 24.11.4.1 Error Bars
(defn accuracy-standard-error
  "D2L 24.11.4.1: sqrt(p(1-p)/n) for a measured accuracy p."
  [accuracy n]
  (js/Math.sqrt (/ (* accuracy (- 1 accuracy)) n)))

(defn bootstrap-accuracy-interval
  "D2L 24.11.4.1: 2.5/97.5 percentile interval of resampled 0/1 correctness."
  [correct indices]
  (jax/scoped
    #(percentile-interval (bootstrap-means correct indices) 0.025 0.975)))

;; D2L 24.11.4.2 Confusions and Weights
(defn confusion-matrix
  "D2L 24.11.4.2: counts indexed [predicted, true]."
  [predicted truth classes]
  (jax/scoped
    (fn []
      (let [encode #(np/astype (nn/one-hot % classes) :float32)]
        (np/matmul (np/transpose (encode predicted)) (encode truth))))))

(defn per-class-accuracy
  "D2L 24.11.4.2: diagonal over column sums of a confusion matrix."
  [confusion]
  (jax/scoped #(np/divide (np/diag confusion) (np/sum confusion 0))))

(defn largest-confusion
  "D2L 24.11.4.2: the most frequent off-diagonal (predicted, actual) pair."
  [confusion]
  (jax/scoped
    (fn []
      (let [k (dim confusion 0)
            off (np/multiply confusion (np/subtract 1 (np/eye k)))
            flat (jax/to-clj (np/call "argmax" (np/reshape off [(* k k)])))]
        {:predicted (js/Math.floor (/ flat k))
         :actual (mod flat k)
         :count (jax/to-clj (np/max off))}))))

(defn softmax-regression-step
  "D2L 24.11.4.2: one SGD step W -= lr G^T X / b with G=softmax(XW^T)-onehot."
  [w x labels learning-rate]
  (jax/scoped
    (fn []
      (let [onehot (np/astype (nn/one-hot labels (dim w 0)) :float32)
            g (np/subtract (nn/softmax (np/matmul x (np/transpose w))) onehot)
            gradient (np/divide (np/matmul (np/transpose g) x) (dim x 0))]
        (np/subtract w (np/multiply learning-rate gradient))))))

(defn weight-difference
  "D2L 24.11.4.2: w_i - w_j, the weight image separating two classes."
  [w i j]
  (jax/scoped
    (fn []
      (let [select (mapv #(cond (= % i) 1 (= % j) -1 :else 0)
                         (range (dim w 0)))]
        (np/matmul (np/array select) w)))))

(defn marginalized-log-score
  "D2L 24.11.4.2: class scores that ignore features where mask is 0.

  Conditional independence makes marginalizing a missing feature equal to
  dropping its factor."
  [model x mask]
  (jax/scoped
    (fn []
      (let [theta (:theta model)
            terms (np/add (np/multiply x (np/log theta))
                          (np/multiply (np/subtract 1 x)
                                       (np/log (np/subtract 1 theta))))]
        (np/add (np/log (:priors model))
                (np/sum (np/multiply mask terms) 1))))))

;; D2L 24.11.4.3 Calibration
(defn nb-posterior
  "D2L 24.11.4.3: posterior as a stable softmax of the class scores."
  [scores]
  (jax/scoped #(nn/softmax scores)))

(defn- calibration-bin [confidence correct lo hi]
  (let [members (filter #(and (< lo (first %)) (<= (first %) hi))
                        (map vector confidence correct))
        n (count members)
        average (fn [f] (/ (reduce + (map f members)) n))]
    (when (pos? n)
      {:count n
       :claimed (average first)
       :achieved (average second)})))

(defn expected-calibration-error
  "D2L 24.11.4.3: sum over bins (lo,hi] of (n_b/n)|achieved-claimed|.

  confidence holds the top posterior per example and correct holds 0/1."
  [confidence correct edges]
  (let [c (jax/to-clj confidence)
        ok (jax/to-clj correct)
        bins (keep (fn [[lo hi]] (calibration-bin c ok lo hi))
                   (map vector edges (rest edges)))]
    {:bins (vec bins)
     :ece (reduce +
            (map #(* (/ (:count %) (count c))
                     (abs (- (:achieved %) (:claimed %))))
                 bins))}))

(defn duplicated-evidence-posterior
  "D2L 24.11.4.3: posterior probability when k copies of a feature with
  likelihood ratio r multiply the prior odds, odds = prior-odds r^k."
  [prior-odds ratio k]
  (let [odds (* prior-odds (js/Math.pow ratio k))]
    (/ odds (+ 1 odds))))
