(ns puzzles.y2020m10
  (:require [puzzles.exact :as exact]
            [puzzles.math :as math]))

(def info {:id "2020-10-candy-collectors" :category "probability" :description "Extract the five-variable generating-function coefficient by exact bounded-count dynamic programming."})

(def powers [1 6 36 216 1296])

(defn encode [counts] (reduce + 0 (map * counts powers)))

(defn decode [key] (mapv #(mod (quot key %) 6) powers))

(defn allocations []
  (vec (for [a (range 6) b (range 6) c (range 6) d (range 6)
             :let [e (- 5 a b c d)] :when (<= 0 e 5)]
         [a b c d e])))

(defn terms [winner]
  (vec (for [counts (allocations)
             :when (every? (fn [j] (or (= j winner) (> (nth counts winner) (nth counts j)))) (range 5))]
         [counts (encode counts)
          (exact/div (math/factorial 5)
                     (reduce exact/mul (exact/big 1) (map math/factorial counts)))])))

(defn extend-state [out key coefficient polynomial]
  (let [counts (decode key)]
    (reduce (fn [result [exponents offset weight]]
              (if (every? #(<= % 5) (map + counts exponents))
                (let [next-key (+ key offset)
                      contribution (exact/mul coefficient weight)]
                  (assoc result next-key (exact/add (get result next-key (exact/big 0)) contribution)))
                result))
            out polynomial)))

(defn multiply-type [states winner]
  (let [polynomial (terms winner)]
    (reduce (fn [out [key coefficient]] (extend-state out key coefficient polynomial)) {} states)))

(defn coefficient []
  (get (reduce multiply-type {0 (exact/big 1)} (range 5)) (encode [5 5 5 5 5]) (exact/big 0)))

(defn solve []
  (let [count (coefficient)
        numerator (exact/mul (math/factorial 5) count)
        denominator (exact/div (math/factorial 25)
                               (reduce exact/mul (exact/big 1) (repeat 5 (math/factorial 5))))
        answer (math/rational numerator denominator)]
    {:status :solved :answer answer
     :approximation (/ (js/Number (:numerator answer)) (js/Number (:denominator answer)))
     :coefficient count :favorable numerator :total denominator
     :method "Exact BigInt coefficient DP with base-six encoded count vectors in {0,...,5}^5"}))
