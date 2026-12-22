(ns stats.dist
  "Probability distributions. Parameters and edge cases follow R's d/p/q
  functions, except that invalid parameters raise an error. nil (NA) and NaN
  pass through."
  (:require [stats.special :as special]))

(defn- fail [message]
  (throw (ex-info message {})))

(defprotocol Distribution
  (-log-pdf [d x])
  (-cdf [d x])
  (-quantile [d p])
  (support [d])
  (mean [d])
  (variance [d]))

(defn- missing-or [x f]
  (cond
    (nil? x) nil
    (js/Number.isNaN x) x
    :else (f x)))

(defn log-pdf
  "Natural log of the density (or probability mass) at x."
  [d x]
  (missing-or x (fn [v] (-log-pdf d v))))

(defn pdf [d x]
  (missing-or x (fn [v] (js/Math.exp (-log-pdf d v)))))

(defn cdf
  "P(X <= x)."
  [d x]
  (missing-or x (fn [v] (-cdf d v))))

(defn quantile
  "Smallest x with cdf(x) >= p; NaN if p is outside [0, 1]."
  [d p]
  (missing-or p (fn [v]
                  (cond
                    (or (< v 0) (> v 1)) js/NaN
                    (= v 0) (first (support d))
                    (= v 1) (second (support d))
                    :else (-quantile d v)))))

;; ---- helpers ----

(def never js/Number.NEGATIVE_INFINITY)

(defn- x-log-y
  "x * log(y), taking 0 * log(0) as 0."
  [x y]
  (if (zero? x) 0 (* x (js/Math.log y))))

(defn- log-beta [a b]
  (- (+ (special/log-gamma a) (special/log-gamma b)) (special/log-gamma (+ a b))))

(defn- invert
  "Quantile of a continuous distribution by bisection on its cdf."
  [d p]
  (let [[low-end high-end] (support d)
        below? (fn [x] (< (-cdf d x) p))
        low (if (js/Number.isFinite low-end)
              low-end
              (loop [x -1]
                (if (below? x) x (recur (* 2 x)))))
        high (if (js/Number.isFinite high-end)
               high-end
               (loop [x 1]
                 (if (below? x) (recur (* 2 x)) x)))]
    (loop [low low
           high high]
      (let [mid (/ (+ low high) 2)]
        (cond
          (or (= mid low) (= mid high)) high
          (below? mid) (recur mid high)
          :else (recur low mid))))))

(defn- search
  "Smallest integer k in [0, ...] whose cdf reaches p."
  [d p]
  ;; R's fuzz, so that (quantile d (cdf d k)) is k despite rounding
  (let [target (* p (- 1 (* 64 js/Number.EPSILON)))
        high (loop [k 1]
               (if (< (-cdf d k) target) (recur (* 2 k)) k))]
    (loop [low -1
           high high]
      (if (<= (- high low) 1)
        high
        (let [mid (js/Math.floor (/ (+ low high) 2))]
          (if (< (-cdf d mid) target)
            (recur mid high)
            (recur low mid)))))))

;; ---- continuous ----

(def log-root-two-pi (* 0.5 (js/Math.log (* 2 js/Math.PI))))

(defn- standard-normal-cdf [z]
  (let [tail (* 0.5 (second (special/regularized-gamma 0.5 (* 0.5 z z))))]
    (if (<= z 0) tail (- 1 tail))))

(defrecord Normal [mu sigma]
  Distribution
  (-log-pdf [_ x]
    (let [z (/ (- x mu) sigma)]
      (- (* -0.5 z z) (js/Math.log sigma) log-root-two-pi)))
  (-cdf [_ x]
    (standard-normal-cdf (/ (- x mu) sigma)))
  (-quantile [d p]
    ;; solve in the lower tail, where p keeps its precision
    (if (> p 0.5)
      (- (* 2 mu) (invert d (- 1 p)))
      (invert d p)))
  (support [_] [never js/Infinity])
  (mean [_] mu)
  (variance [_] (* sigma sigma)))

(defrecord Uniform [low high]
  Distribution
  (-log-pdf [_ x]
    (if (<= low x high) (- (js/Math.log (- high low))) never))
  (-cdf [_ x]
    (max 0 (min 1 (/ (- x low) (- high low)))))
  (-quantile [_ p]
    (+ low (* p (- high low))))
  (support [_] [low high])
  (mean [_] (/ (+ low high) 2))
  (variance [_] (/ (* (- high low) (- high low)) 12)))

(defrecord Gamma [shape rate]
  Distribution
  (-log-pdf [_ x]
    (cond
      (or (< x 0) (= x js/Infinity)) never
      (= x 0) (cond (< shape 1) js/Infinity
                    (= shape 1) (js/Math.log rate)
                    :else never)
      :else (- (+ (* shape (js/Math.log rate)) (* (- shape 1) (js/Math.log x)))
               (* rate x)
               (special/log-gamma shape))))
  (-cdf [_ x]
    (first (special/regularized-gamma shape (* rate x))))
  (-quantile [d p] (invert d p))
  (support [_] [0 js/Infinity])
  (mean [_] (/ shape rate))
  (variance [_] (/ shape (* rate rate))))

(defrecord Beta [a b]
  Distribution
  (-log-pdf [_ x]
    (cond
      (or (< x 0) (> x 1)) never
      (and (= x 0) (< a 1)) js/Infinity
      (and (= x 1) (< b 1)) js/Infinity
      :else (- (+ (x-log-y (- a 1) x) (x-log-y (- b 1) (- 1 x)))
               (log-beta a b))))
  (-cdf [_ x]
    (special/incomplete-beta (max 0 (min 1 x)) a b))
  (-quantile [d p] (invert d p))
  (support [_] [0 1])
  (mean [_] (/ a (+ a b)))
  (variance [_] (/ (* a b) (* (+ a b) (+ a b) (+ a b 1)))))

(defrecord StudentT [df]
  Distribution
  (-log-pdf [_ x]
    (- (special/log-gamma (/ (+ df 1) 2))
       (special/log-gamma (/ df 2))
       (* 0.5 (js/Math.log (* df js/Math.PI)))
       (* (/ (+ df 1) 2) (js/Math.log1p (/ (* x x) df)))))
  (-cdf [_ x]
    (let [tail (* 0.5 (special/t-p-value x df))]
      (if (<= x 0) tail (- 1 tail))))
  (-quantile [_ p] (special/t-quantile p df))
  (support [_] [never js/Infinity])
  (mean [_] (if (> df 1) 0 js/NaN))
  (variance [_]
    (cond (> df 2) (/ df (- df 2))
          (> df 1) js/Infinity
          :else js/NaN)))

(defrecord FDist [df1 df2]
  Distribution
  (-log-pdf [_ x]
    (cond
      (or (< x 0) (= x js/Infinity)) never
      (= x 0) (cond (< df1 2) js/Infinity
                    (= df1 2) 0
                    :else never)
      :else (let [a (/ df1 2)
                  b (/ df2 2)
                  ratio (/ df1 df2)]
              (- (+ (* a (js/Math.log ratio)) (* (- a 1) (js/Math.log x)))
                 (* (+ a b) (js/Math.log1p (* ratio x)))
                 (log-beta a b)))))
  (-cdf [_ x]
    (cond
      (<= x 0) 0
      (= x js/Infinity) 1
      :else (let [scaled (* df1 x)
                  total (+ scaled df2)]
              (special/beta-ratio (/ scaled total) (/ df2 total) (/ df1 2) (/ df2 2)))))
  (-quantile [d p] (invert d p))
  (support [_] [0 js/Infinity])
  (mean [_] (if (> df2 2) (/ df2 (- df2 2)) js/NaN))
  (variance [_]
    (cond (> df2 4) (/ (* 2 df2 df2 (+ df1 df2 -2))
                       (* df1 (- df2 2) (- df2 2) (- df2 4)))
          (> df2 2) js/Infinity
          :else js/NaN)))

;; ---- discrete ----

(defn- log-choose [n k]
  (if (or (= k 0) (= k n))
    0
    (- (special/log-gamma (+ n 1))
       (special/log-gamma (+ k 1))
       (special/log-gamma (+ (- n k) 1)))))

(defrecord Binomial [n prob]
  Distribution
  (-log-pdf [_ k]
    (if (and (js/Number.isInteger k) (<= 0 k n))
      (+ (log-choose n k)
         (x-log-y k prob)
         (x-log-y (- n k) (- 1 prob)))
      never))
  (-cdf [_ x]
    (let [k (js/Math.floor x)]
      (cond (< k 0) 0
            (>= k n) 1
            :else (special/beta-ratio (- 1 prob) prob (- n k) (+ k 1)))))
  (-quantile [d p] (min n (search d p)))
  (support [_] [0 n])
  (mean [_] (* n prob))
  (variance [_] (* n prob (- 1 prob))))

(defrecord Poisson [lambda]
  Distribution
  (-log-pdf [_ k]
    (if (and (js/Number.isInteger k) (>= k 0))
      (- (x-log-y k lambda) lambda (special/log-gamma (+ k 1)))
      never))
  (-cdf [_ x]
    (let [k (js/Math.floor x)]
      (cond
        (< k 0) 0
        (= k js/Infinity) 1
        :else (second (special/regularized-gamma (+ k 1) lambda)))))
  (-quantile [d p] (if (zero? lambda) 0 (search d p)))
  (support [_] [0 js/Infinity])
  (mean [_] lambda)
  (variance [_] lambda))

;; ---- constructors ----

(defn- finite [v parameter]
  (when-not (and (number? v) (js/Number.isFinite v))
    (fail (str parameter " must be a finite number")))
  v)

(defn- positive [v parameter]
  (when-not (pos? (finite v parameter))
    (fail (str parameter " must be positive")))
  v)

(defn- probability [v]
  (when-not (<= 0 (finite v "prob") 1)
    (fail "prob must be between 0 and 1"))
  v)

(defn normal
  ([] (normal 0 1))
  ([mu sigma] (->Normal (finite mu "mean") (positive sigma "sd"))))

(defn uniform
  ([] (uniform 0 1))
  ([low high]
   (when-not (< (finite low "min") (finite high "max"))
     (fail "max must be greater than min"))
   (->Uniform low high)))

(defn gamma
  "{:shape s :rate r} or {:shape s :scale s}; the rate defaults to 1."
  [{:keys [shape rate scale]}]
  (when (and (some? rate) (some? scale))
    (fail "give rate or scale, not both"))
  (->Gamma (positive shape "shape")
           (if (some? scale)
             (/ 1 (positive scale "scale"))
             (positive (if (some? rate) rate 1) "rate"))))

(defn exponential
  ([] (exponential 1))
  ([rate] (->Gamma 1 (positive rate "rate"))))

(defn chi-squared [df]
  (->Gamma (/ (positive df "df") 2) 0.5))

(defn beta [a b]
  (->Beta (positive a "shape1") (positive b "shape2")))

(defn student-t [df]
  (->StudentT (positive df "df")))

(defn f-dist [df1 df2]
  (->FDist (positive df1 "df1") (positive df2 "df2")))

(defn binomial [n prob]
  (when-not (and (js/Number.isInteger n) (>= n 0))
    (fail "n must be a non-negative integer"))
  (->Binomial n (probability prob)))

(defn poisson [lambda]
  (when (neg? (finite lambda "lambda"))
    (fail "lambda must not be negative"))
  (->Poisson lambda))

;; ---- sampling ----

;; L'Ecuyer's MRG32k3a, the generator behind R's "L'Ecuyer-CMRG". The state is
;; mutable and all arithmetic stays within exact doubles.
(def m1 4294967087)
(def m2 4294944443)

(defn rng-from-state
  "Generator from six state values, as in the tail of R's .Random.seed."
  [state]
  (let [out (js/Float64Array. 6)]
    (dotimes [i 6]
      (aset out i (nth state i)))
    out))

(defn rng
  "Generator seeded by a non-negative integer."
  [seed]
  (when-not (and (js/Number.isInteger seed) (>= seed 0))
    (fail "seed must be a non-negative integer"))
  (rng-from-state
   (loop [x (inc (mod seed 2147483646))
          state []]
     (if (= (count state) 6)
       state
       (let [y (mod (* x 48271) 2147483647)]
         (recur y (conj state y)))))))

(defn uniform01
  "Next value in (0, 1), advancing the generator."
  [r]
  (let [p1 (mod (- (* 1403580 (aget r 1)) (* 810728 (aget r 0))) m1)
        p2 (mod (- (* 527612 (aget r 5)) (* 1370589 (aget r 3))) m2)]
    (aset r 0 (aget r 1))
    (aset r 1 (aget r 2))
    (aset r 2 p1)
    (aset r 3 (aget r 4))
    (aset r 4 (aget r 5))
    (aset r 5 p2)
    (/ (if (> p1 p2) (- p1 p2) (+ (- p1 p2) m1))
       (+ m1 1))))

(defn sample
  "One draw from d, or a vector of n draws, by inverting the cdf. Reproducible
  for a given seed, but not the same numbers as R's r* functions."
  ([d r] (quantile d (uniform01 r)))
  ([d r n]
   (vec (map (fn [_] (sample d r)) (range n)))))
