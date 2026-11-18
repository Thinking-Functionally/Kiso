(ns puzzles.y2019m09
  (:require [puzzles.solver :as z] [puzzles.early-csp :as e]))
(def info {:id "2019-09-block-party-3" :category :constraint-satisfaction :description "Region permutations and axial nearest-equal distances."})
(def regions [[0 2 2 2 3 4 5 6 7] [0 1 2 3 3 3 5 7 7] [0 2 2 2 3 3 5 7 7]
              [0 0 2 8 3 9 9 7 7] [10 0 11 8 12 9 13 14 14] [10 10 11 11 12 9 13 14 14]
              [10 15 16 16 12 17 17 14 14] [15 15 15 16 16 16 18 19 19] [15 16 16 16 18 18 18 18 19]])
(def clues [[0 0 0 0 0 0 0 0 0] [0 0 0 0 0 0 0 1 0] [0 3 0 0 0 0 0 0 0]
            [0 0 0 0 0 0 0 0 2] [0 0 0 0 1 0 0 0 0] [2 0 0 0 0 0 0 0 0]
            [0 0 0 0 0 0 0 4 0] [0 2 0 0 0 0 0 0 0] [0 0 0 0 0 0 0 0 0]])
(defn solve []
  (.then (z/context)
         (fn [ctx]
           (let [{:keys [solver cells]} (e/block-model ctx regions clues)]
             (.then (z/check solver) (fn [m] (e/result m cells 9 (fn [g] (e/block-answer regions g)))))))))
