(ns puzzles.y2016m03
  (:require [puzzles.solver :as z] [puzzles.early-csp :as e]))
(def info {:id "2016-03-knight-moves" :category :constraint-satisfaction :description "Rotationally symmetric occupied squares and a 28-step knight path."})
(def row-labels [10 34 108 67 63 84 24 16])
(def col-labels [7 14 72 66 102 90 42 13])
(def givens [[19 11] [29 14] [34 8] [44 15]])
(defn answer [board]
  (apply max (map (fn [line] (reduce * 1 (remove zero? line)))
                  (concat board (e/columns 8 (vec (mapcat identity board)))))))
(defn solve []
  (.then (z/context)
         (fn [ctx]
           (let [s (z/solver ctx 120000) xs (e/vars ctx "x" 64)]
             (e/temporal-knight ctx s 8 xs 28 givens nil)
             (doseq [[i v] givens] (e/put s [(z/eq (nth xs i) v)]))
             (doseq [[line label] (map vector (concat (e/rows 8 xs) (e/columns 8 xs)) (concat row-labels col-labels))]
               (e/put s [(z/eq (e/sum ctx line) label)]))
             (doseq [i (range 8) j (range 8)]
               (e/put s [(z/implies ctx (z/ne (nth xs (+ (* i 8) j)) 0)
                                    (z/ne (nth xs (+ (* j 8) (- 7 i))) 0))]))
             (.then (z/check s) (fn [m] (e/result m xs 8 answer)))))))
