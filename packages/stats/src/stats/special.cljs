(ns stats.special)

;; Lanczos approximation, g = 7
(def lanczos
  #js [0.99999999999980993 676.5203681218851 -1259.1392167224028
       771.32342877765313 -176.61502916214059 12.507343278686905
       -0.13857109526572012 9.9843695780195716e-6 1.5056327351493116e-7])

(defn log-gamma
  "Natural log of the gamma function, for x > 0."
  [x]
  (if (< x 0.5)
    (- (js/Math.log (/ js/Math.PI (js/Math.sin (* js/Math.PI x))))
       (log-gamma (- 1 x)))
    (let [z (- x 1)
          t (+ z 7.5)
          series (loop [i 1
                        s (aget lanczos 0)]
                   (if (< i 9)
                     (recur (inc i) (+ s (/ (aget lanczos i) (+ z i))))
                     s))]
      (+ (* 0.5 (js/Math.log (* 2 js/Math.PI)))
         (* (+ z 0.5) (js/Math.log t))
         (- t)
         (js/Math.log series)))))

(defn- away-from-zero [v]
  (if (< (js/Math.abs v) 1e-300) 1e-300 v))

(defn- beta-fraction
  "Continued fraction for the incomplete beta function (modified Lentz)."
  [x a b]
  (let [d0 (/ 1 (away-from-zero (- 1 (/ (* (+ a b) x) (+ a 1)))))]
    (loop [m 1
           c 1
           d d0
           h d0]
      (let [m2 (* 2 m)
            even (/ (* m (- b m) x) (* (+ a m2 -1) (+ a m2)))
            d1 (/ 1 (away-from-zero (+ 1 (* even d))))
            c1 (away-from-zero (+ 1 (/ even c)))
            odd (- (/ (* (+ a m) (+ a b m) x) (* (+ a m2) (+ a m2 1))))
            d2 (/ 1 (away-from-zero (+ 1 (* odd d1))))
            c2 (away-from-zero (+ 1 (/ odd c1)))
            delta (* d2 c2)
            next-h (* h d1 c1 delta)]
        (if (and (< m 500) (> (js/Math.abs (- delta 1)) 1e-15))
          (recur (inc m) c2 d2 next-h)
          next-h)))))

(defn- beta-ratio
  "I_x(a, b), where y = 1 - x is passed in so that it keeps full precision."
  [x y a b]
  (cond
    (<= x 0) 0
    (<= y 0) 1
    :else
    (let [front (js/Math.exp (+ (- (log-gamma (+ a b)) (log-gamma a) (log-gamma b))
                                (* a (js/Math.log x))
                                (* b (js/Math.log y))))]
      (if (< x (/ (+ a 1) (+ a b 2)))
        (/ (* front (beta-fraction x a b)) a)
        (- 1 (/ (* front (beta-fraction y b a)) b))))))

(defn incomplete-beta
  "Regularized incomplete beta function I_x(a, b)."
  [x a b]
  (beta-ratio x (- 1 x) a b))

(defn t-p-value
  "Two-sided p-value of a t statistic with df degrees of freedom."
  [t df]
  (let [t2 (* t t)
        total (+ df t2)]
    (beta-ratio (/ df total) (/ t2 total) (/ df 2) 0.5)))

(defn f-p-value
  "Upper-tail p-value of an F statistic with df1 and df2 degrees of freedom."
  [f df1 df2]
  (let [scaled (* df1 f)
        total (+ df2 scaled)]
    (beta-ratio (/ df2 total) (/ scaled total) (/ df2 2) (/ df1 2))))

(defn t-quantile
  "Quantile of Student's t distribution, for 0 < p < 1."
  [p df]
  (cond
    (< p 0.5) (- (t-quantile (- 1 p) df))
    (= p 0.5) 0
    :else
    (let [tails (* 2 (- 1 p))
          upper (loop [t 1]
                  (if (> (t-p-value t df) tails)
                    (recur (* 2 t))
                    t))]
      (loop [low 0
             high upper]
        (let [mid (/ (+ low high) 2)]
          (cond
            (or (= mid low) (= mid high)) mid
            (> (t-p-value mid df) tails) (recur mid high)
            :else (recur low mid)))))))
