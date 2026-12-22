(ns stats.data)

;; A dataset is {:names [kw ...] :columns {kw [value ...]}}. nil means NA,
;; which is distinct from NaN.

(defn- fail [message]
  (throw (ex-info message {})))

(defn label
  "Display text for a column name, including any namespace (:km/h is \"km/h\")."
  [column-name]
  (subs (str column-name) 1))

(defn dataset
  "Build a dataset from [name values] pairs, keeping their order."
  [pairs]
  (let [names (mapv first pairs)
        columns (into {} (map (fn [pair] [(first pair) (vec (second pair))]) pairs))]
    (when (not= (count names) (count columns))
      (fail "duplicate column names"))
    (when (> (count (distinct (map count (vals columns)))) 1)
      (fail "columns differ in length"))
    {:names names :columns columns}))

(defn column [ds column-name]
  (if (contains? (:columns ds) column-name)
    (get (:columns ds) column-name)
    (fail (str "no column " column-name))))

(defn ncol [ds]
  (count (:names ds)))

(defn nrow [ds]
  (if (zero? (ncol ds))
    0
    (count (column ds (first (:names ds))))))

;; ---- CSV ----

(defn- csv-rows
  "Split CSV text into rows of string cells."
  [text]
  (let [n (.-length text)]
    (loop [i 0
           cell ""
           row []
           rows []
           quoted? false]
      (if (>= i n)
        (cond
          quoted? (fail "unterminated quote")
          (and (= cell "") (empty? row)) rows
          :else (conj rows (conj row cell)))
        (let [ch (.charAt text i)]
          (cond
            quoted?
            (cond
              (not= ch "\"") (recur (inc i) (str cell ch) row rows true)
              (= (.charAt text (inc i)) "\"") (recur (+ i 2) (str cell "\"") row rows true)
              :else (recur (inc i) cell row rows false))

            (and (= ch "\"") (= cell "")) (recur (inc i) cell row rows true)
            (= ch ",") (recur (inc i) "" (conj row cell) rows false)
            (= ch "\n") (recur (inc i) "" [] (conj rows (conj row cell)) false)
            (and (= ch "\r") (= (.charAt text (inc i)) "\n")) (recur (inc i) cell row rows false)
            :else (recur (inc i) (str cell ch) row rows false)))))))

(def number-pattern #"[+-]?(\d+(\.\d*)?|\.\d+)([eE][+-]?\d+)?|NaN|[+-]?Inf")

(defn- parse-number [s]
  (case s
    "Inf" js/Number.POSITIVE_INFINITY
    "+Inf" js/Number.POSITIVE_INFINITY
    "-Inf" js/Number.NEGATIVE_INFINITY
    (js/Number s)))

(defn- infer-column
  "Numbers if every non-NA cell is one, otherwise strings."
  [cells]
  (let [values (mapv (fn [s] (if (or (= s "") (= s "NA")) nil s)) cells)]
    (if (every? (fn [s] (or (nil? s) (some? (re-matches number-pattern s)))) values)
      (mapv (fn [s] (if (nil? s) nil (parse-number s))) values)
      values)))

(defn read-csv
  "Read a dataset from CSV text with a header row. Empty cells and NA are NA."
  [text]
  (let [rows (csv-rows text)
        header (first rows)
        body (vec (rest rows))
        width (count header)]
    (dotimes [i (count body)]
      (when (not= (count (nth body i)) width)
        (fail (str "row " (+ i 2) " has " (count (nth body i)) " cells, expected " width))))
    (dataset (mapv (fn [j]
                     [(keyword nil (nth header j))
                      (infer-column (mapv (fn [row] (nth row j)) body))])
                   (range width)))))

;; ---- summaries ----

(defn- sorted-numbers [values]
  (let [out (js/Array.)]
    (doseq [v values]
      (.push out v))
    (.sort (js/Float64Array. out))))

(defn- quantile-sorted
  "R's default (type 7) quantile of a sorted array."
  [xs p]
  (let [h (* p (dec (.-length xs)))
        low (js/Math.floor h)
        fraction (- h low)]
    (if (zero? fraction)
      (aget xs low)
      (+ (aget xs low) (* fraction (- (aget xs (inc low)) (aget xs low)))))))

(defn- numeric-summary [values]
  (cond
    (empty? values) {}
    (some js/Number.isNaN values)
    (into {} (map (fn [k] [k js/Number.NaN]) [:min :q1 :median :mean :q3 :max]))
    :else
    (let [xs (sorted-numbers values)]
      {:min (quantile-sorted xs 0)
       :q1 (quantile-sorted xs 0.25)
       :median (quantile-sorted xs 0.5)
       :mean (/ (reduce + 0 values) (count values))
       :q3 (quantile-sorted xs 0.75)
       :max (quantile-sorted xs 1)})))

(defn- column-summary [column-name values]
  (let [present (filterv some? values)
        base {:name column-name
              :n (count present)
              :na (- (count values) (count present))}]
    (if (every? number? present)
      (merge base {:type :numeric} (numeric-summary present))
      (assoc base :type :categorical :counts (frequencies present)))))

(defn summary
  "Per-column summaries, in column order."
  [ds]
  (mapv (fn [column-name] (column-summary column-name (column ds column-name)))
        (:names ds)))
