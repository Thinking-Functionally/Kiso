(ns stats.econometrics.covariance)

(defn- fail [message]
  (throw (ex-info message {})))

(defn- transpose [matrix]
  (let [rows (count matrix)
        columns (count (first matrix))]
    (mapv (fn [j]
            (mapv (fn [i] (nth (nth matrix i) j)) (range rows)))
          (range columns))))

(defn- multiply [left right]
  (let [columns (count (first right))]
    (mapv (fn [row]
            (mapv (fn [j]
                    (loop [k 0
                           total 0.0]
                      (if (< k (count row))
                        (recur (inc k) (+ total (* (nth row k)
                                                  (nth (nth right k) j))))
                        total)))
                  (range columns)))
          left)))

(defn- meat [x residuals]
  (let [p (count x)
        n (count residuals)]
    (mapv (fn [j]
            (mapv (fn [k]
                    (loop [i 0
                           total 0.0]
                      (if (< i n)
                        (let [u (nth residuals i)]
                          (recur (inc i)
                                 (+ total (* u u (aget (nth x j) i)
                                             (aget (nth x k) i)))))
                        total)))
                  (range p)))
          (range p))))

(defn hc0
  "HC0 heteroskedasticity-robust covariance for an unweighted lm fit."
  [fit]
  (when (some? (:weights fit))
    (fail "HC covariance requires an unweighted lm fit"))
  (let [bread (mapv (fn [row]
                      (mapv (fn [j] (aget row j))
                            (range (.-length row))))
                    (:bread fit))
        middle (meat (:x fit) (:residuals fit))]
    {:terms (mapv :term (:coefficients fit))
     :matrix (multiply (multiply bread middle) (transpose bread))}))

(defn hc1
  "HC1 covariance: HC0 with R's n/(n-k) finite-sample correction."
  [fit]
  (let [result (hc0 fit)
        correction (/ (:n fit) (- (:n fit) (:rank fit)))]
    {:terms (:terms result)
     :matrix (mapv (fn [row]
                     (mapv (fn [value] (* correction value)) row))
                   (:matrix result))}))

(defn- lag-meat [x residuals lag]
  (let [p (count x)
        n (count residuals)]
    (mapv (fn [j]
            (mapv (fn [k]
                    (loop [i lag
                           total 0.0]
                      (if (< i n)
                        (let [u-now (nth residuals i)
                              u-lag (nth residuals (- i lag))]
                          (recur (inc i)
                                 (+ total (* u-now u-lag
                                             (aget (nth x j) i)
                                             (aget (nth x k) (- i lag))))))
                        total)))
                  (range p)))
          (range p))))

(defn- add-bartlett-lag [middle lag-matrix lag truncation]
  (let [weight (- 1 (/ lag (+ truncation 1)))]
    (mapv (fn [j]
            (mapv (fn [k]
                    (+ (nth (nth middle j) k)
                       (* weight (+ (nth (nth lag-matrix j) k)
                                    (nth (nth lag-matrix k) j)))))
                  (range (count middle))))
          (range (count middle)))))

(defn- covariance-bread [fit]
  (mapv (fn [row]
          (mapv (fn [j] (aget row j))
                (range (.-length row))))
        (:bread fit)))

(defn newey-west
  "Newey-West HAC covariance with Bartlett weights. The default bandwidth is
  floor(4 * (n/100)^(2/9)), following the usual R/NeweyWest rule of thumb."
  ([fit]
   (newey-west fit
               (js/Math.floor (* 4 (js/Math.pow (/ (:n fit) 100) (/ 2 9))))))
  ([fit lag]
   (when (some? (:weights fit))
     (fail "Newey-West covariance requires an unweighted lm fit"))
   (when-not (and (js/Number.isInteger lag) (>= lag 0))
     (fail "Newey-West lag must be a non-negative integer"))
   (when (>= lag (:n fit))
     (fail "Newey-West lag must be smaller than the sample size"))
   (let [middle (loop [l 1
                       total (meat (:x fit) (:residuals fit))]
                  (if (<= l lag)
                    (recur (inc l)
                           (add-bartlett-lag total
                                             (lag-meat (:x fit) (:residuals fit) l)
                                             l
                                             lag))
                    total))
         bread (covariance-bread fit)]
     {:terms (mapv :term (:coefficients fit))
      :matrix (multiply (multiply bread middle) (transpose bread))})))

(defn- fitted-clusters [fit cluster-ids]
  (let [n (:n fit)
        original-n (+ n (:n-omitted fit))]
    (cond
      (= (count cluster-ids) n) (vec cluster-ids)
      (= (count cluster-ids) original-n)
      (mapv (fn [i] (nth cluster-ids i)) (:rows fit))
      :else (fail (str "cluster IDs must align to fitted rows (" n
                       ") or original rows (" original-n ")")))))

(defn- cluster-meat [x residuals groups]
  (let [p (count x)]
    (mapv (fn [j]
            (mapv (fn [k]
                    (reduce
                      (fn [total group]
                        (let [score-j (reduce (fn [s i]
                                                (+ s (* (nth residuals i)
                                                        (aget (nth x j) i))))
                                              0 group)
                              score-k (reduce (fn [s i]
                                                (+ s (* (nth residuals i)
                                                        (aget (nth x k) i))))
                                              0 group)]
                          (+ total (* score-j score-k))))
                      0 groups))
                  (range p)))
          (range p))))

(defn clustered-covariance
  "One-way CR1 covariance for an unweighted lm fit. cluster-ids may contain
  fitted-row IDs or original dataset-row IDs; the latter are selected by the
  model's `:rows`."
  [fit cluster-ids]
  (when (some? (:weights fit))
    (fail "clustered covariance requires an unweighted lm fit"))
  (let [clusters (fitted-clusters fit cluster-ids)
        _ (when (some nil? clusters)
            (fail "cluster IDs must not contain NA"))
        groups (vals (group-by (fn [i] (nth clusters i)) (range (:n fit))))
        g (count groups)
        k (:rank fit)]
    (when (< g 2)
      (fail "clustered covariance requires at least two clusters"))
    (when (not (pos? (- (:n fit) k)))
      (fail "clustered covariance requires positive residual degrees of freedom"))
    (let [bread (covariance-bread fit)
          middle (cluster-meat (:x fit) (:residuals fit) groups)
          correction (* (/ g (- g 1)) (/ (- (:n fit) 1) (- (:n fit) k)))]
      {:terms (mapv :term (:coefficients fit))
       :matrix (mapv (fn [row]
                       (mapv (fn [value] (* correction value)) row))
                     (multiply (multiply bread middle) (transpose bread)))})))
