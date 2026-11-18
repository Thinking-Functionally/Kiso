(ns puzzles.y2022m01
  (:require [puzzles.hook-family :as f] [puzzles.solver :as z] [puzzles.recent-helpers :as h]))

(def info {:id "2022-01-hooks-8" :category "constraint" :description "Permuted hook digits and nineteen regions of equal sum."})

(def regions
  [[1 0 0 0 2 3 3 4 4] [1 0 5 5 2 14 3 4 7] [1 8 8 5 5 14 14 7 7]
   [1 8 9 9 5 14 10 11 11] [1 9 9 12 12 12 10 13 13] [1 6 9 9 9 12 10 10 13]
   [1 6 6 15 16 12 17 17 18] [1 1 15 15 16 12 17 17 18] [1 15 15 16 16 12 12 18 18]])

(defn solve-context [ctx]
  (let [p (f/hooks ctx false) s (:solver p)]
    (h/constrain s [(z/eq (nth (:cells p) 2) 8)])
    (f/region-sums ctx s (:cells p) regions 15)
    (f/finish-hooks ctx p)))

(defn solve [] (.then (z/context) solve-context))
