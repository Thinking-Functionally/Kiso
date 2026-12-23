(ns stats.finance.returns)

(defn- fail [message]
  (throw (ex-info message {})))

(defn- finite-number? [x]
  (and (number? x) (js/Number.isFinite x)))

(defn simple-returns
  "Simple returns diff(x)/x[-n], with each interval containing nil returning
  nil. Prices must be finite and non-zero."
  [values]
  (mapv (fn [previous current]
          (cond
            (or (nil? previous) (nil? current)) nil
            (not (and (finite-number? previous) (finite-number? current)))
            (fail "prices must be finite numbers")
            (zero? previous) (fail "cannot compute a return from a zero price")
            :else (/ (- current previous) previous)))
        (butlast values) (rest values)))

(defn log-returns
  "One-period log returns log(x[t]/x[t-1]). Prices must be finite and positive."
  [values]
  (mapv (fn [previous current]
          (cond
            (or (nil? previous) (nil? current)) nil
            (not (and (finite-number? previous) (finite-number? current)))
            (fail "prices must be finite numbers")
            (not (and (pos? previous) (pos? current)))
            (fail "log returns require positive prices")
            :else (js/Math.log (/ current previous))))
        (butlast values) (rest values)))

(defn cumulative-returns
  "Cumulative simple returns with compounding. nil propagates for the affected
  observation but later values continue from the prior cumulative product."
  [returns]
  (loop [remaining returns
         wealth 1
         out []]
    (if (empty? remaining)
      out
      (let [r (first remaining)
            _ (when (and (some? r) (not (finite-number? r)))
                (fail "returns must be finite numbers"))
            next-wealth (if (nil? r) wealth (* wealth (+ 1 r)))]
        (recur (rest remaining)
               next-wealth
               (conj out (if (nil? r) nil (- next-wealth 1))))))))

(defn drawdown
  "Return from the running maximum, with nil output at NA values."
  [values]
  (loop [remaining values
         peak nil
         out []]
    (if (empty? remaining)
      out
      (let [value (first remaining)
            next-peak (cond
                        (nil? value) peak
                        (not (finite-number? value))
                        (fail "values must be finite numbers")
                        (nil? peak) value
                        :else (max peak value))]
        (recur (rest remaining)
               next-peak
               (conj out (if (or (nil? value) (nil? next-peak))
                           nil
                           (- (/ value next-peak) 1))))))))

(defn annualized
  "[annualized mean, annualized sample volatility] for complete returns."
  [returns periods]
  (when-not (and (number? periods) (pos? periods) (js/Number.isFinite periods))
    (fail "periods must be a positive finite number"))
  (let [complete (vec (remove nil? returns))
        _ (when (some (fn [r] (not (finite-number? r))) complete)
            (fail "returns must be finite numbers"))
        n (count complete)
        _ (when (< n 2)
            (fail "annualized volatility requires at least two returns"))
        average (/ (reduce + 0 complete) n)
        variance (/ (reduce + 0
                            (map (fn [r]
                                   (let [d (- r average)] (* d d)))
                                 complete))
                    (- n 1))]
    [(* periods average)
     (* (js/Math.sqrt periods) (js/Math.sqrt variance))]))

(defn- complete [values]
  (vec (remove nil? values)))

(defn- sample-moments [values]
  (let [xs (complete values)
        _ (when (some (fn [x] (not (finite-number? x))) xs)
            (fail "values must be finite numbers"))
        n (count xs)
        _ (when (zero? n)
            (fail "moment requires at least one observation"))
        mean (/ (reduce + 0 xs) n)
        variance (when (> n 1)
                   (/ (reduce + 0
                              (map (fn [x]
                                     (let [d (- x mean)] (* d d))) xs))
                      (- n 1)))]
    {:mean mean :variance variance :n n}))

(defn- rolling [values window f]
  (when-not (and (js/Number.isInteger window) (pos? window))
    (fail "window must be a positive integer"))
  (when (> window (count values))
    (fail "window cannot exceed the series length"))
  (mapv (fn [end]
          (f (subvec (vec values) (- end window) end)))
        (range window (+ (count values) 1))))

(defn rolling-mean
  "Trailing arithmetic mean, omitting nil within each full-width window."
  [values window]
  (rolling values window (fn [window-values] (:mean (sample-moments window-values)))))

(defn rolling-sd
  "Trailing sample standard deviation. Windows must contain at least two
  non-missing observations."
  [values window]
  (rolling values window
           (fn [window-values]
             (let [{:keys [variance]} (sample-moments window-values)]
               (when (nil? variance)
                 (fail "rolling standard deviation requires two observations"))
               (js/Math.sqrt variance)))))

(defn- pairs [x y]
  (when (not= (count x) (count y))
    (fail "series must have the same length"))
  (filterv (fn [pair]
             (and (some? (first pair)) (some? (second pair))))
           (map vector x y)))

(defn covariance
  "Pairwise-complete sample covariance."
  [x y]
  (let [complete (pairs x y)
        n (count complete)
        _ (when (< n 2)
            (fail "covariance requires at least two complete pairs"))
        _ (when (some (fn [[a b]]
                        (not (and (finite-number? a) (finite-number? b))))
                      complete)
            (fail "values must be finite numbers"))
        x-values (map first complete)
        y-values (map second complete)
        x-mean (/ (reduce + 0 x-values) n)
        y-mean (/ (reduce + 0 y-values) n)]
    (/ (reduce + 0
               (map (fn [[a b]] (* (- a x-mean) (- b y-mean))) complete))
       (- n 1))))

(defn correlation
  "Pairwise-complete Pearson correlation."
  [x y]
  (let [complete (pairs x y)
        xs (mapv first complete)
        ys (mapv second complete)
        {x-var :variance} (sample-moments xs)
        {y-var :variance} (sample-moments ys)]
    (when (or (nil? x-var) (nil? y-var) (zero? x-var) (zero? y-var))
      (fail "correlation requires positive sample variances"))
    (/ (covariance xs ys) (js/Math.sqrt (* x-var y-var)))))

(defn covariance-matrix
  "Sample covariance matrix for dense observations laid out as n rows by p
  columns. Returns a p-by-p matrix."
  [observations]
  (let [n (count observations)
        p (if (zero? n) 0 (count (first observations)))]
    (when (< n 2)
      (fail "covariance matrix requires at least two observations"))
    (when (zero? p)
      (fail "covariance matrix requires at least one column"))
    (doseq [row observations]
      (when (not= (count row) p)
        (fail "all covariance rows must have the same length"))
      (when (some (fn [value]
                    (not (and (number? value) (js/Number.isFinite value)))) row)
        (fail "covariance matrix requires finite dense values")))
    (let [means (mapv (fn [j]
                        (/ (reduce + 0 (map (fn [row] (nth row j)) observations)) n))
                      (range p))]
      (mapv (fn [j]
              (mapv (fn [k]
                      (/ (reduce + 0
                                 (map (fn [row]
                                        (* (- (nth row j) (nth means j))
                                           (- (nth row k) (nth means k))))
                                      observations))
                         (- n 1)))
                    (range p)))
            (range p)))))
