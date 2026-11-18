(ns puzzles.y2025m04 (:require [puzzles.recent-helpers :as h]))

(def info {:id "2025-04-sum-one-somewhere" :category "probability" :description "Infinite binary-tree path with at most one one."})

(defn residual [p] (let [b (- 2 (/ 1 p))] (- (+ (* p 0.5 1.5) (* (- 1 p) b (- 2 b))) 0.5)))

(defn finite-probability [p depth]
  (loop [a 1 b 1 k depth]
    (if (zero? k) [a b]
        (recur (+ (* p a (- 2 a)) (* (- 1 p) b (- 2 b))) (* p b (- 2 b)) (dec k)))))

(defn solve []
  (let [p (h/bisect residual 0.5 1) [a b] (finite-probability p 2000)]
    {:status :solved :answer p :checks {:fixed-point (residual p) :finite-a a :finite-b b :a-residual (- a 0.5)} :precision "double; 2000-level independent recurrence"}))
