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

;; D2L 25.4.1.2 Mean Features and Kernels
(defn linear-kernel
  "Kernel k(a,b)=a*b for the feature map phi(x)=x; broadcasts over arrays."
  [a b]
  (np/multiply a b))

(defn quadratic-kernel
  "Kernel k(a,b)=a*b+a^2*b^2 for the feature map phi(x)=(x,x^2)."
  [a b]
  (np/add (np/multiply a b)
          (np/multiply (np/square a) (np/square b))))

(defn rbf-kernel
  "Returns the RBF kernel k(a,b)=exp(-(a-b)^2/(2 ell^2)) for length scale ell."
  [length-scale]
  (fn [a b]
    (jax/scoped
      #(np/exp (np/divide (np/negative (np/square (np/subtract a b)))
                          (* 2 length-scale length-scale))))))

(defn mmd2-gaussian-rbf
  "Closed-form RBF MMD^2 between N(mu-p, sigma-p^2) and N(mu-q, sigma-q^2).

  Uses E exp(-Z^2/(2 l^2)) = (1+s^2/l^2)^(-1/2) exp(-m^2/(2(l^2+s^2))) for
  Z~N(m,s^2) on x-x', y-y', and x-y. Returns a JS number."
  [mu-p sigma-p mu-q sigma-q length-scale]
  (let [l2 (* length-scale length-scale)
        term (fn [mean variance]
               (* (js/Math.pow (+ 1 (/ variance l2)) -0.5)
                  (js/Math.exp (/ (- (* mean mean)) (* 2 (+ l2 variance))))))
        vp (* sigma-p sigma-p)
        vq (* sigma-q sigma-q)]
    (- (+ (term 0 (* 2 vp)) (term 0 (* 2 vq)))
       (* 2 (term (- mu-p mu-q) (+ vp vq))))))

;; D2L 25.4.1.3 Estimation from Samples
(defn mmd2-unbiased
  "Unbiased MMD^2 estimate of samples x and y; kernel is (k a b) on broadcast
  column/row arrays. Diagonal self-pairs are omitted from within-sample means."
  [x y kernel]
  (jax/scoped
    (fn []
      (let [xc (np/expand-dims x 1)
            xr (np/expand-dims x 0)
            yc (np/expand-dims y 1)
            yr (np/expand-dims y 0)
            kxx (kernel xc xr)
            kyy (kernel yc yr)
            n (first (.-shape x))
            m (first (.-shape y))
            within (fn [k count]
                     (np/divide (np/subtract (np/sum k) (np/sum (np/diag k)))
                                (* count (dec count))))]
        (np/subtract
          (np/add (within kxx n) (within kyy m))
          (np/multiply 2 (np/mean (kernel xc yr))))))))

;; D2L 25.4.1.4 The Witness
(defn mmd-witness
  "Unscaled MMD witness g(s)=mean_i k(s,x_i)-mean_j k(s,y_j) on grid points."
  [grid x y kernel]
  (jax/scoped
    (fn []
      (let [gc (np/expand-dims grid 1)]
        (np/subtract (np/mean (kernel gc (np/expand-dims x 0)) 1)
                     (np/mean (kernel gc (np/expand-dims y 0)) 1))))))

;; D2L 25.4.2.3 Transport on the Line: W1 as area between CDFs
(defn wasserstein1-cdf
  "W1 of discrete p,q on sorted atoms: sum |F_p-F_q| times atom spacing."
  [atoms p q]
  (jax/scoped
    (fn []
      (let [gaps (np/abs (np/subtract (np/call "cumsum" p) (np/call "cumsum" q)))
            n (first (.-shape atoms))
            take-range (fn [x lo hi]
                         (np/call "take" x
                                  (np/array (vec (range lo hi)) {:dtype :int32})))
            widths (np/subtract (take-range atoms 1 n) (take-range atoms 0 (dec n)))]
        (np/sum (np/multiply (take-range gaps 0 (dec n)) widths))))))

(defn wasserstein2-gaussian
  "W2 between 1D Gaussians: sqrt((mu1-mu2)^2+(sigma1-sigma2)^2). JS number."
  [mu-p sigma-p mu-q sigma-q]
  (js/Math.sqrt (+ (* (- mu-p mu-q) (- mu-p mu-q))
                   (* (- sigma-p sigma-q) (- sigma-p sigma-q)))))

;; D2L 25.4.2.4 Entropic Regularization and Sinkhorn Iterations
(defn sinkhorn
  "Entropic OT by alternating scaling of the Gibbs kernel K=exp(-C/eps).

  Stops when the L1 column-sum error is below tol or after max-iters.
  Returns {:plan :cost :iterations}; plan and cost are caller-owned."
  [p q cost eps tol max-iters]
  (let [kernel (np/exp (np/divide (np/negative cost) eps))
        kernel-t (np/transpose kernel)]
    (loop [a (np/ones-like p) iteration 1]
      (let [[next-a error]
            (jax/scoped
              (fn []
                (let [b (np/divide q (np/matmul kernel-t a))
                      a2 (np/divide p (np/matmul kernel b))
                      err (np/sum (np/abs (np/subtract
                                            (np/multiply b (np/matmul kernel-t a2))
                                            q)))]
                  [a2 err])))]
        (jax/dispose a)
        (if (or (< (jax/to-clj error) tol) (>= iteration max-iters))
          (let [b (np/divide q (np/matmul kernel-t next-a))
                plan (np/multiply (np/multiply (np/expand-dims next-a 1) kernel)
                                  (np/expand-dims b 0))
                total (np/sum (np/multiply plan cost))]
            (jax/dispose [kernel kernel-t next-a b error])
            {:plan plan :cost total :iterations iteration})
          (do (jax/dispose error) (recur next-a (inc iteration))))))))

;; D2L 25.5.1.1 The Score
(defn mix-score
  "Score of sum_k w_k N(mu_k, sigma_k^2): responsibility-weighted springs.

  Responsibilities are a log-space softmax over components for stability."
  [x w mus sigmas]
  (jax/scoped
    (fn []
      (let [xc (np/expand-dims x 0)
            mu (np/expand-dims mus 1)
            sg (np/expand-dims sigmas 1)
            z (np/divide (np/subtract xc mu) sg)
            log-comp (np/subtract
                       (np/subtract (np/expand-dims (np/log w) 1) (np/log sg))
                       (np/multiply 0.5 (np/square z)))
            peak (np/max log-comp 0)
            shifted (np/exp (np/subtract log-comp peak))
            resp (np/divide shifted (np/sum shifted 0))
            spring (np/negative (np/divide (np/subtract xc mu) (np/square sg)))]
        (np/sum (np/multiply resp spring) 0)))))

;; D2L 25.5.1.2 The Fisher Divergence
(defn fisher-divergence-gaussian
  "D_F(N(mu-p,s-p^2)||N(mu-q,s-q^2)) for equal variances: delta^2/(2 sigma^4).

  Requires sigma-p = sigma-q; the score gap is the constant delta/sigma^2."
  [mu-p sigma-p mu-q sigma-q]
  (when-not (== sigma-p sigma-q)
    (throw (js/Error. "Equal-variance Gaussians required")))
  (let [delta (- mu-p mu-q)
        v (* sigma-p sigma-p)]
    (/ (* delta delta) (* 2 v v))))

;; D2L 25.5 Scores / Hyvärinen Score Matching
(defn score-matching-1d
  "1D Hyvärinen objective for linear score s(x)=alpha*x: 0.5*s^2+s'."
  [samples alpha]
  (jax/scoped
    (fn []
      (let [score (np/multiply alpha samples)]
        (np/mean (np/add (np/multiply 0.5 (np/square score)) alpha))))))

;; D2L 25.5.2.1 Score Matching: unnormalized quartic exp(-theta x^4/4)
(defn quartic-score-matching-theta
  "Minimizer 3*mean(x^2)/mean(x^6) of 0.5*theta^2*mean(x^6)-3*theta*mean(x^2)."
  [samples]
  (jax/scoped
    (fn []
      (np/divide (np/multiply 3 (np/mean (np/square samples)))
                 (np/mean (np/power samples 6))))))

;; D2L 25.5.2.2 A Test for Samples
(defn stein-expectation
  "Sample mean of the Stein operator g'(x)+g(x)*s_Q(x) of model Q.

  g-prime and g are test-function derivative/values at the samples; scores
  are s_Q at the samples. The mean is near zero when the samples come from Q."
  [g-prime g scores]
  (jax/scoped
    #(np/mean (np/add g-prime (np/multiply g scores)))))

;; D2L 25.5.3 The Kernel Stein Discrepancy
(defn ksd2-ustat
  "U-statistic KSD^2 with the RBF kernel for 1D samples and model scores.

  Builds the Stein kernel s s' k + s dk/dx' + dk/dx s' + d2k/dxdx' from
  pairwise differences d=x-x' and averages the off-diagonal entries."
  [samples scores length-scale]
  (jax/scoped
    (fn []
      (let [l2 (* length-scale length-scale)
            xc (np/expand-dims samples 1)
            xr (np/expand-dims samples 0)
            sc (np/expand-dims scores 1)
            sr (np/expand-dims scores 0)
            d (np/subtract xc xr)
            k (np/exp (np/divide (np/negative (np/square d)) (* 2 l2)))
            dk-dx (np/negative (np/multiply (np/divide d l2) k))
            dk-dy (np/multiply (np/divide d l2) k)
            d2k (np/multiply (np/subtract (/ 1 l2)
                                          (np/divide (np/square d) (* l2 l2)))
                             k)
            kappa (np/add
                    (np/add (np/multiply (np/multiply sc sr) k)
                            (np/multiply sc dk-dy))
                    (np/add (np/multiply dk-dx sr) d2k))
            n (first (.-shape samples))]
        (np/divide (np/subtract (np/sum kappa) (np/sum (np/diag kappa)))
                   (* n (dec n)))))))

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
