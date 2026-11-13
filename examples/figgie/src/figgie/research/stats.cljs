(ns figgie.research.stats
  "Numeric helpers for the research pipeline.

  Hot paths use JS arrays and Float64Array with loop/recur: Kiso's nested
  dotimes is miscompiled, and a three-argument (/ a b c) silently drops c."
  (:require [figgie.research.fast :refer [f+ f<]]))

(def MINUTE 60000)

(defn each
  "Calls (f i) for every i in [0, n)."
  [n f]
  (loop [i 0]
    (when (f< i n)
      (f i)
      (recur (f+ i 1)))))

(defn mean [xs]
  (let [n (.-length xs)]
    (loop [i 0 s 0]
      (if (< i n)
        (recur (inc i) (+ s (aget xs i)))
        (/ s n)))))

(defn quantile [xs p]
  (when (= 0 (.-length xs))
    (throw (js/Error. "Quantile requires observations")))
  (let [sorted (.sort (js/Float64Array.from xs))]
    (aget sorted (js/Math.floor (* (dec (.-length xs)) p)))))

(defn classify [y threshold]
  (cond
    (< y (- threshold)) 0
    (> y threshold) 2
    :else 1))

(defn vector-of
  "Feature vector of a sample for the price, lob or combined variant."
  [s variant]
  (cond
    (= variant "price") (.-price s)
    (= variant "lob") (.-lob s)
    :else (.concat (.-price s) (.-lob s))))

(defn design
  "Train-standardised design matrix with an intercept column, row-major n x w."
  [train variant]
  (let [n (.-length train)
        xs (js/Array. n)]
    (each n (fn [i] (aset xs i (vector-of (aget train i) variant))))
    (let [d (.-length (aget xs 0))
          w (inc d)
          centers (js/Float64Array. d)
          scales (js/Float64Array. d)
          X (js/Float64Array. (* n w))]
      (each n (fn [i]
                (let [x (aget xs i)]
                  (each d (fn [j]
                            (aset centers j (+ (aget centers j) (/ (aget x j) n))))))))
      (each n (fn [i]
                (let [x (aget xs i)]
                  (each d (fn [j]
                            (let [dx (- (aget x j) (aget centers j))]
                              (aset scales j (+ (aget scales j) (/ (* dx dx) n)))))))))
      (each d (fn [j]
                (let [s (js/Math.sqrt (aget scales j))]
                  (aset scales j (if (or (= s 0) (js/Number.isNaN s)) 1 s)))))
      (each n (fn [i]
                (let [x (aget xs i)
                      o (* i w)]
                  (aset X o 1)
                  (each d (fn [j]
                            (aset X (+ o j 1)
                                  (/ (- (aget x j) (aget centers j)) (aget scales j))))))))
      (js-obj "X" X "n" n "d" d "w" w "centers" centers "scales" scales))))

(defn transform-into
  "Writes the standardised row of sample s into row (intercept first)."
  [s variant design row]
  (let [x (vector-of s variant)
        d (.-d design)
        centers (.-centers design)
        scales (.-scales design)]
    (aset row 0 1)
    (each d (fn [j]
              (aset row (inc j) (/ (- (aget x j) (aget centers j)) (aget scales j)))))))

(defn solve
  "Gauss-Jordan elimination with partial pivoting; matrix is an array of row arrays."
  [matrix target]
  (let [n (.-length target)
        a (.map matrix (fn [r i]
                         (let [row (.slice r)]
                           (.push row (aget target i))
                           row)))]
    (each n
          (fn [k]
            (let [pivot (loop [i (inc k) p k]
                          (if (< i n)
                            (recur (inc i)
                                   (if (> (js/Math.abs (aget (aget a i) k))
                                          (js/Math.abs (aget (aget a p) k)))
                                     i
                                     p))
                            p))
                  held (aget a k)]
              (aset a k (aget a pivot))
              (aset a pivot held)
              (let [rk (aget a k)
                    scale (aget rk k)]
                (when (< (js/Math.abs scale) 1e-12)
                  (throw (js/Error. "Singular regression matrix")))
                (loop [j k]
                  (when (<= j n)
                    (aset rk j (/ (aget rk j) scale))
                    (recur (inc j))))
                (each n
                      (fn [i]
                        (when (not= i k)
                          (let [ri (aget a i)
                                factor (aget ri k)]
                            (loop [j k]
                              (when (<= j n)
                                (aset ri j (- (aget ri j) (* factor (aget rk j))))
                                (recur (inc j))))))))))))
    (.map a (fn [r] (aget r n)))))

(defn fit
  "Ridge regression of y (bps) on the standardised variant features."
  [train variant ridge]
  (when (= 0 (.-length train))
    (throw (js/Error. "Cannot train on empty data")))
  (let [m (design train variant)
        n (.-n m)
        w (.-w m)
        X (.-X m)
        a (js/Float64Array. (* w w))
        b (js/Float64Array. w)]
    (each n
          (fn [i]
            (let [y (.-y (aget train i))
                  o (* i w)]
              (each w
                    (fn [j]
                      (let [xj (aget X (+ o j))]
                        (aset b j (+ (aget b j) (/ (* xj y) n)))
                        (loop [k j]
                          (when (< k w)
                            (let [idx (+ (* j w) k)]
                              (aset a idx (+ (aget a idx) (/ (* xj (aget X (+ o k))) n))))
                            (recur (inc k))))))))))
    (let [rows (js/Array. w)]
      (each w (fn [j]
                (let [row (js/Array. w)]
                  (each w (fn [k]
                            (aset row k (if (< k j)
                                          (aget a (+ (* k w) j))
                                          (aget a (+ (* j w) k))))))
                  (when (> j 0)
                    (aset row j (+ (aget row j) (if (nil? ridge) 0.01 ridge))))
                  (aset rows j row))))
      (let [beta (solve rows (js/Array.from b))
            row (js/Float64Array. w)]
        (js-obj
         "beta" beta
         "centers" (.-centers m)
         "predict" (fn [s]
                     (transform-into s variant m row)
                     (loop [j 0 sum 0]
                       (if (< j w)
                         (recur (inc j) (+ sum (* (aget row j) (aget beta j))))
                         sum))))))))
