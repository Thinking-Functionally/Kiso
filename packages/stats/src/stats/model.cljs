(ns stats.model
  (:require [stats.formula :as formula]
            [stats.linalg :as linalg]
            [stats.special :as special]))

(defn- sum-of [n f]
  (loop [i 0
         total 0]
    (if (< i n)
      (recur (inc i) (+ total (f i)))
      total)))

(defn lm
  "Fit ordinary or weighted least squares from a formula or formula map."
  ([ds formula-spec] (lm ds formula-spec {}))
  ([ds formula-spec options]
   (let [{:keys [response terms intercept columns x y weights weighted? rows n-omitted design]}
         (formula/model-matrix ds formula-spec options)
         n (count rows)
         positive-weights (count (filter pos? weights))
         [beta unscaled residuals rank unscaled-covariance]
         (if weighted?
           (linalg/weighted-least-squares x y weights)
           (linalg/least-squares x y))
         fitted (mapv (fn [i] (- (aget y i) (aget residuals i))) (range n))
         df-intercept (if intercept 1 0)
         df-residual (- positive-weights rank)
         df-model (- rank df-intercept)
         rss (sum-of n (fn [i]
                         (* (aget weights i)
                            (aget residuals i)
                            (aget residuals i))))
         weight-sum (reduce + 0 weights)
         centre (if intercept
                  (/ (sum-of n (fn [i] (* (aget weights i) (nth fitted i))))
                     weight-sum)
                  0)
         mss (sum-of n (fn [i]
                         (let [d (- (nth fitted i) centre)]
                           (* (aget weights i) d d))))
         variance (if (pos? df-residual) (/ rss df-residual) js/Number.NaN)
         covariance (mapv (fn [row]
                            (mapv (fn [i] (* variance (aget row i)))
                                  (range (.-length row))))
                          unscaled-covariance)
         r-squared (/ mss (+ mss rss))]
     {:response response
      :terms terms
      :intercept intercept
      :design design
      :x x
      :rank rank
      :bread unscaled-covariance
      :weights (when weighted? (vec weights))
      :coefficients (mapv (fn [j]
                            (let [estimate (aget beta j)
                                  std-error (js/Math.sqrt (* variance (aget unscaled j)))
                                  t (/ estimate std-error)]
                              {:term (nth columns j)
                               :estimate estimate
                               :std-error std-error
                               :t t
                               :p (if (pos? df-residual)
                                    (special/t-p-value t df-residual)
                                    js/Number.NaN)}))
                          (range (count columns)))
      :covariance covariance
      :fitted fitted
      :residuals (vec residuals)
      :rows rows
      :n n
      :n-omitted n-omitted
      :n-positive-weights positive-weights
      :df-residual df-residual
      :sigma (js/Math.sqrt variance)
      :r-squared r-squared
      :adj-r-squared (- 1 (* (- 1 r-squared)
                             (/ (- positive-weights df-intercept) df-residual)))
      :f (when (and (pos? df-model) (pos? df-residual))
           (let [value (/ (/ mss df-model) variance)]
             {:value value
              :df1 df-model
              :df2 df-residual
              :p (special/f-p-value value df-model df-residual)}))})))

(defn confint
  "Confidence intervals for the coefficients of a fitted model."
  ([model] (confint model 0.95))
  ([model level]
   (let [df (:df-residual model)
         q (if (pos? df)
             (special/t-quantile (/ (+ 1 level) 2) df)
             js/Number.NaN)]
     (vec (map (fn [c]
                 (let [half (* q (:std-error c))]
                   {:term (:term c)
                    :lower (- (:estimate c) half)
                    :upper (+ (:estimate c) half)}))
               (:coefficients model))))))

(defn coef
  "Coefficient estimates in design-matrix order."
  [model]
  (mapv :estimate (:coefficients model)))

(defn fitted-values [model]
  (:fitted model))

(def fitted fitted-values)

(defn residuals [model]
  (:residuals model))

(defn vcov
  "Coefficient covariance matrix with coefficient labels."
  [model]
  {:terms (mapv :term (:coefficients model))
   :matrix (:covariance model)})

(defn predict
  "Predict fitted response values. With new data, missing predictor rows return
  nil, matching the stats NA distinction."
  ([model] (:fitted model))
  ([model new-data]
   (let [coefficients (coef model)]
     (mapv (fn [row]
             (if (some nil? row)
               nil
               (reduce + 0 (map * coefficients row))))
           (formula/prediction-rows new-data (:design model))))))
