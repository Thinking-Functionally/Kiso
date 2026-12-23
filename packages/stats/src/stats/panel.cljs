(ns stats.panel
  (:require [stats.data :as data]))

(defn- fail [message]
  (throw (ex-info message {})))

(defn- validated-keys [ds entity-column time-column]
  (let [entities (data/column ds entity-column)
        times (data/column ds time-column)]
    (when (some nil? entities)
      (fail "entity IDs must not contain NA"))
    (when (some nil? times)
      (fail "time IDs must not contain NA"))
    [entities times]))

(defn panel-order
  "Original row indices sorted by entity, then time. Duplicate entity/time keys
  are rejected."
  [ds entity-column time-column]
  (let [[entities times] (validated-keys ds entity-column time-column)
        rows (sort-by (fn [i] [(nth entities i) (nth times i)])
                      (range (data/nrow ds)))]
    (loop [remaining rows
           seen #{}]
      (when (seq remaining)
        (let [i (first remaining)
              key [(nth entities i) (nth times i)]]
          (when (contains? seen key)
            (fail (str "duplicate panel key " key)))
          (recur (rest remaining) (conj seen key)))))
    (vec rows)))

(defn panel-groups
  "[entity row-indices] pairs in sorted entity/time order."
  [ds entity-column time-column]
  (let [entities (first (validated-keys ds entity-column time-column))
        rows (panel-order ds entity-column time-column)]
    (mapv (fn [[entity group-rows]] [entity (vec group-rows)])
          (sort-by first (vec (group-by (fn [i] (nth entities i)) rows))))))

(defn balanced-panel?
  "True when each entity has the same set of time values."
  [ds entity-column time-column]
  (let [times (second (validated-keys ds entity-column time-column))
        groups (panel-groups ds entity-column time-column)
        time-sets (mapv (fn [[_ rows]] (set (map (fn [i] (nth times i)) rows)))
                        groups)]
    (or (empty? time-sets)
        (every? (fn [times-for-entity] (= (first time-sets) times-for-entity))
                (rest time-sets)))))

(defn- finite-value [value column-name]
  (when (and (some? value)
             (not (and (number? value) (js/Number.isFinite value))))
    (fail (str (data/label column-name) " must contain finite numeric values or NA")))
  value)

(defn within
  "Entity demeaning in original row order. Missing values are omitted from the
  entity mean and remain nil in the result."
  [ds value-column entity-column]
  (let [entities (data/column ds entity-column)
        _ (when (some nil? entities)
            (fail "entity IDs must not contain NA"))
        values (data/column ds value-column)
        complete (map finite-value values (repeat (data/label value-column)))
        grouped (group-by (fn [i] (nth entities i)) (range (data/nrow ds)))
        means (reduce (fn [out [entity rows]]
                        (let [xs (filterv some? (mapv (fn [i] (nth complete i)) rows))]
                          (assoc out entity (if (empty? xs) nil (/ (reduce + 0 xs) (count xs))))))
                      {} grouped)]
    (mapv (fn [i]
            (let [value (nth complete i)
                  mean (get means (nth entities i))]
              (if (or (nil? value) (nil? mean)) nil (- value mean))))
          (range (data/nrow ds)))))

(defn first-difference
  "x[t] - x[t-1] within each entity, evaluated in time order but returned in
  original row order. The first or incomplete observation for an entity is nil."
  [ds value-column entity-column time-column]
  (let [values (data/column ds value-column)
        complete (mapv finite-value values (repeat (data/label value-column)))
        output (vec (repeat (data/nrow ds) nil))]
    (reduce (fn [out [_ rows]]
              (loop [remaining rows
                     previous nil
                     result out]
                (if (empty? remaining)
                  result
                  (let [i (first remaining)
                        current (nth complete i)
                        difference (if (and (some? previous) (some? current))
                                     (- current previous)
                                     nil)]
                    (recur (rest remaining) current (assoc result i difference))))))
            output
            (panel-groups ds entity-column time-column))))
