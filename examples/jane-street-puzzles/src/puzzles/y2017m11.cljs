(ns puzzles.y2017m11
  (:require [puzzles.solver :as z] [puzzles.early-csp :as e]))
(def info {:id "2017-11-block-party" :category :constraint-satisfaction :description "Region permutations with nearest equal digits."})
(def regions [[0 0 22 2 2 3 3 3 4] [0 0 2 2 6 7 3 3 4] [0 5 6 6 6 7 7 4 4]
              [9 5 6 21 6 12 7 10 10] [9 9 13 13 14 14 16 17 17] [9 9 14 14 14 15 16 18 17]
              [19 9 23 23 20 20 18 18 18] [19 8 8 11 11 20 20 1 18] [19 11 11 11 11 1 1 1 18]])
(def clues [[0 0 0 0 0 0 0 0 0] [0 0 0 0 2 0 0 0 0] [0 0 0 0 0 0 0 0 0]
            [0 0 0 0 0 0 0 0 0] [0 4 0 0 0 0 0 1 0] [0 0 0 0 0 0 0 0 0]
            [0 0 0 0 0 0 0 0 0] [0 0 0 0 1 0 0 0 0] [0 0 0 0 0 0 0 0 0]])
(defn solve []
  (.then (z/context)
         (fn [ctx]
           (let [{:keys [solver cells]} (e/block-model ctx regions clues)]
             (.then (z/check solver) (fn [m] (e/result m cells 9 (fn [g] (e/block-answer regions g)))))))))
