(ns puzzles.y2024m11 (:require [puzzles.recent-helpers :as h]))

(def info {:id "2024-11-beside-the-point" :category "geometry" :description "Integrate the symmetric difference of two circular sectors."})

(defn conditional [x y]
  (h/sum (map (fn [u] (let [r2 (+ (* u u) (* y y))]
                        (- (/ (* js/Math.PI r2) 4) (- (* r2 (js/Math.atan (/ y u))) (* u y))))) [x (- 1 x)])))

(defn solve []
  (let [answer (+ (- (/ (js/Math.log 2) 6)) (/ 1 12) (/ js/Math.PI 6))
        numeric (* 8 (h/integral (fn [x] (if (zero? x) 0 (h/integral (fn [y] (conditional x y)) 0 x 200))) 0 0.5 200))]
    {:status :solved :answer answer :checks {:quadrature numeric :residual (- numeric answer)} :precision "double; two-dimensional Simpson check"}))
