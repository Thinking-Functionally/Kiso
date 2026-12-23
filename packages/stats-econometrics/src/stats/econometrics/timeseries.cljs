 

(ns stats.econometrics.timeseries
  (:require [stats.data :as data]
            [stats.model :as model]
            [stats.timeseries :as ts]))

(defn- fail [message]
  (throw (ex-info message {})))

(defn- finite-number? [x]
  (and (number? x) (js/Number.isFinite x)))

(defn- ar-dataset [series p]
  (let [n (count series)
        original (vec series)
        lagged (mapv (fn [lag] (ts/lag original lag)) (range 1 (+ p 1)))
        indices (filterv (fn [i]
                           (and (finite-number? (nth original i))
                                (every? (fn [column]
                                          (finite-number? (nth column i)))
                                        lagged)))
                         (range n))
        take-at (fn [values] (mapv (fn [i] (nth values i)) indices))
        terms (mapv (fn [lag] (keyword nil (str "lag-" lag)))
                    (range 1 (+ p 1)))
        pairs (into [[(keyword nil "value") (take-at original)]]
                    (mapv (fn [term column] [term (take-at column)])
                          terms lagged))]
    {:dataset (data/dataset pairs)
     :terms terms
     :indices indices}))

(defn ar-ols
  "Fit an O(p) regression by ordinary least squares. This is deliberately not
  R arima/ML estimation; coefficients and inference follow lm semantics."
  ([series p] (ar-ols series p {}))
  ([series p options]
   (when-not (and (js/Number.isInteger p) (pos? p))
     (fail "AR order must be a positive integer"))
   (when (<= (count series) p)
     (fail "AR order must be smaller than the series length"))
   (let [{:keys [dataset terms indices]} (ar-dataset series p)
         intercept (not (false? (:intercept options)))
         fit (model/lm dataset
                       {:response (keyword nil "value")
                        :terms terms
                        :intercept intercept})]
     (assoc fit
            :method :ar-ols
            :order p
            :series (vec series)
            :rows indices
            :n-omitted (- (count series) (count indices))))))

(defn forecast-ar
  "Recursive one- through h-step forecasts from an ar-ols fit. No interval or
  innovation distribution is assumed."
  [fit horizon]
  (when-not (and (js/Number.isInteger horizon) (pos? horizon))
    (fail "forecast horizon must be a positive integer"))
  (let [order (:order fit)
        coefficients (model/coef fit)
        intercept? (:intercept fit)
        intercept (if intercept? (first coefficients) 0)
        ar-coefficients (if intercept? (rest coefficients) coefficients)]
    (loop [remaining horizon
           history (vec (take-last order (:series fit)))
           forecasts []]
      (if (zero? remaining)
        forecasts
        (let [next-value (+ intercept
                            (reduce + 0
                                    (map-indexed (fn [i coefficient]
                                                   (* coefficient
                                                      (nth history (- (count history) i 1))))
                                                 ar-coefficients)))]
          (recur (dec remaining)
                 (conj (subvec history 1) next-value)
                 (conj forecasts next-value)))))))

(defn- residual-vector [series fit]
  (let [initial (vec (repeat (count series) nil))]
    (loop [rows (:rows fit)
           residuals (:residuals fit)
           output initial]
      (if (empty? rows)
        output
        (recur (rest rows) (rest residuals)
               (assoc output (first rows) (first residuals)))))))

(defn- arma-dataset [series p q preliminary]
  (let [original (vec series)
        y-lags (mapv (fn [lag] (ts/lag original lag)) (range 1 (+ p 1)))
        preliminary-errors (residual-vector original preliminary)
        error-lags (mapv (fn [lag] (ts/lag preliminary-errors lag))
                         (range 1 (+ q 1)))
        all-predictors (into y-lags error-lags)
        indices (filterv (fn [i]
                           (and (finite-number? (nth original i))
                                (every? (fn [column]
                                          (finite-number? (nth column i)))
                                        all-predictors)))
                         (range (count original)))
        take-at (fn [values] (mapv (fn [i] (nth values i)) indices))
        ar-terms (mapv (fn [lag] (keyword nil (str "ar-" lag)))
                       (range 1 (+ p 1)))
        ma-terms (mapv (fn [lag] (keyword nil (str "ma-" lag)))
                       (range 1 (+ q 1)))
        terms (into ar-terms ma-terms)
        pairs (into [[(keyword nil "value") (take-at original)]]
                    (mapv (fn [term column] [term (take-at column)])
                          terms all-predictors))]
    {:dataset (data/dataset pairs)
     :terms terms
     :indices indices
     :preliminary-errors preliminary-errors}))

(defn arma-ols
  "Two-stage Hannan-Rissanen OLS approximation to ARMA(p,q). A preliminary
  AR(p+q) fit estimates innovations; the final lm regresses the response on AR
  lags and those innovation lags. This is not maximum-likelihood arima."
  ([series p q] (arma-ols series p q {}))
  ([series p q options]
   (when-not (and (js/Number.isInteger p) (>= p 0))
     (fail "AR order must be a non-negative integer"))
   (when-not (and (js/Number.isInteger q) (>= q 0))
     (fail "MA order must be a non-negative integer"))
   (when (zero? (+ p q))
     (fail "ARMA requires a positive AR or MA order"))
   (when (>= (+ p q) (count series))
     (fail "ARMA order sum must be smaller than the series length"))
   (let [preliminary-order (+ p q)
         preliminary (ar-ols series preliminary-order options)
         {:keys [dataset terms indices preliminary-errors]}
         (arma-dataset series p q preliminary)
         fit (model/lm dataset
                       {:response (keyword nil "value")
                        :terms terms
                        :intercept (not (false? (:intercept options)))})]
     (assoc fit
            :method :arma-ols
            :ar-order p
            :ma-order q
            :preliminary-order preliminary-order
            :preliminary-errors preliminary-errors
            :series (vec series)
            :rows indices
            :n-omitted (- (count series) (count indices))))))
