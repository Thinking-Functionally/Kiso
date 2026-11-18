(ns puzzles.y2015m08
  (:require [puzzles.solver :as z] [puzzles.early-csp :as e]))
(def info {:id "2015-08-number-cross-2" :category :constraint-satisfaction :description "Crossnumber runs whose digit sum or product matches each clue."})
(def layout [[1 2 3 4 0 5 6 7 8] [9 -1 -1 -1 0 10 -1 -1 -1] [0 11 -1 -1 12 0 13 -1 -1]
             [14 -1 -1 -1 -1 15 -1 0 0] [16 -1 0 17 -1 -1 0 18 19] [0 0 20 -1 -1 -1 21 -1 -1]
             [22 23 -1 0 24 -1 -1 -1 0] [25 -1 -1 26 0 27 -1 -1 28] [29 -1 -1 -1 0 30 -1 -1 -1]])
(def across {1 9 5 35 9 10 10 30 11 7 13 10 14 42 16 21 17 25 18 15 20 120 22 25 24 35 25 21 27 9 29 5 30 8})
(def down {1 45 2 20 3 48 4 72 5 18 6 24 7 27 8 26 12 12 14 18 15 32 18 45 19 20 20 30 21 12 22 70 23 12 26 2 28 36})
(defn run-cells [i j di dj]
  (loop [a i b j cells []]
    (if (or (>= a 9) (>= b 9) (zero? (get-in layout [a b]))) cells
        (recur (+ a di) (+ b dj) (conj cells (+ (* a 9) b))))))
(defn product-cases [ctx line target]
  (if (empty? line)
    (e/all ctx [(= target 1)])
    (e/any ctx (for [d (range 1 10) :when (zero? (mod target d))]
                 (e/all ctx [(z/eq (first line) d) (product-cases ctx (rest line) (quot target d))])))))
(defn answer [board] (reduce + 0 (mapcat identity board)))
(defn solve []
  (.then (z/context)
         (fn [ctx]
           (let [s (z/solver ctx 120000) xs (e/vars ctx "x" 81)]
             (doseq [i (range 81)]
               (if (zero? (get-in layout [(quot i 9) (mod i 9)]))
                 (e/put s [(z/eq (nth xs i) 0)])
                 (e/bounded s [(nth xs i)] 1 9)))
             (doseq [i (range 9) j (range 9) [di dj labels] [[0 1 across] [1 0 down]]
                     :let [target (get labels (get-in layout [i j]))] :when target]
               (let [line (mapv (fn [k] (nth xs k)) (run-cells i j di dj))]
                 (e/put s [(e/any ctx [(z/eq (e/sum ctx line) target) (product-cases ctx line target)])])))
             (.then (z/check s) (fn [m] (e/result m xs 9 answer)))))))
