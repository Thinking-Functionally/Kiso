(ns puzzles.y2019m06
  (:require [puzzles.hook-family :as f] [puzzles.solver :as z] [puzzles.recent-helpers :as h]))

(def info {:id "2019-06-hooks-5" :category "constraint" :description "Descending digit hooks and sums of the first contiguous block seen."})

(def clues [[25 0 0 0 10 0 0 0 27] [41 8 0 0 14 0 15 0 0]
            [0 0 25 0 15 0 26 0 0] [0 9 0 17 0 15 0 35 0]])

(defn block-case [ctx line clue a b]
  (h/all ctx (concat (map (fn [x] (z/eq x 0)) (take a line))
                     (map (fn [x] (z/gt x 0)) (subvec line a b))
                     [(z/eq (h/zsum ctx (subvec line a b)) clue)]
                     (when (< b 9) [(z/eq (nth line b) 0)]))))

(defn solve-context [ctx]
  (let [p (f/hooks ctx true) s (:solver p) xs (:cells p)]
    (doseq [side (range 4) k (range 9) :let [clue (get-in clues [side k])] :when (pos? clue)]
      (let [line (f/values-at xs (f/lines 9 (mod (+ side 2) 4) k))]
        (h/constrain s [(h/any ctx (for [b (range 1 10) a (range b)] (block-case ctx line clue a b)))])))
    (f/finish-hooks ctx p)))

(defn solve [] (.then (z/context) solve-context))
