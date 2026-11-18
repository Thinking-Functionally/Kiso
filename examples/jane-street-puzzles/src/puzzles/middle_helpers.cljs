(ns puzzles.middle-helpers
  (:require [puzzles.solver :as z]))

(defn gcd [a b]
  (loop [a (js/Math.abs a) b (js/Math.abs b)]
    (if (zero? b) a (recur b (mod a b)))))

(defn choose [n k]
  (reduce (fn [a i] (/ (* a (+ (- n k) i)) i)) 1 (range 1 (inc k))))

(defn bisect [f lo hi iterations]
  (loop [a lo b hi n iterations]
    (let [m (/ (+ a b) 2)]
      (if (zero? n) m
          (if (pos? (* (f a) (f m)))
            (recur m b (dec n))
            (recur a m (dec n)))))))

(defn integrate [f a b n]
  (let [h (/ (- b a) n)]
    (* (/ h 3)
       (+ (f a) (f b)
          (reduce + 0 (map (fn [i] (* (if (odd? i) 4 2) (f (+ a (* h i))))) (range 1 n)))))))

(defn coords [rows cols]
  (vec (for [i (range rows) j (range cols)] [i j])))

(defn neighbors [rows cols [i j]]
  (filter (fn [[a b]] (and (<= 0 a) (< a rows) (<= 0 b) (< b cols)))
          [[(inc i) j] [(dec i) j] [i (inc j)] [i (dec j)]]))

(defn flood [rows cols allowed start]
  (loop [stack [start] seen #{}]
    (if (empty? stack) seen
        (let [p (peek stack) rest-stack (pop stack)]
          (if (contains? seen p) (recur rest-stack seen)
              (recur (into rest-stack (filter allowed (neighbors rows cols p))) (conj seen p)))))))

(defn components [grid pred]
  (let [rows (count grid) cols (count (first grid))
        allowed (set (filter (fn [p] (pred (get-in grid p))) (coords rows cols)))]
    (loop [left allowed result []]
      (if (empty? left) result
          (let [part (flood rows cols left (first left))]
            (recur (reduce disj left part) (conj result part)))))))

(defn area-product [grid]
  (reduce * 1 (map count (components grid zero?))))

(defn transpose [grid]
  (apply mapv vector grid))

(defn runs [row]
  (loop [xs row n 0 out []]
    (if (empty? xs) (if (pos? n) (conj out n) out)
        (if (pos? (first xs))
          (recur (rest xs) (+ (* 10 n) (first xs)) out)
          (recur (rest xs) 0 (if (pos? n) (conj out n) out))))))

(defn row-gcd [row]
  (reduce gcd 0 (runs row)))

(defn vars [ctx prefix rows cols]
  (mapv (fn [i] (mapv (fn [j] (z/integer ctx (str prefix i "_" j))) (range cols))) (range rows)))

(defn all [ctx xs] (z/and ctx (into-array xs)))
(defn any [ctx xs] (z/or ctx (into-array xs)))
(defn total [ctx xs] (z/sum ctx (into-array xs)))
(defn tally [ctx xs] (z/count ctx (into-array xs)))
(defn constrain [s xs] (z/assert s (into-array xs)))
(defn model-grid [model grid]
  (mapv (fn [row] (mapv (fn [x] (z/value model x)) row)) grid))

(defn bounds [s grid lo hi]
  (constrain s (mapcat (fn [x] [(z/ge x lo) (z/le x hi)]) (apply concat grid))))

(defn no-full-square [ctx s grid]
  (doseq [i (range (dec (count grid))) j (range (dec (count (first grid))))]
    (constrain s [(any ctx (for [a [i (inc i)] b [j (inc j)]] (z/eq (get-in grid [a b]) 0)))])))

(defn connected-model [ctx s grid]
  (.then (z/check s)
         (fn [model]
           (let [board (model-grid model grid) parts (components board pos?)]
             (if (<= (count parts) 1) board
                 (do
                   (constrain s [(any ctx (map (fn [p] (z/ne (get-in grid p) (get-in board p))) (coords (count grid) (count (first grid)))))])
                   (connected-model ctx s grid)))))))
