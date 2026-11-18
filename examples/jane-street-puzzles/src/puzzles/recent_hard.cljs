(ns puzzles.recent-hard (:require [puzzles.recent-helpers :as h] [puzzles.solver :as z] [puzzles.exact :as e]))

(defn require! [condition message]
  (when-not condition (throw (js/Error. message)))
  true)

(defn exact-product [xs] (reduce e/mul (e/big 1) (map e/big xs)))

(defn runs [row black]
  (vec (filter seq (partition-by (fn [x] (= black x)) row))))

(defn numbers [row black]
  (mapv h/number-from (filter (fn [xs] (not= black (first xs))) (runs row black))))

(defn palindrome? [x] (= (str x) (apply str (reverse (str x)))))

(defn prime? [x]
  (and (>= x 2)
       (or (= x 2)
           (and (odd? x)
                (loop [d 3]
                  (cond (> (* d d) x) true
                        (zero? (mod x d)) false
                        :else (recur (+ d 2))))))))

(defn fibonacci? [x]
  (loop [a 0 b 1]
    (cond (= b x) true (> b x) false :else (recur b (+ a b)))))

(defn number-expr [ctx xs]
  (h/zsum ctx (map-indexed (fn [i x] (z/mul x (js/Math.pow 10 (- (count xs) i 1)))) xs)))

(defn equals-digits [ctx xs x]
  (h/all ctx (map z/eq xs (h/digits x))))

(defn domain [ctx xs candidates]
  (h/any ctx (map (fn [x] (equals-digits ctx xs x)) candidates)))

(defn connected-cuts! [ctx s n xs flat occupied?]
  (loop [remaining (set (keep-indexed (fn [i x] (when (occupied? x) i)) flat)) cuts 0]
    (if (empty? remaining) cuts
        (let [part (h/component n remaining (first remaining))]
          (if (= (count part) (count (filter occupied? flat))) cuts
              (let [boundary (set (mapcat (fn [i] (filter (fn [j] (not (contains? part j))) (h/neighbours n i))) part))]
                (h/constrain s [(h/any ctx (concat (map (fn [i] (z/eq (nth xs i) 0)) part)
                                                  (map (fn [i] (z/gt (nth xs i) 0)) boundary)))])
                (recur (reduce disj remaining part) (inc cuts))))))))

(defn finite-solver [ctx timeout]
  (let [s (new (.-Solver ctx) "QF_FD")]
    (.set s "timeout" timeout)
    s))

(defn modular-number [ctx xs modulus]
  (h/zsum ctx (map-indexed (fn [i x] (z/mul x (mod (js/Math.pow 10 (- (count xs) i 1)) modulus))) xs)))

(defn multiple-expr [ctx xs modulus]
  (z/eq (z/mod (modular-number ctx xs modulus) modulus) 0))
