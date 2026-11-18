(ns puzzles.y2021m01
  (:require [puzzles.exact :as exact]
            [puzzles.math :as math]))

(def info {:id "2021-01-figurine-figuring" :category "probability" :description "Compute the expected largest color count before the singleton via exact binomial generating functions."})

(defn convolve [a b]
  (mapv (fn [degree]
          (reduce exact/add (exact/big 0)
                  (for [i (range (count a)) :let [j (- degree i)] :when (<= 0 j (dec (count b)))]
                    (exact/mul (nth a i) (nth b j)))))
        (range (dec (+ (count a) (count b))))))

(defn coefficients [cap]
  (math/natural cap)
  (reduce (fn [polynomial k]
            (convolve polynomial (mapv #(math/choose k %) (range (inc (min cap k))))))
          [(exact/big 1)] (range 2 13)))

(defn expectation [table]
  (/ (reduce + 0
             (for [i (range 1 13) j (range 78)]
               (let [difference (exact/sub (get (nth table i) j (exact/big 0))
                                           (get (nth table (dec i)) j (exact/big 0)))
                     denominator (nth (nth table 12) j)]
                 (* i (/ (js/Number difference) (js/Number denominator))))))
     78))

(defn solve []
  (let [table (mapv coefficients (range 13))
        total (nth table 12)]
    {:status :approximate :answer (expectation table)
     :checks {:full-polynomial (every? (fn [j] (= (nth total j) (math/choose 77 j))) (range 78))
              :constant-terms (every? #(= (first %) (exact/big 1)) table)}
     :method "Exact BigInt binomial polynomial coefficients; only probability ratios use doubles"
     :precision "Approximate expectation; integer coefficient arithmetic is exact"}))
