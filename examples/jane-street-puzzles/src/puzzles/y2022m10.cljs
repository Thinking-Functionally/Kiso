(ns puzzles.y2022m10 (:require [puzzles.solver :as z] [puzzles.middle-constraints :as h]))

(def info {:id "2022-10-the-marshy-mess" :category :constraint-search
           :description "Four erroneous Hashi clues determine a bridge-hand shape and its no-ace probability."})

(def islands
  [[[0 0 4] [0 6 5] [0 8 3] [0 14 4] [0 16 1] [2 8 2] [4 0 6] [4 2 2] [4 6 5] [4 8 5] [4 12 4] [6 2 3] [6 14 6] [6 16 4] [8 2 6] [8 6 3] [10 0 2] [10 8 4] [10 12 4] [12 2 3] [12 14 5] [12 16 4]]
   [[0 0 4] [0 2 4] [0 4 4] [0 10 5] [0 14 2] [0 16 1] [2 2 4] [2 12 1] [4 0 3] [4 2 2] [4 4 4] [4 8 4] [4 10 4] [4 14 5] [4 16 3] [6 0 5] [6 2 4] [6 4 4] [6 6 3] [6 10 5] [6 12 1] [8 10 6] [8 12 4] [8 14 5] [8 16 4] [10 0 6] [10 2 6] [12 0 3] [12 2 4] [12 4 5] [12 8 2] [12 10 4] [12 12 2] [12 14 2] [12 16 4]]
   [[0 0 4] [0 2 4] [0 4 2] [0 8 2] [0 10 4] [0 14 4] [0 16 2] [2 2 4] [2 10 4] [2 16 1] [4 0 4] [4 2 7] [4 4 6] [4 6 4] [4 14 5] [4 16 4] [6 4 5] [6 14 4] [8 6 4] [8 8 5] [8 10 7] [8 12 2] [8 14 2] [8 16 2] [10 0 3] [10 2 4] [10 10 4] [12 0 1] [12 4 3] [12 7 1] [12 10 4] [12 14 4] [12 16 2]]
   [[0 0 4] [0 2 2] [0 4 3] [0 6 4] [0 10 5] [0 12 5] [0 16 4] [2 6 5] [2 10 6] [5 0 4] [5 2 4] [5 12 6] [5 16 4] [7 6 4] [7 10 4] [7 14 4] [7 16 2] [9 0 3] [9 2 4] [9 4 6] [9 8 4] [11 10 4] [11 12 4] [11 14 7] [11 16 3] [13 0 2] [13 4 3] [13 8 2] [13 14 4] [13 16 3]]])

(defn visible? [points i j]
  (let [[r c] (nth points i) [s d] (nth points j)]
    (and (< i j) (or (= r s) (= c d))
         (not-any? (fn [[a b]]
                     (or (and (= a r s) (< (min c d) b (max c d)))
                         (and (= b c d) (< (min r s) a (max r s))))) points))))

(defn crossing? [points [i j] [k l]]
  (let [[r c] (nth points i) [s d] (nth points j)
        [a b] (nth points k) [e f] (nth points l)]
    (or (and (= r s) (= b f) (< (min a e) r (max a e)) (< (min c d) b (max c d)))
        (and (= c d) (= a e) (< (min r s) a (max r s)) (< (min b f) c (max b f))))))

(defn graph [n edges amounts]
  (mapv (fn [i]
          (vec (keep-indexed (fn [k [a b]]
                               (when (pos? (nth amounts k))
                                 (cond (= i a) b (= i b) a :else nil))) edges))) (range n)))

(defn connected-model [ctx s points edges xs wrong degrees cuts]
  (.then (z/check s)
         (fn [m]
           (let [amounts (mapv (fn [x] (z/value m x)) xs)
                 parts (h/components (graph (count points) edges amounts) (vec (range (count points))))]
             (if (= 1 (count parts))
               (let [bad (z/value m wrong)]
                 {:islands points :edges edges :bridges amounts :wrong-island bad
                  :printed (nth (nth points bad) 2) :correct (z/value m (nth degrees bad))
                  :connectivity-cuts cuts})
               (do
                 (doseq [part parts]
                   (let [inside (set part)]
                     (h/assert-all s [(h/any ctx (keep-indexed
                                                  (fn [k [a b]]
                                                    (when (not= (contains? inside a) (contains? inside b))
                                                      (z/gt (nth xs k) 0))) edges))])))
                 (connected-model ctx s points edges xs wrong degrees (+ cuts (count parts)))))))))

(defn hashi [ctx points]
  (let [s (z/solver ctx 120000) n (count points)
        edges (vec (for [i (range n) j (range n) :when (visible? points i j)] [i j]))
        xs (mapv (fn [i] (z/integer ctx (str "bridge" i))) (range (count edges)))
        wrong (z/integer ctx "wrong")
        degrees (mapv (fn [i] (h/total ctx (keep-indexed (fn [k [a b]] (when (or (= a i) (= b i)) (nth xs k))) edges))) (range n))]
    (h/assert-all s [(z/ge wrong 0) (z/lt wrong n)])
    (h/assert-all s (mapcat (fn [x] [(z/ge x 0) (z/le x 2)]) xs))
    (doseq [i (range n)]
      (h/assert-all s [(z/iff (z/eq wrong i) (z/ne (nth degrees i) (nth (nth points i) 2)))]))
    (doseq [i (range (count edges)) j (range i (count edges))
            :when (crossing? points (nth edges i) (nth edges j))]
      (h/assert-all s [(h/any ctx [(z/eq (nth xs i) 0) (z/eq (nth xs j) 0)])]))
    (connected-model ctx s points edges xs wrong degrees 0)))

(defn solve-all [ctx index results]
  (if (= index (count islands))
    (let [shape (mapv :correct results) numerator (reduce * 1 (map (fn [k] (- 13 k)) shape))
          denominator (* 13 13 13 13) divisor (h/gcd numerator denominator)]
      (when-not (= 13 (reduce + 0 shape)) (throw (js/Error. "Corrected clues do not form a thirteen-card shape")))
      {:status :solved :answer (/ numerator denominator) :shape shape :puzzles results
       :precision {:numerator (/ numerator divisor) :denominator (/ denominator divisor)
                   :decimal (.toFixed (/ numerator denominator) 7)}
       :method "Exact bridge constraints plus complete lazy connectivity cuts; conditional no-ace probability"})
    (.then (hashi ctx (nth islands index))
           (fn [result] (solve-all ctx (inc index) (conj results result))))))

(defn solve [] (.then (z/context) (fn [ctx] (solve-all ctx 0 []))))
