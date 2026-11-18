(ns puzzles.y2024m02 (:require [puzzles.recent-helpers :as h]))

(def info {:id "2024-02-some-off-squares" :category "probability" :description "A circle determined by two uniform square points."})

(defn solve []
  (let [answer (- 1 (/ js/Math.PI 6))
        inside (h/integral (fn [x] (* 2 js/Math.PI x (h/square (- 1 x)))) 0 1 400)]
    {:status :solved :answer answer :checks {:integral inside :residual (js/Math.abs (- answer (- 1 inside)))} :precision "IEEE-754; Simpson integrates the cubic exactly"}))
