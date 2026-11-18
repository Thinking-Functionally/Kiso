(ns puzzles.y2022m05 (:require [puzzles.middle-helpers :as h]))

(def info {:id "2022-05-robot-updated-swimming-trials" :category "probability" :description "八場賽事嘅混合策略均衡"})

(defn occupancy [robots]
  (loop [i 0 ps [1 0 0 0 0 0 0 0 0]]
    (if (= i robots) ps
        (recur (inc i) (mapv (fn [j] (+ (* (/ j 8) (nth ps j)) (if (zero? j) 0 (* (/ (- 9 j) 8) (nth ps (dec j)))))) (range 9))))))

(defn win-probability [p]
  (reduce + 0 (for [i (range 24)] (* (h/choose 23 i) (js/Math.pow p i) (js/Math.pow (- 1 p) (- 23 i)) (reduce + 0 (map-indexed (fn [j q] (* q (min 1 (/ (- 8 j) (- 24 i))))) (occupancy i)))))))

(defn solve []
  (let [p (h/bisect (fn [x] (- (win-probability x) (/ 1 3))) 0.9 1 48)]
    {:status :solved :answer p :method :occupancy-dynamic-programming :precision 1e-12 :checks {:residual (- (win-probability p) (/ 1 3)) :occupancy-mass (reduce + (occupancy 23))}}))
