(ns puzzles.y2025m05 (:require [puzzles.solver :as z] [puzzles.recent-helpers :as h] [puzzles.recent-hard :as q]))

(def info {:id "2025-05-number-cross-5" :category "constraint" :description "Search regional digits, conservation-respecting tile displacement and eleven arithmetic word classes without duplicate entries."})

(def regions [[0 0 0 0 0 0 0 0 0 0 0] [0 1 0 0 0 0 0 0 0 0 0] [1 1 2 2 2 2 3 3 3 0 3] [1 2 2 1 2 4 3 3 3 3 3] [1 2 2 1 2 4 4 3 3 4 3] [1 1 1 1 1 4 4 4 4 4 3] [1 6 5 5 1 1 4 4 5 4 4] [1 6 5 5 5 5 5 5 5 8 8] [6 6 6 6 5 6 5 8 8 8 8] [6 6 6 6 6 6 6 6 6 6 6] [6 6 7 7 7 7 7 7 6 6 6]])
(def highlighted [[1 3] [1 4] [2 4] [2 9] [3 8] [3 9] [5 5] [6 1] [6 2] [6 5] [6 6] [7 1] [7 5] [8 4] [8 5] [9 4]])
(def directions [[0 1] [-1 0] [0 -1] [1 0]])

(defn target [i direction]
  (let [[di dj] (nth directions direction) r (+ (quot i 11) di) c (+ (mod i 11) dj)]
    (when (and (<= 0 r 10) (<= 0 c 10)) (+ (* r 11) c))))

(defn no-zero? [x] (not (.includes (str x) "0")))

(defn fibonacci-list []
  (loop [a 0 b 1 found []]
    (if (>= b 100000000000) found
        (recur b (+ a b) (if (and (>= b 10) (no-zero? b)) (conj found b) found)))))

(defn lists []
  {:squares (group-by (fn [x] (count (str x))) (filter no-zero? (map (fn [r] (* r r)) (range 4 1000))))
   :primes (group-by (fn [x] (count (str x))) (filter (fn [x] (and (no-zero? x) (q/prime? x))) (range 11 1000)))
   :fibs (group-by (fn [x] (count (str x))) (fibonacci-list))})

(defn digit-count [ctx xs d] (z/count ctx (into-array (mapv (fn [x] (z/eq x d)) xs))))

(defn product-clue [ctx xs allowed counts]
  (h/all ctx (concat (map (fn [x] (h/any ctx (map (fn [d] (z/eq x d)) allowed))) xs) counts)))

(defn divisible-by-digits [ctx xs]
  (if (> (count xs) 7) (h/any ctx [])
      (h/all ctx (map (fn [d] (z/implies ctx (h/any ctx (map (fn [x] (z/eq x d)) xs)) (q/multiple-expr ctx xs d))) (range 2 10)))))

(defn clue-expr [ctx row xs candidates]
  (let [n (count xs)]
    (case row
      0 (q/domain ctx xs (get-in candidates [:squares n] []))
      1 (product-clue ctx xs [1 2 4 5] [(z/eq (digit-count ctx xs 5) 1) (z/eq (z/add (digit-count ctx xs 2) (z/mul (digit-count ctx xs 4) 2)) 2)])
      2 (q/multiple-expr ctx xs 13)
      3 (q/multiple-expr ctx xs 32)
      4 (divisible-by-digits ctx xs)
      5 (product-clue ctx xs [1 5] [(z/eq (digit-count ctx xs 5) 2)])
      6 (divisible-by-digits ctx xs)
      7 (h/all ctx (cons (z/eq (z/mod (last xs) 2) 1) (map z/eq xs (reverse xs))))
      8 (q/domain ctx xs (get-in candidates [:fibs n] []))
      9 (product-clue ctx xs [1 3 5 9] [(z/eq (digit-count ctx xs 5) 2) (z/eq (z/add (digit-count ctx xs 3) (z/mul (digit-count ctx xs 9) 2)) 4)])
      10 (q/domain ctx xs (get-in candidates [:primes n] [])))))

(defn add-row-clues [ctx s ys tiles]
  (let [candidates (lists)]
    (doseq [row (range 11) l (range 11) r (range (+ l 2) 12)]
      (let [start (+ (* 11 row) l) end (+ (* 11 row) r) xs (subvec ys start end)
            active (h/all ctx (concat (when (pos? l) [(nth tiles (dec start))])
                                     (when (< r 11) [(nth tiles end)])
                                     (map (fn [i] (z/not ctx (nth tiles i))) (range start end))))]
        (h/constrain s [(z/implies ctx active (clue-expr ctx row xs candidates))])))))

(defn incoming [flows i]
  (for [j (h/neighbours 11 i) d (range 4) :when (= i (target j d))] (get-in flows [j d])))

(defn add-cell [ctx s xs ys tiles flows i]
  (let [x (nth xs i) y (nth ys i) t (nth tiles i)]
    (h/constrain s [(z/eq (h/zsum ctx (nth flows i)) (z/ite ctx t x 0))
                    (z/eq y (z/ite ctx t 0 (z/add x (h/zsum ctx (incoming flows i)))))])
    (when (contains? #{1 9} (mod i 11)) (h/constrain s [(z/not ctx t)]))
    (doseq [d (range 4) :when (nil? (target i d))] (h/constrain s [(z/eq (get-in flows [i d]) 0)]))
    (doseq [j (h/neighbours 11 i) :when (> j i)]
      (h/constrain s [(z/not ctx (h/all ctx [t (nth tiles j)]))])
      (when (not= (get-in regions [(quot i 11) (mod i 11)]) (get-in regions [(quot j 11) (mod j 11)]))
        (h/constrain s [(z/ne x (nth xs j))])))
    (when (< (mod i 11) 9)
      (h/constrain s [(z/not ctx (h/all ctx [t (nth tiles (+ i 2))]))]))))

(defn build-model [ctx]
  (let [s (q/finite-solver ctx 300000) bases (h/variables ctx "region" 9)
        xs (mapv (fn [i] (nth bases (get-in regions [(quot i 11) (mod i 11)]))) (range 121))
        ys (h/variables ctx "effective" 121) tiles (mapv (fn [i] (z/boolean ctx (str "tile" i))) (range 121))
        flows (mapv (fn [i] (h/variables ctx (str "flow" i "_") 4)) (range 121))]
    (h/bounds s bases 1 9) (h/bounds s ys 0 9) (h/bounds s (mapcat identity flows) 0 9)
    (doseq [i (range 121)] (add-cell ctx s xs ys tiles flows i))
    (doseq [[r c] highlighted :let [i (+ (* r 11) c)]]
      (h/constrain s [(z/not ctx (nth tiles i)) (z/eq (nth ys i) (nth xs i))]))
    (add-row-clues ctx s ys tiles)
    {:solver s :base xs :cells ys :tiles tiles :flows flows}))

(defn row-valid? [row num]
  (let [digits (h/digits num) n (count digits) root (js/Math.round (js/Math.sqrt num))]
    (case row
      0 (and (<= n 6) (= num (* root root)))
      1 (= 20 (h/product digits))
      2 (zero? (mod num 13))
      3 (zero? (mod num 32))
      4 (and (<= n 7) (every? (fn [d] (zero? (mod num d))) digits))
      5 (= 25 (h/product digits))
      6 (and (<= n 7) (every? (fn [d] (zero? (mod num d))) digits))
      7 (and (odd? num) (q/palindrome? num))
      8 (q/fibonacci? num)
      9 (= 2025 (h/product digits))
      10 (and (<= n 3) (q/prime? num)))))

(defn validate-cell [ys xs fs i]
  (let [x (nth xs i) y (nth ys i) tile? (zero? y) outgoing (nth fs i)
        received (h/sum (incoming fs i))]
    (q/require! (every? (fn [v] (and (integer? v) (<= 0 v 9))) outgoing) "Flow domain")
    (q/require! (= (h/sum outgoing) (if tile? x 0)) "Displacement conservation")
    (q/require! (= y (if tile? 0 (+ x received))) "Effective digit relation")
    (doseq [d (range 4) :when (nil? (target i d))] (q/require! (zero? (nth outgoing d)) "Off-grid displacement"))
    (when tile?
      (q/require! (not (contains? #{1 9} (mod i 11))) "Short edge word")
      (doseq [j (concat (h/neighbours 11 i) (when (< (mod i 11) 9) [(+ i 2)]))]
        (q/require! (pos? (nth ys j)) "Touching tiles / one-digit word")))
    (doseq [j (h/neighbours 11 i) :when (> j i)]
      (q/require! (= (= x (nth xs j)) (= (get-in regions [(quot i 11) (mod i 11)]) (get-in regions [(quot j 11) (mod j 11)]))) "Region digits"))))

(defn validate [grid base flows]
  (let [ys (vec (mapcat identity grid)) xs (vec (mapcat identity base)) fs (vec (mapcat identity flows))]
    (q/require! (and (= 121 (count ys)) (= 121 (count xs)) (= 121 (count fs))) "Cross5 dimensions")
    (q/require! (every? (fn [v] (and (integer? v) (<= 0 v 9))) ys) "Effective digits")
    (q/require! (every? (fn [v] (and (integer? v) (<= 1 v 9))) xs) "Base digits")
    (doseq [i (range 121)] (validate-cell ys xs fs i))
    (doseq [[r c] highlighted]
      (q/require! (and (pos? (get-in grid [r c])) (= (get-in grid [r c]) (get-in base [r c]))) "Highlighted cell altered"))
    (doseq [r (range 11) run (q/runs (nth grid r) 0) :when (pos? (first run))]
      (q/require! (and (>= (count run) 2) (row-valid? r (h/number-from run))) "Cross5 row clue"))
    (let [nums (vec (mapcat (fn [row] (q/numbers row 0)) grid))]
      (q/require! (= (count nums) (count (set nums))) "Duplicate word")
      (q/require! (= (h/sum xs) (h/sum ys)) "Total digit conservation"))
    true))

(defn distinct-model [ctx p]
  (.then (z/check (:solver p))
         (fn [model]
           (let [grid (h/model-grid model (:cells p) 11) nums (vec (mapcat (fn [row] (q/numbers row 0)) grid))]
             (if (= (count nums) (count (set nums))) model
                 (do (h/constrain (:solver p) [(z/not ctx (h/all ctx (map (fn [x v] (z/eq x v)) (:cells p) (mapcat identity grid))))])
                     (distinct-model ctx p)))))))

(defn solve-context [ctx]
  (let [p (build-model ctx)]
    (.then (distinct-model ctx p)
           (fn [model]
             (let [grid (h/model-grid model (:cells p) 11) base (h/model-grid model (:base p) 11)
                   flows (mapv (fn [row] (mapv (fn [cell] (mapv (fn [x] (z/value model x)) cell)) row)) (partition 11 (:flows p)))]
               (validate grid base flows)
               {:status :solved :answer (h/sum (mapcat (fn [row] (q/numbers row 0)) grid)) :grid grid :base-grid base :flows flows
                :checks {:regions true :tiles true :highlighted true :conservation true :row-clues true :distinct-words true}
                :method "Z3/WASM regional digits, directed displacement and exact arithmetic"})))))

(defn solve [] (.then (z/context) solve-context))
