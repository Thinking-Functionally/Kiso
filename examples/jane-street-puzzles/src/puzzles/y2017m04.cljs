(ns puzzles.y2017m04
  (:require [puzzles.solver :as z] [puzzles.early-csp :as e]))
(def info {:id "2017-04-knight-moves-2" :category :constraint-satisfaction :description "Region-crossing knight tour with uniform row, column and region occupancy."})
(def regions [[0 0 0 0 1 1 1 1 1 1] [0 2 2 0 1 1 1 1 1 3] [0 2 4 4 4 4 4 3 3 3]
              [0 2 2 4 4 4 4 4 5 3] [6 2 2 2 2 2 4 7 5 5] [6 6 8 2 10 7 7 7 5 5]
              [6 8 8 9 10 10 10 7 7 7] [6 8 9 9 10 11 10 7 10 10]
              [6 8 8 9 11 11 10 10 10 10] [6 9 9 9 9 11 11 10 10 10]])
(def givens [[0 1] [6 43] [19 13] [21 4] [29 40] [32 46] [35 7] [45 16] [49 10]
             [54 28] [58 34] [59 31] [60 49] [73 19] [82 25] [88 37] [92 22]])
(defn solve []
  (.then (z/context)
         (fn [ctx]
           (let [s (z/solver ctx 120000) xs (e/vars ctx "x" 100)]
             (e/temporal-knight ctx s 10 xs 60 givens (vec (mapcat identity regions)))
             (doseq [[i v] givens] (e/put s [(z/eq (nth xs i) v)]))
             (doseq [line (concat (e/rows 10 xs) (e/columns 10 xs))]
               (e/put s [(e/exactly ctx (mapv (fn [x] (z/ne x 0)) line) 6)]))
             (doseq [r (range 12)]
               (e/put s [(e/exactly ctx (mapv (fn [i] (z/ne (nth xs i) 0)) (e/region-cells regions r)) 5)]))
             (.then (z/check s) (fn [m] (e/result m xs 10 e/area-product)))))))
