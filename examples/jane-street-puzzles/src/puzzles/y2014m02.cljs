(ns puzzles.y2014m02
  (:require [puzzles.solver :as z]))

(def info {:id "2014-02-hooks" :category "constraint" :description "Solve the fixed nine hooks with row sums, column sums and exact hook multiplicities."})

(def row-sums [26 42 11 22 42 36 29 32 45])
(def column-sums [31 19 45 16 5 47 28 49 45])

(defn hook [i j] (inc (max i j)))

(defn configure [ctx instance grid]
  (doseq [i (range 9) j (range 9)]
    (let [x (get-in grid [i j])]
      (z/assert instance (into-array [(z/or ctx (into-array [(z/eq x 0) (z/eq x (hook i j))]))]))))
  (doseq [[line target] (map vector (concat grid (apply mapv vector grid)) (concat row-sums column-sums))]
    (z/assert instance (into-array [(z/eq (z/sum ctx (into-array line)) target)])))
  (doseq [k (range 1 10)]
    (let [occupied (for [i (range 9) j (range 9) :when (= k (hook i j))]
                     (z/eq (get-in grid [i j]) k))]
      (z/assert instance (into-array [(z/eq (z/count ctx (into-array occupied)) k)])))))

(defn solve-grid [ctx]
  (let [instance (z/solver ctx)
        cells (mapv (fn [i] (mapv #(z/integer ctx (str "hook_" i "_" %)) (range 9))) (range 9))]
    (configure ctx instance cells)
    (.then (z/check instance)
           (fn [model]
             (let [grid (mapv (fn [row] (mapv #(z/value model %) row)) cells)
                   shaded (for [i (range 9) j (range 9) :when (even? (+ i j))] (get-in grid [i j]))]
               {:status :solved :answer (reduce + 0 shaded) :grid grid
                :method "Z3 fixed hooks; no additional connectivity or 2 by 2 rule"})))))

(defn solve [] (.then (z/context) solve-grid))
