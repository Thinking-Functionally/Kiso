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
