(ns puzzles.y2016m05
  (:require [puzzles.early-csp :as e]))
(def info {:id "2016-05-hooks-2" :category :constraint-satisfaction :description "Nested hooks with line sums and a maximum transversal product."})
(def row-labels [45 44 4 48 7 14 47 43 33])
(def col-labels [36 5 47 35 17 30 21 49 45])
(defn solve []
  (let [state (e/search-sum-hooks row-labels col-labels)]
    (when-not state (throw (js/Error. "No hooks grid satisfies the line sums")))
    (let [board (e/rows 9 (:cells state))]
      {:status :solved :grid board :answer (e/assignment-product board)
       :orientations (:orientations state) :method :exhaustive-hook-peeling})))
