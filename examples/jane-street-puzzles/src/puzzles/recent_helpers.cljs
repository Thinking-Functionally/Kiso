(ns puzzles.recent-helpers (:require [puzzles.solver :as z]))

(defn sum [xs] (reduce + 0 xs))

(defn product [xs] (reduce * 1 xs))

(defn square [x] (* x x))

(defn bisect [f lo hi]
  (loop [a lo b hi k 0]
    (let [m (/ (+ a b) 2)]
      (if (= k 70) m
          (if (pos? (* (f a) (f m)))
            (recur m b (inc k))
            (recur a m (inc k)))))))

(defn minimum [f lo hi]
  (loop [a lo b hi k 0]
    (let [u (+ a (* 0.3819660112501051 (- b a)))
          v (+ a (* 0.6180339887498949 (- b a)))]
      (if (= k 90) (/ (+ a b) 2)
          (if (< (f u) (f v))
            (recur a v (inc k))
            (recur u b (inc k)))))))

(defn integral [f a b n]
  (let [h (/ (- b a) n)]
    (* (/ h 3)
       (+ (f a) (f b)
          (sum (map (fn [i] (* (if (odd? i) 4 2) (f (+ a (* h i))))) (range 1 n)))))))

(defn derivative [f x]
  (/ (- (f (+ x 0.00001)) (f (- x 0.00001))) 0.00002))

(defn neighbours [n i]
  (let [r (quot i n) c (mod i n)]
    (map (fn [[a b]] (+ (* a n) b))
         (filter (fn [[a b]] (and (<= 0 a) (< a n) (<= 0 b) (< b n)))
                 [[(inc r) c] [(dec r) c] [r (inc c)] [r (dec c)]]))))

(defn component [n cells start]
  (loop [todo [start] seen #{}]
    (if (empty? todo) seen
        (let [i (peek todo) tail (pop todo)]
          (if (contains? seen i)
            (recur tail seen)
            (recur (into tail (filter (fn [j] (contains? cells j)) (neighbours n i)))
                   (conj seen i)))))))

(defn areas [n grid]
  (loop [cells (set (keep-indexed (fn [i x] (when (zero? x) i)) grid)) result []]
    (if (empty? cells) result
        (let [part (component n cells (first cells))]
          (recur (reduce disj cells part) (conj result (count part)))))))

(defn connected? [n grid]
  (let [cells (set (keep-indexed (fn [i x] (when (pos? x) i)) grid))]
    (or (empty? cells) (= (count cells) (count (component n cells (first cells)))))))

(defn digits [n] (mapv (fn [c] (js/Number c)) (str n)))

(defn number-from [xs] (reduce (fn [a b] (+ (* 10 a) b)) 0 xs))

(defn all [ctx xs] (z/and ctx (into-array (vec xs))))

(defn any [ctx xs] (z/or ctx (into-array (vec xs))))

(defn zsum [ctx xs] (z/sum ctx (into-array (vec xs))))

(defn constrain [s xs] (z/assert s (into-array (vec xs))))

(defn variables [ctx prefix n] (mapv (fn [i] (z/integer ctx (str prefix i))) (range n)))

(defn bounds [s xs lo hi]
  (constrain s (mapcat (fn [x] [(z/ge x lo) (z/le x hi)]) xs)))

(defn hook-membership [ctx orientations n k i j]
  (let [top? (mapv (fn [o] (any ctx [(z/eq o 0) (z/eq o 3)])) orientations)
        left? (mapv (fn [o] (any ctx [(z/eq o 0) (z/eq o 1)])) orientations)
        i0 (zsum ctx (map (fn [b] (z/ite ctx b 1 0)) (take k top?)))
        j0 (zsum ctx (map (fn [b] (z/ite ctx b 1 0)) (take k left?)))
        i1 (z/add i0 (- n k)) j1 (z/add j0 (- n k))
        row (z/ite ctx (nth top? k) i0 (z/sub i1 1))
        col (z/ite ctx (nth left? k) j0 (z/sub j1 1))]
    (any ctx [(all ctx [(z/eq row i) (z/le j0 j) (z/gt j1 j)])
              (all ctx [(z/eq col j) (z/le i0 i) (z/gt i1 i)])])))

(defn add-connected [ctx s n xs root?]
  (let [ranks (variables ctx "rank" (* n n))]
    (bounds s ranks 0 (* n n))
    (doseq [i (range (* n n))]
      (let [x (nth xs i) r (nth ranks i)
            descent (map (fn [j] (all ctx [(z/gt (nth xs j) 0) (z/lt (nth ranks j) r)])) (neighbours n i))]
        (constrain s [(z/implies ctx (z/gt x 0) (any ctx (cons (root? i) descent)))])))))

(defn hooks
  ([ctx n] (hooks ctx n true))
  ([ctx n connected?]
   (let [s (z/solver ctx) xs (variables ctx "x" (* n n))
         os (variables ctx "o" n) ds (variables ctx "d" n)]
     (bounds s xs 0 n) (bounds s os 0 3) (bounds s ds 1 n)
     (constrain s [(z/distinct ctx (into-array ds))])
     (doseq [d (range 1 (inc n))]
       (constrain s [(.PbEq ctx (into-array (mapv (fn [x] (z/eq x d)) xs))
                           (into-array (mapv (fn [_] 1) xs)) d)]))
     (doseq [i (range (dec n)) j (range (dec n))]
       (constrain s [(any ctx (map (fn [p] (z/eq (nth xs p) 0)) [(+ (* i n) j) (+ (* i n) j 1) (+ (* (inc i) n) j) (+ (* (inc i) n) j 1)]))]))
     (doseq [i (range n) j (range n) k (range n)]
       (constrain s [(z/implies ctx (hook-membership ctx os n k i j) (any ctx [(z/eq (nth xs (+ (* i n) j)) 0) (z/eq (nth xs (+ (* i n) j)) (nth ds k))]))]))
     (when connected? (add-connected ctx s n xs (fn [i] (z/eq (nth xs i) 1))))
     {:solver s :cells xs :orientations os :digits ds})))

(defn model-grid [model xs n]
  (mapv (fn [row] (mapv (fn [x] (z/value model x)) row)) (partition n xs)))

(defn normalize-shape [coords]
  (let [a (apply min (map first coords)) b (apply min (map second coords))]
    (vec (sort (map (fn [[i j]] [(- i a) (- j b)]) coords)))))

(defn orientations [coords]
  (vec (distinct (for [r (range 4) flip [false true]]
                   (normalize-shape
                    (map (fn [[i j]]
                           (let [x (if flip (- i) i)]
                             (case r 0 [x j] 1 [(- j) x] 2 [(- x) (- j)] 3 [j (- x)]))) coords))))))

(defn placements [n coords]
  (for [shape (orientations coords)
        :let [height (inc (apply max (map first shape))) width (inc (apply max (map second shape)))]
        a (range (inc (- n height))) b (range (inc (- n width)))]
    (mapv (fn [[i j]] (+ (* (+ a i) n) b j)) shape)))

(defn first-seen [ctx s xs target]
  (constrain s [(any ctx (map-indexed (fn [k x] (all ctx (cons (z/eq x target) (map (fn [v] (z/eq v 0)) (take k xs))))) xs))]))
