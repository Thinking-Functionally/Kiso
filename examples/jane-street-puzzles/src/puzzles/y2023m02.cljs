(ns puzzles.y2023m02
  (:require [puzzles.hook-family :as f] [puzzles.solver :as z] [puzzles.recent-helpers :as h]))

(def info {:id "2023-02-twenty-four-seven-four-in-one" :category "constraint" :description "Four overlapping 7-by-7 boards with visibility and line-sum clues."})

(def givens
  [[0 0 0 0 0 0 0 0 0 0 0 0] [0 0 0 1 0 0 0 0 0 6 5 0]
   [0 0 0 0 0 3 0 0 0 0 6 0] [0 4 0 0 0 0 0 0 7 0 0 0]
   [0 0 0 0 2 0 0 0 0 0 0 7] [0 0 6 0 0 0 0 0 3 7 0 0]
   [0 0 0 0 0 0 0 0 0 0 0 0] [0 0 0 0 0 0 0 0 0 0 0 0]
   [0 0 0 7 0 5 0 0 0 0 0 0] [0 5 0 0 0 7 0 0 0 0 0 0]
   [0 6 7 0 0 0 0 0 0 0 0 0] [0 0 0 0 6 0 0 0 0 0 0 0]])

(def blue
  [[5 7 7 33 29 2 40 28 0 0 36 0] [6 0 0 4 0 0 0 0 0 0 0 5]
   [4 0 0 1 0 0 0 0 0 0 0 7] [6 36 30 34 27 3 40 27 0 0 7 0]])

(defn solve-context [ctx]
  (let [s (z/solver ctx 180000) xs (h/variables ctx "x" 144)]
    (h/bounds s xs 0 7)
    (f/givens s xs givens)
    (doseq [a [0 5] b [0 5]] (f/twenty-rules ctx s xs 12 a b))
    (f/no-squares ctx s xs 12)
    (f/views ctx s xs 12 blue)
    (.then (f/connected-model ctx s xs 12) (fn [model] (f/grid-result model xs 12)))))

(defn solve [] (.then (z/context) solve-context))
