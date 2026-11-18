(ns puzzles.y2024m08 (:require [puzzles.recent-helpers :as h]))

(def info {:id "2024-08-tree-edge-triage" :category "probability" :description "Critical edge probability for a nonzero infinite-tree winning fixed point."})

(defn q-of-a [a] (/ 1 (* a (+ 1 (js/Math.sqrt (- 1 a))))))

(defn solve []
  (let [a (/ 8 9) q (/ 27 32) p (js/Math.pow q (/ 1 3))
        numerical (h/minimum q-of-a 0.000001 1)]
    {:status :solved :answer p :a a :q q
     :checks {:numeric-a numerical :fixed-point (- (* q a a (- 2 (* q a a))) a) :tangency (h/derivative q-of-a a)}
     :precision "double; positive fixed point tangency"}))
