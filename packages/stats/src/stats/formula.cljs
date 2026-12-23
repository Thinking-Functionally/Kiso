(ns stats.formula
  (:require [stats.data :as data]))

(def term-pattern #"[^\s+~]+")

(defn- fail [message]
  (throw (ex-info message {})))

(defn parse-formula
  "Parse an additive formula such as \"y ~ 0 + x + group\"."
  [text]
  (let [sides (.split text "~")
        _ (when (not= (.-length sides) 2)
            (fail (str "unsupported formula: " text)))
        response (.trim (aget sides 0))
        rhs (.replace (aget sides 1) #"-\s*1\s*$" "+ 0")
        tokens (mapv (fn [token] (.trim token))
                     (.split rhs "+"))]
    (doseq [token (cons response tokens)]
      (when-not (re-matches term-pattern token)
        (fail (str "unsupported formula term: " token))))
    {:response (keyword nil response)
     :terms (mapv (fn [token] (keyword nil token))
                  (remove (fn [token] (or (= token "0") (= token "1"))) tokens))
     :intercept (not (some (fn [token] (= token "0")) tokens))}))

(defn normalize-formula
  "Normalize a string or map formula."
  [formula]
  (if (string? formula)
    (parse-formula formula)
    {:response (keyword (:response formula))
     :terms (mapv keyword (:terms formula))
     :intercept (not (false? (:intercept formula)))}))

(defn- finite-array [values column-name]
  (let [out (js/Float64Array. (count values))]
    (dotimes [i (count values)]
      (let [v (nth values i)]
        (when-not (js/Number.isFinite v)
          (fail (str (data/label column-name) " has a value that is not finite")))
        (aset out i v)))
    out))

(defn- indicator [values level]
  (let [out (js/Float64Array. (count values))]
    (dotimes [i (count values)]
      (aset out i (if (= (nth values i) level) 1 0)))
    out))

(defn- term-columns [values column-name full?]
  (if (every? number? values)
    [{:label (data/label column-name)
      :column column-name
      :kind :numeric
      :values (finite-array values column-name)}]
    (let [levels (vec (sort (distinct values)))]
      (when (< (count levels) 2)
        (fail (str (data/label column-name) " needs at least 2 levels")))
      (mapv (fn [level]
              {:label (str (data/label column-name) level)
               :column column-name
               :kind :factor
               :level level
               :levels levels
               :values (indicator values level)})
            (if full? levels (rest levels))))))

(defn- complete-rows [pairs]
  (let [n (count (second (first pairs)))]
    (filterv (fn [i] (every? (fn [[_ values]] (some? (nth values i))) pairs))
             (range n))))

(defn- values-at [values rows]
  (mapv (fn [i] (nth values i)) rows))

(defn- design-columns [values-of terms intercept n]
  (loop [remaining terms
         full? (not intercept)
         columns (if intercept
                   [{:label "(Intercept)"
                     :kind :intercept
                     :values (.fill (js/Float64Array. n) 1)}]
                   [])]
    (if (empty? remaining)
      columns
      (let [term (first remaining)
            values (values-of term)]
        (recur (rest remaining)
               (and full? (every? number? values))
               (into columns (term-columns values term full?)))))))

(defn prediction-rows
  "Evaluate a fitted design plan against new data. Missing predictors produce
  nil in that row; unknown factor levels are errors."
  [ds design]
  (let [values (reduce (fn [out plan]
                         (if-let [column (:column plan)]
                           (assoc out column (data/column ds column))
                           out))
                       {} design)]
    (mapv (fn [i]
            (mapv (fn [plan]
                    (case (:kind plan)
                      :intercept 1
                      :numeric (let [v (nth (get values (:column plan)) i)]
                                 (cond
                                   (nil? v) nil
                                   (js/Number.isFinite v) v
                                   :else (fail (str (data/label (:column plan))
                                                    " has a value that is not finite"))))
                      :factor (let [v (nth (get values (:column plan)) i)]
                                (cond
                                  (nil? v) nil
                                  (not (some (fn [level] (= level v)) (:levels plan)))
                                  (fail (str "unknown factor level " v " for "
                                             (data/label (:column plan))))
                                  :else (if (= v (:level plan)) 1 0)))))
                  design))
          (range (data/nrow ds)))))

(defn model-matrix
  "Build a complete-case matrix from a dataset and additive formula. Options
  may name a non-negative numeric `:weights` column."
  ([ds formula] (model-matrix ds formula {}))
  ([ds formula options]
   (let [{:keys [response terms intercept]} (normalize-formula formula)
         weight-column (when (some? (:weights options))
                         (keyword (:weights options)))
         used-columns (vec (concat (cons response terms)
                                   (when weight-column [weight-column])))
         pairs (mapv (fn [column-name] [column-name (data/column ds column-name)])
                     used-columns)
         rows (complete-rows pairs)
         values-of (fn [column-name]
                     (values-at (data/column ds column-name) rows))
         response-values (values-of response)
         n (count rows)
         _ (when (zero? n)
             (fail "no complete rows"))
         _ (when-not (every? number? response-values)
             (fail (str "response " (data/label response) " must be numeric")))
         weights (if weight-column
                   (finite-array (values-of weight-column) weight-column)
                   (.fill (js/Float64Array. n) 1))
         _ (dotimes [i n]
             (when (neg? (aget weights i))
               (fail "weights must be non-negative")))
         columns (design-columns values-of terms intercept n)]
     {:response response
      :terms terms
      :intercept intercept
      :columns (mapv :label columns)
      :x (mapv :values columns)
      :design (mapv (fn [column] (dissoc column :values)) columns)
      :y (finite-array response-values response)
      :weights weights
      :weighted? (some? weight-column)
      :rows rows
      :n-omitted (- (data/nrow ds) n)})))
