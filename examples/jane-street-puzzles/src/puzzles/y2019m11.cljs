(ns puzzles.y2019m11 (:require [puzzles.hook-family :as f]))

(def info {:id "2019-11-hooks-6" :category "constraint" :description "Hook grid constrained by gcds and products of decimal runs seen from four sides."})

(def red [[9 0 6 5 0 0 0 0 0] [0 1 0 0 1 0 8 0 0]
          [0 1 0 9 0 1 0 8 0] [0 0 1 0 2 0 1 0 8]])
(def black [[0 0 0 0 343 0 2304 0 0] [0 0 0 225 0 0 0 0 9801]
            [0 0 0 0 0 0 36 0 0] [0 74088 0 0 0 0 0 0 0]])

(defn line-specs [axis k]
  (vec (for [[kind clues] [[1 red] [2 black]] reverse? [false true]
             :let [side (+ axis (if reverse? 2 0))
                   index (if reverse? (- 8 k) k) target (get-in clues [side index])]
             :when (pos? target)] [kind target reverse?])))

(defn solve []
  (f/scored-hooks (mapv (fn [axis] (mapv (fn [k] (line-specs axis k)) (range 9))) [0 1]) true))
