(ns puzzles.y2019m04
  (:require [puzzles.solver :as z] [puzzles.early-csp :as e]))
(def info {:id "2019-04-remote-sudoku" :category :constraint-satisfaction :description "Sudoku with remote, not fixed, clues."})
(def clues [[2 0 0 0 7 1 8 3 6] [0 0 0 0 0 0 0 2 0] [0 0 5 0 0 5 4 0 2]
            [0 0 0 1 0 0 5 0 1] [8 3 3 0 1 0 2 4 4] [3 0 4 0 0 3 0 0 0]
            [6 0 2 3 0 0 5 0 0] [0 4 0 0 0 0 0 0 0] [7 2 7 3 1 0 0 0 3]])
(defn answer [board]
  (reduce + 0 (for [i (range 9) j (range 9) :when (pos? (get-in clues [i j]))]
                (* (get-in board [i j]) (get-in board [i j])))))
(defn remote [ctx xs i j d]
  (e/any ctx (for [[a b] [[(+ i d) j] [(- i d) j] [i (+ j d)] [i (- j d)]]
                   :when (and (<= 0 a) (< a 9) (<= 0 b) (< b 9))]
               (z/eq (nth xs (+ (* a 9) b)) d))))
(defn box [xs a b]
  (for [i (range 3) j (range 3)]
    (nth xs (+ (* (+ (* a 3) i) 9) (* b 3) j))))
(defn solve []
  (.then (z/context)
         (fn [ctx]
           (let [s (z/solver ctx 120000) xs (e/vars ctx "x" 81)]
             (e/bounded s xs 1 9)
             (e/put s (map (fn [line] (e/different ctx line)) (concat (e/rows 9 xs) (e/columns 9 xs))))
             (doseq [a (range 3) b (range 3)]
               (e/put s [(e/different ctx (box xs a b))]))
             (doseq [i (range 9) j (range 9) :let [d (get-in clues [i j])] :when (pos? d)]
               (e/put s [(remote ctx xs i j d)]))
             (.then (z/check s) (fn [m] (e/result m xs 9 answer)))))))
