(ns stats.model
  (:require [stats.data :as data]
            [stats.linalg :as linalg]
            [stats.special :as special]))

(defn- fail [message]
  (throw (ex-info message {})))

(def term-pattern #"[A-Za-z_.][A-Za-z0-9_.]*")

(defn- parse-formula
  "Parse \"y ~ x1 + x2\". A 0 term, or a trailing - 1, drops the intercept."
  [text]
  (let [sides (.split text "~")
        _ (when (not= (.-length sides) 2)
            (fail (str "unsupported formula: " text)))
        response (.trim (aget sides 0))
        rhs (.replace (aget sides 1) #"-\s*1\s*$" "+ 0")
        tokens (vec (map (fn [token] (.trim token)) (.split rhs "+")))]
    (doseq [token (conj tokens response)]
      (when-not (or (= token "0") (= token "1") (some? (re-matches term-pattern token)))
        (fail (str "unsupported formula term: " token))))
    {:response (keyword response)
     :terms (vec (map keyword (filter (fn [token] (and (not= token "0") (not= token "1"))) tokens)))
     :intercept (not (some (fn [token] (= token "0")) tokens))}))

;; Kiso's `keyword` throws when given a keyword.
(defn- as-keyword [x]
  (if (keyword? x) x (keyword x)))

(defn- normalize-formula [formula]
  (if (string? formula)
    (parse-formula formula)
    {:response (as-keyword (:response formula))
     :terms (vec (map as-keyword (:terms formula)))
     :intercept (not (false? (:intercept formula)))}))

(defn- numeric? [values]
  (every? number? values))

(defn- finite-array [values column-name]
  (let [out (js/Float64Array. (count values))]
    (dotimes [i (count values)]
      (let [v (nth values i)]
        (when-not (js/Number.isFinite v)
          (fail (str (name column-name) " has a value that is not finite")))
        (aset out i v)))
    out))

(defn- indicator [values level]
  (let [out (js/Float64Array. (count values))]
    (dotimes [i (count values)]
      (aset out i (if (= (nth values i) level) 1 0)))
    out))

(defn- term-columns
  "Design-matrix columns for one term: itself if numeric, otherwise one
  treatment dummy per level, leaving out the first unless full? is true."
  [values column-name full?]
  (if (numeric? values)
    [[(name column-name) (finite-array values column-name)]]
    (let [levels (vec (sort (distinct values)))]
      (when (< (count levels) 2)
        (fail (str (name column-name) " needs at least 2 levels")))
      (vec (map (fn [level] [(str (name column-name) level) (indicator values level)])
                (if full? levels (rest levels)))))))

(defn- design
  "[name Float64Array] pairs for the right-hand side."
  [values-of terms intercept? n]
  (loop [remaining terms
         full? (not intercept?)
         columns (if intercept?
                   [["(Intercept)" (.fill (js/Float64Array. n) 1)]]
                   [])]
    (if (empty? remaining)
      columns
      (let [term (first remaining)
            values (values-of term)]
        (recur (rest remaining)
               (and full? (numeric? values))
               (into columns (term-columns values term full?)))))))

(defn- sum-of [n f]
  (loop [i 0
         total 0]
    (if (< i n)
      (recur (inc i) (+ total (f i)))
      total)))

(defn lm
  "Ordinary least squares. formula is \"y ~ x1 + x2\" or
  {:response :y :terms [:x1 :x2] :intercept true}. Rows with NA in any
  variable used are omitted."
  [ds formula]
  (let [{:keys [response terms intercept]} (normalize-formula formula)
        used (vec (map (fn [column-name] [column-name (data/column ds column-name)])
                       (cons response terms)))
        rows (vec (filter (fn [i] (every? (fn [pair] (some? (nth (second pair) i))) used))
                          (range (data/nrow ds))))
        n (count rows)
        _ (when (zero? n)
            (fail "no complete rows"))
        values-of (fn [column-name]
                    (let [values (data/column ds column-name)]
                      (vec (map (fn [i] (nth values i)) rows))))
        _ (when-not (numeric? (values-of response))
            (fail (str "response " (name response) " must be numeric")))
        y (finite-array (values-of response) response)
        columns (design values-of terms intercept n)
        [beta unscaled residuals rank] (linalg/least-squares (map second columns) y)
        fitted (js/Float64Array. n)
        _ (dotimes [i n]
            (aset fitted i (- (aget y i) (aget residuals i))))
        df-intercept (if intercept 1 0)
        df-residual (- n rank)
        df-model (- rank df-intercept)
        rss (sum-of n (fn [i] (* (aget residuals i) (aget residuals i))))
        centre (if intercept (/ (sum-of n (fn [i] (aget fitted i))) n) 0)
        mss (sum-of n (fn [i] (let [d (- (aget fitted i) centre)] (* d d))))
        variance (if (pos? df-residual) (/ rss df-residual) js/Number.NaN)
        r-squared (/ mss (+ mss rss))]
    {:response response
     :terms terms
     :intercept intercept
     :coefficients (vec (map (fn [j]
                               (let [estimate (aget beta j)
                                     std-error (js/Math.sqrt (* variance (aget unscaled j)))
                                     t (/ estimate std-error)]
                                 {:term (first (nth columns j))
                                  :estimate estimate
                                  :std-error std-error
                                  :t t
                                  :p (if (pos? df-residual)
                                       (special/t-p-value t df-residual)
                                       js/Number.NaN)}))
                             (range (count columns))))
     :fitted (vec (map (fn [i] (aget fitted i)) (range n)))
     :residuals (vec (map (fn [i] (aget residuals i)) (range n)))
     :rows rows
     :n n
     :n-omitted (- (data/nrow ds) n)
     :df-residual df-residual
     :sigma (js/Math.sqrt variance)
     :r-squared r-squared
     :adj-r-squared (- 1 (* (- 1 r-squared) (/ (- n df-intercept) df-residual)))
     :f (when (and (pos? df-model) (pos? df-residual))
          (let [value (/ (/ mss df-model) variance)]
            {:value value
             :df1 df-model
             :df2 df-residual
             :p (special/f-p-value value df-model df-residual)}))}))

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
