(ns puzzles.y2022m06
  (:require [puzzles.hook-family :as f] [puzzles.solver :as z] [puzzles.recent-helpers :as h]))

(def info {:id "2022-06-block-party-4" :category "constraint" :description "Region permutations with exact nearest-equal taxicab distances."})

(def givens
  [[0 3 0 0 0 7 0 0 0 0] [0 0 0 4 0 0 0 0 0 0] [0 0 0 0 0 0 0 0 2 0]
   [0 0 0 1 0 0 0 0 0 0] [6 0 1 0 0 0 0 0 0 0] [0 0 0 0 0 0 0 3 0 6]
   [0 0 0 0 0 0 2 0 0 0] [0 2 0 0 0 0 0 0 0 0] [0 0 0 0 0 0 6 0 0 0]
   [0 0 0 0 5 0 0 0 2 0]])

(def regions
  [[0 1 1 1 2 2 2 2 2 2] [0 0 1 1 1 2 3 3 2 2] [0 0 4 4 5 5 6 3 7 7]
   [0 0 8 4 9 6 6 6 7 7] [0 8 8 9 9 10 11 6 6 7] [0 12 8 13 14 10 15 15 7 7]
   [0 16 17 13 13 13 15 20 20 20] [16 16 17 18 13 19 22 21 21 22]
   [16 16 16 18 18 22 22 21 21 22] [16 16 16 16 18 18 22 22 22 22]])

(defn distance [i j]
  (+ (js/Math.abs (- (quot i 10) (quot j 10))) (js/Math.abs (- (mod i 10) (mod j 10)))))

(defn add-nearest [ctx s xs i size]
  (doseq [k (range 1 (inc size))]
    (let [close (filter (fn [j] (< 0 (distance i j) k)) (range 100))
          edge (filter (fn [j] (= k (distance i j))) (range 100))
          conditions (concat (map (fn [j] (z/ne (nth xs j) k)) close)
                             [(h/any ctx (map (fn [j] (z/eq (nth xs j) k)) edge))])]
      (h/constrain s [(z/implies ctx (z/eq (nth xs i) k) (h/all ctx conditions))]))))

(defn solve-context [ctx]
  (let [s (z/solver ctx 180000) xs (h/variables ctx "x" 100)
        flat (vec (mapcat identity regions)) sizes (frequencies flat)]
    (f/givens s xs givens)
    (doseq [r (range 23)]
      (let [cells (keep-indexed (fn [i v] (when (= r v) (nth xs i))) flat)]
        (h/bounds s cells 1 (get sizes r))
        (h/constrain s [(z/distinct ctx (into-array (vec cells)))])))
    (doseq [i (range 100)] (add-nearest ctx s xs i (get sizes (nth flat i))))
    (.then (z/check s)
           (fn [model]
             (let [grid (h/model-grid model xs 10)]
               {:status :solved :answer (h/sum (map h/product grid)) :grid grid})))))

(defn solve [] (.then (z/context) solve-context))
