(ns jax.example.mathematics.information-test
  "Kiso assertions for D2L Chapter 25 (Information Theory).

  Vitest is only the test host. Every assertion is evaluated by Kiso source.
  Each check runs in a jax scope so the arrays it creates are released
  afterwards."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.mathematics.information :as info]))

(defn- host [x] (jax/to-clj x))

;; Same semantics as vitest toBeCloseTo(expected, digits).
(defn- close-to? [expected actual digits]
  (< (abs (- expected actual)) (* 0.5 (js/Math.pow 10 (- digits)))))

(defn entropy-cross-entropy-kl-check []
  (jax/scoped
    (fn []
      (let [p (np/array [0.5 0.5])
            q (np/array [0.25 0.75])
            h (host (info/entropy p))
            ce (host (info/cross-entropy p q))
            kl (host (info/kl-divergence p q))]
        (and (close-to? (js/Math.log 2) h 5)
             (close-to? (+ h kl) ce 5))))))

(defn independent-mutual-information-check []
  (jax/scoped
    (fn []
      (let [joint (np/array [[0.25 0.25] [0.25 0.25]])]
        (close-to? 0 (host (info/mutual-information joint)) 5)))))

(defn perplexity-js-tv-check []
  (jax/scoped
    (fn []
      (let [p (np/array [0.5 0.5])
            q (np/array [1 0])
            pp (info/perplexity p q)
            tv (info/total-variation p q)
            js (info/jensen-shannon p q)]
        (and (js/Number.isFinite (host pp))
             (close-to? 0.5 (host tv) 6)
             (>= (host js) 0))))))

(defn infonce-check []
  (jax/scoped
    (fn []
      (let [loss (info/infonce-loss (np/array [[2 0.2] [0.1 1.8]]))]
        (and (< (host loss) 0.5)
             (>= (- (js/Math.log 2) (host loss)) 0))))))

(defn transport-score-fano-check []
  (jax/scoped
    (fn []
      (let [wasserstein (info/wasserstein-1d (np/array [0 1]) (np/array [1 2]))
            score (info/score-matching-1d (np/array [-1 1]) -1)
            fano (info/fano-bound 0.1 10)]
        (and (close-to? 1 (host wasserstein) 6)
             (close-to? -0.5 (host score) 6)
             (< (host fano) 1))))))

(defn mmd-kernels-check []
  (jax/scoped
    (fn []
      (let [x (np/array [0 1])
            y (np/array [0 1])
            ;; Linear kernel: within terms are 0, cross mean is 0.25, so -0.5.
            same (info/mmd2-unbiased x y info/linear-kernel)
            rbf (info/mmd2-unbiased (np/array [0 0]) (np/array [5 5])
                                    (info/rbf-kernel 1))
            u (np/array [1 1 1])
            v (np/array [3 3 3])
            lin (info/mmd2-unbiased u v info/linear-kernel)
            quad (info/mmd2-unbiased u v info/quadratic-kernel)]
        (and (close-to? -0.5 (host same) 5)
             (close-to? 2 (host rbf) 4)
             (close-to? 4 (host lin) 5)
             (close-to? (+ 4 64) (host quad) 4))))))

(defn mmd-closed-form-check []
  (jax/scoped
    (fn []
      (let [p (np/array [-0.5 0 0.5])
            q (np/array [2.5 3 3.5])
            grid (np/array [0 3])
            w (host (info/mmd-witness grid p q (info/rbf-kernel 1)))]
        (and (close-to? 0.047 (info/mmd2-gaussian-rbf 0 1 0.5 1 1) 3)
             (close-to? 1.155 (info/mmd2-gaussian-rbf 0 1 8 1 1) 3)
             (close-to? 0.0942 (info/mmd2-gaussian-rbf 0 1 0 2 1) 4)
             (> (nth w 0) 0)
             (< (nth w 1) 0))))))

(defn wasserstein-cdf-gaussian-check []
  (jax/scoped
    (fn []
      (let [atoms (np/array [0 1 2 3 4 5])
            p (np/array [0.3 0.2 0.25 0.1 0.1 0.05])
            q (np/array [0.05 0.1 0.1 0.25 0.2 0.3])
            w1 (info/wasserstein1-cdf atoms p q)]
        (and (close-to? 1.7 (host w1) 5)
             (close-to? 5 (info/wasserstein2-gaussian 0 1 3 5) 10))))))

(defn sinkhorn-check []
  (let [atoms [0 1 2 3 4 5]
        cost (np/array (vec (for [a atoms] (vec (for [b atoms] (* (- a b) (- a b)))))))
        p (np/array [0.3 0.2 0.25 0.1 0.1 0.05])
        q (np/array [0.05 0.1 0.1 0.25 0.2 0.3])
        result (info/sinkhorn p q cost 2.0 1e-5 10000)
        plan (:plan result)
        passed (and (close-to? 4.065 (host (:cost result)) 2)
                    (< (:iterations result) 200)
                    (close-to? 0.3 (nth (host (np/sum plan 0)) 5) 4)
                    (close-to? 0.3 (nth (host (np/sum plan 1)) 0) 4))]
    (jax/dispose [cost p q plan (:cost result)])
    passed))

(defn mixture-score-fisher-check []
  (jax/scoped
    (fn []
      (let [x (np/array [-5 0 5])
            w (np/array [0.7 0.3])
            mus (np/array [-5 5])
            sigmas (np/array [1 1])
            score (host (info/mix-score x w mus sigmas))]
        (and (close-to? 0 (nth score 0) 4)
             (close-to? 0 (nth score 2) 4)
             ;; Weighted valley point: s(0) = m*tanh(-c_w), c_w=0.5*log(7/3), m=5.
             (close-to? (* 5 (js/Math.tanh (* -0.5 (js/Math.log (/ 0.7 0.3)))))
                        (nth score 1) 4)
             (close-to? 0.5 (info/fisher-divergence-gaussian 0 1 1 1) 10)
             (close-to? 0.125 (info/fisher-divergence-gaussian 0 2 2 2) 10))))))

(defn quartic-stein-check []
  (jax/scoped
    (fn []
      (let [x (np/array [1 -1 2])
            s (np/array [-1 1])
            scores (np/array [1 -1])
            ones (np/array [1 1])]
        (and (close-to? (/ 6 22) (host (info/quartic-score-matching-theta x)) 5)
             (close-to? 0 (host (info/stein-expectation ones s scores)) 6)
             (close-to? -1.5
                        (host (info/stein-expectation
                                (np/array [0 0]) (np/array [1 1]) (np/array [-1 -2])))
                        6))))))

(defn ksd-ustat-check []
  (jax/scoped
    (fn []
      (let [flat (info/ksd2-ustat (np/array [0 1]) (np/array [0 0]) 1)
            kappa (* -8 (js/Math.exp -2))
            value (info/ksd2-ustat (np/array [0 2]) (np/array [1 -1]) 1)]
        (and (close-to? 0 (host flat) 6)
             (close-to? kappa (host value) 5))))))

;; Every D2L Chapter 25 check, in original test order.
(def cases
  [["relates entropy, cross-entropy, and KL divergence" entropy-cross-entropy-kl-check]
   ["computes mutual information of independent joint variables as zero" independent-mutual-information-check]
   ["connects perplexity, JS divergence, and total variation" perplexity-js-tv-check]
   ["computes a stable InfoNCE loss and mutual-information lower bound" infonce-check]
   ["covers transport, score matching, and Fano bounds" transport-score-fano-check]
   ["D2L 25.4.1 estimates MMD^2 with linear, quadratic, and RBF kernels" mmd-kernels-check]
   ["D2L 25.4.1 matches the closed-form Gaussian RBF MMD^2 and witness" mmd-closed-form-check]
   ["D2L 25.4.2.3 computes W1 from CDF gaps and W2 between Gaussians" wasserstein-cdf-gaussian-check]
   ["D2L 25.4.2.4 Sinkhorn iterations meet both marginals" sinkhorn-check]
   ["D2L 25.5.1 mixture score and Gaussian Fisher divergence" mixture-score-fisher-check]
   ["D2L 25.5.2 fits the quartic by score matching and applies Stein tests" quartic-stein-check]
   ["D2L 25.5.3 kernel Stein discrepancy U-statistic" ksd-ustat-check]])

(defn titles
  "Check titles as a JS array, in original order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
