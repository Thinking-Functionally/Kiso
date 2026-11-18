(ns puzzles.y2018m06
  (:require [puzzles.solver :as z] [puzzles.early-csp :as e]))
(def info {:id "2018-06-twenty-four-seven" :category :constraint-satisfaction :description "Connected 7 by 7 number placement with row and column totals."})
(def clues [[0 4 0 0 0 0 0] [0 0 6 3 0 0 6] [0 0 0 0 0 5 5] [0 0 0 4 0 0 0]
            [4 7 0 0 0 0 0] [2 0 0 7 4 0 0] [0 0 0 0 0 1 0]])
(defn solve []
  (.then (z/context)
         (fn [ctx]
           (let [s (z/solver ctx 120000) xs (e/vars ctx "x" 49)]
             (e/bounded s xs 0 7) (e/givens s xs clues) (e/multiplicities ctx s xs 7)
             (doseq [line (concat (e/rows 7 xs) (e/columns 7 xs))]
               (e/put s [(z/eq (e/sum ctx line) 20) (e/exactly ctx (mapv (fn [x] (z/ne x 0)) line) 4)]))
             (e/no-squares ctx s 7 xs) (e/connected ctx s 7 xs)
             (.then (z/check s) (fn [m] (e/result m xs 7 e/area-product)))))))
