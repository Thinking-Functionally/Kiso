(ns puzzles.y2018m08 (:require [puzzles.hook-family :as f]))

(def info {:id "2018-08-hooks-4" :category "constraint" :description "Nested hooks with row and column sums of contiguous-run products."})

(def rows [810 585 415 92 67 136 8 225 567])
(def cols [28 552 64 15 86 1304 170 81 810])

(defn solve []
  (f/scored-hooks (mapv (fn [clues] (mapv (fn [target] [[0 target false]]) clues)) [rows cols]) false))
