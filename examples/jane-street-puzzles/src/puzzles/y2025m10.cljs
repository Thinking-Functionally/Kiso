(ns puzzles.y2025m10 (:require [puzzles.recent-helpers :as h]))

(def info {:id "2025-10-robot-baseball" :category "game-theory" :description "Backward induction of mixed equilibria and full-count probabilities."})

(defn state [p xi xj qi qj full?]
  (let [hit (+ (* (- 1 p) xj) (* 4 p))
        denominator (+ xi hit (* -2 xj))
        a (/ (- hit xj) denominator)
        x (/ (- (* xi hit) (* xj xj)) denominator)
        q (if full? 1 (+ (* a a qi) (* 2 a (- 1 a) qj) (* (- 1 a) (- 1 a) (- 1 p) qj)))]
    [x q a]))

(defn game [p]
  (loop [i 3 j 2 table {}]
    (let [xi (if (= i 3) [1 0 0] (get table [(inc i) j]))
          xj (if (= j 2) [0 0 0] (get table [i (inc j)]))
          cell (state p (nth xi 0) (nth xj 0) (nth xi 1) (nth xj 1) (and (= i 3) (= j 2)))
          updated (assoc table [i j] cell)]
      (cond (and (zero? i) (zero? j)) updated
            (zero? j) (recur (dec i) 2 updated)
            :else (recur i (dec j) updated)))))

(defn full-count [p] (nth (get (game p) [0 0]) 1))

(defn solve []
  (let [p (h/minimum (fn [x] (- (full-count x))) 0.000001 0.999999)
        states (game p)]
    {:status :solved :answer (full-count p) :hit-probability p :states (mapv (fn [[[i j] [x q a]]] [i j x q a]) states)
     :checks {:derivative (h/derivative full-count p) :strategies-in-range (every? (fn [[_ [_ _ a]]] (<= 0 a 1)) states)
              :local-maximum (and (> (full-count p) (full-count (- p 0.001))) (> (full-count p) (full-count (+ p 0.001))))}
     :precision "double; 12-state exact recurrence, golden-section numerical maximization"}))
