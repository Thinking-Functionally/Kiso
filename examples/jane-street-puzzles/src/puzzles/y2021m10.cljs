(ns puzzles.y2021m10
  (:require [puzzles.math :as math]))

(def info {:id "2021-10-robot-swimming-trials" :category "probability" :description "Find the first number of races whose empty-race probability exceeds one third."})

(defn occupancy-step [n probabilities]
  (mapv (fn [k]
          (+ (* (nth probabilities k) (/ k n))
             (if (zero? k) 0 (* (nth probabilities (dec k)) (/ (inc (- n k)) n)))))
        (range (inc n))))

(defn win-probability [n]
  (math/natural n)
  (when (zero? n) (throw (js/Error. "At least one race is required.")))
  (let [initial (into [1] (repeat n 0))
        occupied (reduce (fn [p _] (occupancy-step n p)) initial (range (dec (* 3 n))))]
    (math/probability (reduce + 0 (take n occupied)))))

(defn solve []
  (loop [n 1 probabilities []]
    (let [p (win-probability n)
          history (conj probabilities p)]
      (if (> p (/ 1 3))
        {:status :solved :answer n :probability p :probabilities history
         :checks {:first-crossing (every? #(<= % (/ 1 3)) probabilities)}
         :method "Occupancy probability DP for 3n-1 independent choices of n races"
         :precision "Double probabilities; the threshold decision is separated from 1/3 by more than 0.001"}
        (recur (inc n) history)))))
