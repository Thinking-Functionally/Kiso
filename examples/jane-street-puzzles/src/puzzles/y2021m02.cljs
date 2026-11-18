(ns puzzles.y2021m02
  (:require [puzzles.hook-family :as f] [puzzles.solver :as z] [puzzles.recent-helpers :as h]))

(def info {:id "2021-02-hooks-7" :category "constraint" :description "Descending hooks with nineteen equal-sum regions."})

(def regions
  [[0 0 0 0 1 2 2 3 3] [0 0 6 0 1 2 3 3 4] [5 0 6 0 0 4 4 4 4]
   [5 5 6 6 0 4 8 9 9] [7 7 6 16 0 4 8 9 10] [18 7 16 16 15 8 8 10 10]
   [18 18 16 15 15 15 8 11 11] [17 17 16 15 14 13 13 12 12] [17 17 16 15 14 13 13 12 12]])

(defn solve-context [ctx]
  (let [p (f/hooks ctx true) s (:solver p) xs (:cells p)]
    (h/constrain s [(z/eq (nth xs 22) 4) (z/eq (nth xs 58) 5)])
    (f/region-sums ctx s xs regions 15)
    (f/finish-hooks ctx p)))

(defn solve [] (.then (z/context) solve-context))
