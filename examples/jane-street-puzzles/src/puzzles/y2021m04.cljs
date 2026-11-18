(ns puzzles.y2021m04
  (:require [puzzles.mixed-helpers :as h]))

(def info {:id "2021-04-bracketology-101" :category :probability :description "Bracketology 101: complete fixed-bracket swap enumeration"})

(def players [1 16 8 9 5 12 4 13 6 11 3 14 7 10 2 15])

(defn combine [left right]
  (merge
    (into {} (map (fn [[k p]] [k (* p (h/sum (map (fn [[j q]] (* q (/ j (+ k j)))) right)))]) left))
    (into {} (map (fn [[k p]] [k (* p (h/sum (map (fn [[j q]] (* q (/ j (+ k j)))) left)))]) right))))

(defn distribution [bracket]
  (if (= 1 (count bracket)) {(first bracket) 1}
      (let [half (/ (count bracket) 2)]
        (combine (distribution (subvec bracket 0 half)) (distribution (subvec bracket half))))))

(defn swap-result [i j]
  (let [a (nth players i) b (nth players j)
        changed (assoc players i b j a)]
    {:swap [(min a b) (max a b)] :probability (get (distribution changed) 2)}))

(defn solve []
  (let [original (distribution players)
        swaps (vec (for [i (range 16) j (range (inc i) 16)] (swap-result i j)))
        best (reduce (fn [a b] (if (> (:probability b) (:probability a)) b a)) swaps)
        before (get original 2) after (:probability best)]
    {:status :solved :answer {:swap (:swap best) :before before :after after :increase (- after before)}
     :original-probabilities (mapv (fn [k] {:seed k :probability (get original k)}) players)
     :swaps swaps :checks {:total (h/sum (vals original)) :swap-count (count swaps)}
     :method "Independent winner distributions on bracket halves; no reseeding; all 120 swaps."}))
