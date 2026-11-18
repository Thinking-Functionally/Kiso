(ns puzzles.y2025m12 (:require [puzzles.recent-helpers :as h]))

(def info {:id "2025-12-robot-javelin" :category "game-theory" :description "Threshold strategy, information leak and counter-exploitation."})

(defn game-three [x d y]
  (+ (/ x 4) (/ x 8) (* (/ (- d x) 2) (/ (+ d x) 2)) (* (/ (- d x) 2) (- (+ d x) 1)) (* (- 1 d) y (/ (+ 1 d) 2)) (/ (h/square (- 1 y)) 2)))

(defn solve []
  (let [root (js/Math.sqrt 5) d (/ (- root 1) 2) y (/ (- 5 root) 4)
        x (/ 7 12) answer (/ (- 229 (* 60 root)) 192)
        numeric (h/minimum (fn [t] (- (game-three t d y))) 0.5 d)]
    {:status :solved :answer answer :threshold x :nash-threshold d :spy-threshold y :checks {:case-sum (game-three x d y) :numeric-threshold numeric :derivative (h/derivative (fn [t] (game-three t d y)) x)} :precision "double; six-case exact formula and independent optimization"}))
