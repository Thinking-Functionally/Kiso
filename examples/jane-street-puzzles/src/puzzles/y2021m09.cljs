(ns puzzles.y2021m09
  (:require [puzzles.hook-family :as f] [puzzles.solver :as z] [puzzles.recent-helpers :as h]))

(def info {:id "2021-09-knight-moves-4" :category "constraint" :description "A fifty-step knight path with seventeen equal-sum regions."})

(def regions
  [[0 0 0 0 0 0 0 0 0 0] [0 0 0 1 0 0 0 0 2 0] [0 0 0 1 0 0 0 0 2 0]
   [0 0 1 1 1 1 3 2 2 2] [5 0 1 0 0 4 3 3 3 3] [5 0 0 0 4 4 4 10 10 3]
   [5 6 6 7 4 9 9 10 10 11] [5 12 6 7 7 8 8 8 10 11]
   [5 12 13 7 16 16 16 15 15 11] [12 12 13 14 14 14 14 14 15 11]])

(def givens
  [[12 0 0 0 0 0 0 0 0 0] [0 0 0 0 0 0 5 0 23 0] [0 0 0 0 0 0 8 0 0 0]
   [0 0 0 14 0 0 0 0 0 0] [0 0 0 0 0 0 0 0 0 0] [0 2 0 0 0 0 0 0 0 0]
   [0 0 0 0 20 0 0 0 0 0] [0 0 0 0 33 0 0 0 0 0] [0 0 0 0 0 0 0 0 0 0]
   [0 0 0 0 0 0 0 0 0 28]])

(defn candidate-lengths []
  (vec (for [n (range 1 101) :let [s (/ (* n (inc n)) 2) r (/ s 17)]
             :when (and (zero? (mod s 17)) (>= r 51) (<= r (- (* 2 n) 3))
                        (or (odd? r) (<= r n)))] n)))

(defn solve-context [ctx]
  (let [steps (first (candidate-lengths)) p (f/boolean-knight ctx 10 steps givens) s (:solver p) xs (:cells p)]
    (f/givens s xs givens)
    (f/region-sums ctx s xs regions (/ (* steps (inc steps)) 34))
    (.then (z/check s)
           (fn [model]
             (let [grid (h/model-grid model xs 10)]
               {:status :solved :answer (h/sum (map (fn [row] (h/square (apply max row))) grid))
                :grid grid :steps steps :region-sum 75 :checks {:candidate-lengths (candidate-lengths)}})))))

(defn solve [] (.then (z/context) solve-context))
