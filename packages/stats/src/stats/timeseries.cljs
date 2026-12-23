(ns stats.timeseries)

(defn- fail [message]
  (throw (ex-info message {})))

(defn- lag-count [k]
  (when-not (and (js/Number.isInteger k) (>= k 0))
    (fail "lag must be a non-negative integer"))
  k)

(defn lag
  "Shift values forward by k positions, filling the new leading values with nil."
  ([values] (lag values 1))
  ([values k]
   (let [n (count values)
         k (lag-count k)]
     (mapv (fn [i]
             (if (< i k) nil (nth values (- i k))))
           (range n)))))

(defn lead
  "Shift values backward by k positions, filling trailing values with nil."
  ([values] (lead values 1))
  ([values k]
   (let [n (count values)
         k (lag-count k)]
     (mapv (fn [i]
             (let [source (+ i k)]
               (if (>= source n) nil (nth values source))))
           (range n)))))

(defn difference
  "Finite value differences at lag k. Either operand nil produces nil."
  ([values] (difference values 1))
  ([values k]
   (let [k (lag-count k)
         shifted (lag values k)]
     (mapv (fn [value previous]
             (cond
               (or (nil? value) (nil? previous)) nil
               (not (and (number? value) (js/Number.isFinite value)
                         (number? previous) (js/Number.isFinite previous)))
               (fail "difference requires finite numeric values")
               :else (- value previous)))
           values shifted))))

(defn- dense-values [values]
  (let [result (vec (remove nil? values))]
    (when (some (fn [value]
                  (not (and (number? value) (js/Number.isFinite value))))
                result)
      (fail "time series values must be finite numbers or nil"))
    result))

(defn autocovariance
  "Biased autocovariance at lag k, with denominator equal to the number of
  non-missing observations. Pairs are pairwise-complete."
  [values k]
  (let [k (lag-count k)
        complete (dense-values values)
        n (count complete)
        _ (when (>= k (count values))
            (fail "lag must be smaller than the series length"))]
    (when (zero? n)
      (fail "autocovariance requires at least one observation"))
    (let [mean (/ (reduce + 0 complete) n)
          numerator (loop [i k
                           total 0.0]
                      (if (< i (count values))
                        (let [current (nth values i)
                              previous (nth values (- i k))]
                          (recur (inc i)
                                 (if (and (some? current) (some? previous))
                                   (+ total (* (- current mean) (- previous mean)))
                                   total)))
                        total))]
      (/ numerator n))))

(defn acf
  "Biased sample autocorrelation. Pairs containing NA are omitted from the
  numerator, while the denominator uses the non-missing series count."
  [values k]
  (let [base (autocovariance values 0)]
    (when (zero? base)
      (fail "acf is undefined for a constant series"))
    (/ (autocovariance values k) base)))

(defn- rolling [values window f]
  (when-not (and (js/Number.isInteger window) (pos? window))
    (fail "window must be a positive integer"))
  (when (> window (count values))
    (fail "window cannot exceed the series length"))
  (mapv (fn [end]
          (f (subvec (vec values) (- end window) end)))
        (range window (+ (count values) 1))))

(defn rolling-mean
  "Trailing-window means. nil values are omitted within each full-width window;
  a window with no complete observations returns nil."
  [values window]
  (rolling values window
           (fn [window-values]
             (let [complete (dense-values window-values)]
               (if (empty? complete)
                 nil
                 (/ (reduce + 0 complete) (count complete)))))))

(defn rolling-sd
  "Trailing-window sample standard deviations. Windows require at least two
  complete observations; nil is returned for an empty window."
  [values window]
  (rolling values window
           (fn [window-values]
             (let [complete (dense-values window-values)
                   n (count complete)]
               (cond
                 (zero? n) nil
                 (= n 1) (fail "rolling standard deviation requires two observations")
                 :else (let [mean (/ (reduce + 0 complete) n)
                             variance (/ (reduce + 0
                                                 (map (fn [value]
                                                        (let [d (- value mean)] (* d d)))
                                                      complete))
                                         (- n 1))]
                         (js/Math.sqrt variance)))))))
