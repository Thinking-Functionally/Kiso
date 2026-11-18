(ns puzzles.y2023m04 (:require [puzzles.middle-helpers :as h]))

(def info {:id "2023-04-arc-edge-acreage" :category "combinatorics" :description "四分一圓弧簡單閉曲線計數"})

(defn coordinates [k]
  (let [v (+ k 11 (if (> k 1) 5 0) (if (> k 5) 3 0) (if (> k 11) 3 0) (if (> k 15) 5 0))]
    [(quot v 8) (mod v 8)]))

(defn region [k l]
  (let [inside (set (map coordinates (remove (fn [v] (or (= v k) (= v l))) (range 18))))]
    (mapv (fn [i] (mapv (fn [j] (if (contains? inside [i j]) 1 0)) (range 8))) (range 7))))

(defn perimeter [grid]
  (reduce + 0 (for [p (h/coords 7 8) :when (= 1 (get-in grid p))] (count (filter (fn [q] (zero? (get-in grid q))) (h/neighbors 7 8 p))))))

(defn solve []
  (let [histogram (frequencies (for [l (range 18) k (range l) :let [g (region k l)] :when (= 2 (+ (count (h/components g zero?)) (count (h/components g pos?))))] (perimeter g))) answer (* 2 (reduce + 0 (map (fn [[p n]] (* n (h/choose p (/ p 2)))) histogram)))]
    {:status :solved :answer answer :method :finite-exhaustive-count :checks {:perimeter-histogram histogram :candidate-pairs (h/choose 18 2)}}))
