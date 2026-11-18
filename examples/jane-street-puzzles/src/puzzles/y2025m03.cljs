(ns puzzles.y2025m03 (:require [puzzles.solver :as z] [puzzles.recent-helpers :as h] [puzzles.recent-hard :as q] [puzzles.exact :as e]))

(def info {:id "2025-03-hall-of-mirrors-3" :category "constraint" :description "Enumerate factorized laser paths and search compatible nonadjacent mirrors."})

(def clues [[0 0 0 27 0 0 0 12 225 0] [1 0 0 9 3087 48 0 112 0 0] [0 0 0 16 0 0 0 27 4 0] [2025 0 0 12 64 5 0 405 0 0]])
(def directions [[0 1] [1 0] [0 -1] [-1 0]])

(defn entry [side k]
  (case side 0 [k -1] 1 [-1 (- 9 k)] 2 [(- 9 k) 10] 3 [10 k]))

(defn inside? [[i j]] (and (<= 0 i 9) (<= 0 j 9)))
(defn advance [[i j] [di dj] k] [(+ i (* di k)) (+ j (* dj k))])
(defn reflect [[di dj] mirror]
  (if (= mirror 1) [(- dj) (- di)] [dj di]))

(defn extend-path [path cell direction length mirror]
  (reduce (fn [p k]
            (let [[i j :as c] (advance cell direction k) value (if (zero? k) mirror 0) idx (+ (* i 10) j)]
              (if (or (nil? p) (not (inside? c))) p
                  (if (and (contains? p idx) (not= (get p idx) value)) nil (assoc p idx value)))))
          path (range length)))

(defn paths [side k target]
  (loop [stack [[(entry side k) (nth directions side) target {} true]] found []]
    (if (empty? stack) found
        (let [[cell direction remaining path initial?] (peek stack) tail (pop stack)]
          (cond
            (and (not initial?) (not (inside? cell)))
            (recur tail (if (= remaining 1) (conj found path) found))
            (and (= remaining 1) (every? (fn [v] (< 0 v 9)) cell)) (recur tail found)
            :else
            (let [branches (for [mirror (if initial? [0] [1 2])
                                 length (range 1 12)
                                 :when (zero? (mod remaining length))
                                 :let [dir (if initial? direction (reflect direction mirror))
                                       dest (advance cell dir length)]
                                 :when (and (every? (fn [v] (<= -1 v 10)) dest)
                                            (not (and (= length 1) (inside? cell) (inside? dest))))
                                 :let [p (extend-path path cell dir length mirror)]
                                 :when p]
                             [dest dir (quot remaining length) p false])]
              (recur (into tail branches) found)))))))

(defn trace [grid side k]
  (loop [cell (entry side k) direction (nth directions side) points [(entry side k)] seen #{}]
    (let [next (advance cell direction 1) state [next direction]]
      (q/require! (not (contains? seen state)) "Laser cycle")
      (if-not (inside? next) (conj points next)
          (let [[i j] next mirror (get-in grid [i j])]
            (recur next (if (zero? mirror) direction (reflect direction mirror))
                   (if (zero? mirror) points (conj points next)) (conj seen state)))))))

(defn ray-product [points]
  (q/exact-product (map (fn [[a b] [c d]] (+ (abs (- a c)) (abs (- b d)))) points (rest points))))

(defn validate [grid]
  (q/require! (and (= 10 (count grid)) (every? (fn [r] (= 10 (count r))) grid)) "Mirror grid shape")
  (q/require! (every? (fn [v] (contains? #{0 1 2} v)) (mapcat identity grid)) "Mirror domain")
  (doseq [i (range 100) j (h/neighbours 10 i) :when (> j i)]
    (q/require! (or (zero? (get-in grid [(quot i 10) (mod i 10)]))
                    (zero? (get-in grid [(quot j 10) (mod j 10)]))) "Adjacent mirrors"))
  (let [rays (mapv (fn [side] (mapv (fn [k] (ray-product (trace grid side k))) (range 10))) (range 4))]
    (doseq [s (range 4) k (range 10) :let [clue (get-in clues [s k])] :when (pos? clue)]
      (q/require! (= (e/big clue) (get-in rays [s k])) "Laser clue mismatch"))
    rays))

(defn build-model [ctx]
  (let [s (z/solver ctx 120000) xs (h/variables ctx "mirror" 100)]
    (h/bounds s xs 0 2)
    (doseq [i (range 100) j (h/neighbours 10 i) :when (> j i)]
      (h/constrain s [(h/any ctx [(z/eq (nth xs i) 0) (z/eq (nth xs j) 0)])]))
    (doseq [side (range 4) k (range 10) :let [target (get-in clues [side k])] :when (pos? target)]
      (let [ps (paths side k target)
            options (mapv (fn [p] (h/all ctx (map (fn [[i v]] (z/eq (nth xs i) v)) p))) ps)]
        (h/constrain s [(.PbEq ctx (into-array options) (into-array (mapv (fn [_] 1) options)) 1)])))
    {:solver s :cells xs}))

(defn solve-context [ctx]
  (let [p (build-model ctx)]
    (.then (z/check (:solver p))
           (fn [model]
             (let [grid (h/model-grid model (:cells p) 10) rays (validate grid)
                   totals (mapv (fn [s] (reduce e/add (e/big 0)
                                                (keep-indexed (fn [k x] (when (zero? (get-in clues [s k])) x)) (nth rays s)))) (range 4))]
               {:status :solved :answer (reduce e/mul (e/big 1) totals) :grid grid :rays rays :side-sums totals
                :checks {:all-rays-traced true :clues true :nonadjacent true} :method "factorized paths + Z3/WASM"})))))

(defn solve [] (.then (z/context) solve-context))
