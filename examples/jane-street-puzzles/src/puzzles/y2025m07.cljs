(ns puzzles.y2025m07 (:require [puzzles.recent-helpers :as h]))

(def info {:id "2025-07-robot-road-trip" :category "optimization" :description "Minimize encounter-weighted highway passing losses."})

(defn kernel [u cap] (- (/ (- cap u) u) (js/Math.log (/ cap u))))

(defn loss [a]
  (+ (h/integral (fn [u] (* u u (kernel u a))) 1 a 160)
     (h/integral (fn [u] (* (h/square (- u a)) (kernel u 2))) a 2 160)))

(defn loss-derivative [a]
  (- (h/integral (fn [u] (- u (/ (* u u) a))) 1 a 160)
     (h/integral (fn [u] (* 2 (- u a) (kernel u 2))) a 2 160)))

(defn solve []
  (let [a (h/bisect loss-derivative 1 2)]
    {:status :solved :answer a :loss (loss a) :checks {:stationary (loss-derivative a) :finite-difference (h/derivative loss a) :better-than-ends (< (loss a) (min (loss 1) (loss 2)))} :precision "double; Simpson quadrature, n=160"}))
