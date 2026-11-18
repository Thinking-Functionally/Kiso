(ns puzzles.math
  (:require [puzzles.exact :as exact]))

(defn finite [x]
  (when-not (and (number? x) (js/Number.isFinite x))
    (throw (js/Error. "Expected a finite number.")))
  x)

(defn probability [x]
  (finite x)
  (when-not (<= 0 x 1)
    (throw (js/Error. "Probability must be between zero and one.")))
  x)

(defn natural [n]
  (when-not (and (js/Number.isSafeInteger n) (<= 0 n))
    (throw (js/Error. "Expected a nonnegative safe integer.")))
  n)

(defn gcd [a b]
  (natural a)
  (natural b)
  (loop [x a y b]
    (if (zero? y) x (recur y (mod x y)))))

(defn big-gcd [a b]
  (let [zero (exact/big 0)]
    (loop [x (if (< a zero) (exact/neg a) a)
           y (if (< b zero) (exact/neg b) b)]
      (if (= y zero) x (recur y (exact/rem x y))))))

(defn rational [numerator denominator]
  (let [a (exact/big numerator)
        b (exact/big denominator)
        zero (exact/big 0)]
    (when (= b zero)
      (throw (js/Error. "A rational denominator cannot be zero.")))
    (let [d (big-gcd a b)
          sign (if (< b zero) (exact/big -1) (exact/big 1))]
      {:numerator (exact/mul sign (exact/div a d))
       :denominator (exact/mul sign (exact/div b d))})))

(defn add-rational [a b]
  (rational (exact/add (exact/mul (:numerator a) (:denominator b))
                       (exact/mul (:numerator b) (:denominator a)))
            (exact/mul (:denominator a) (:denominator b))))

(defn choose [n k]
  (natural n)
  (natural k)
  (when (> k n)
    (throw (js/Error. "Binomial coefficient requires k <= n.")))
  (let [k (min k (- n k))]
    (loop [i 1 result (exact/big 1)]
      (if (> i k) result
          (recur (inc i)
                 (exact/div (exact/mul result (exact/big (+ (- n k) i)))
                            (exact/big i)))))))

(defn factorial [n]
  (natural n)
  (reduce (fn [value i] (exact/mul value (exact/big i)))
          (exact/big 1) (range 1 (inc n))))

(defn bisect
  ([f lo hi] (bisect f lo hi 1e-12 200))
  ([f lo hi tolerance max-steps]
   (finite lo)
   (finite hi)
   (finite tolerance)
   (natural max-steps)
   (when-not (and (< lo hi) (pos? tolerance) (pos? max-steps))
     (throw (js/Error. "Bisection needs lo < hi and positive tolerance/steps.")))
   (let [flo (finite (f lo)) fhi (finite (f hi))]
     (when (and (not (zero? flo)) (not (zero? fhi)) (= (pos? flo) (pos? fhi)))
       (throw (js/Error. "Root is not bracketed.")))
     (loop [a lo b hi fa flo fb fhi step 0]
       (let [mid (+ a (/ (- b a) 2)) fm (finite (f mid))]
         (cond
           (zero? fa) {:value a :residual fa :iterations step :bracket [a b]}
           (zero? fb) {:value b :residual fb :iterations step :bracket [a b]}
           (or (zero? fm) (<= (- b a) tolerance))
           {:value mid :residual fm :iterations step :bracket [a b]}
           (>= step max-steps) (throw (js/Error. "Bisection did not converge."))
           (= (pos? fa) (pos? fm)) (recur mid b fm fb (inc step))
           :else (recur a mid fa fm (inc step))))))))

(defn simpson [f a b intervals]
  (finite a)
  (finite b)
  (natural intervals)
  (when-not (and (<= a b) (pos? intervals) (even? intervals))
    (throw (js/Error. "Simpson integration requires a <= b and positive even intervals.")))
  (let [h (/ (- b a) intervals)
        interior (reduce + 0
                         (map (fn [i] (* (if (odd? i) 4 2)
                                         (finite (f (+ a (* h i))))))
                              (range 1 intervals)))]
    (* (/ h 3) (+ (finite (f a)) (finite (f b)) interior))))

(defn golden-minimum
  ([f lo hi] (golden-minimum f lo hi 1e-10 200))
  ([f lo hi tolerance max-steps]
   (finite lo)
   (finite hi)
   (finite tolerance)
   (natural max-steps)
   (when-not (and (< lo hi) (pos? tolerance) (pos? max-steps))
     (throw (js/Error. "Minimization requires ordered bounds and positive tolerance/steps.")))
   (let [ratio (/ (- (js/Math.sqrt 5) 1) 2)]
     (loop [a lo b hi step 0]
       (let [c (- b (* ratio (- b a))) d (+ a (* ratio (- b a)))
             fc (finite (f c)) fd (finite (f d))]
         (cond
           (<= (- b a) tolerance)
           (let [x (/ (+ a b) 2)]
             {:value x :objective (finite (f x)) :iterations step :bracket [a b]})
           (>= step max-steps) (throw (js/Error. "Minimization did not converge."))
           (< fc fd) (recur a d (inc step))
           :else (recur c b (inc step))))))))
