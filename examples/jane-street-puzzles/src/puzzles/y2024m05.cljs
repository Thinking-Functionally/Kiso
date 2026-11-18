(ns puzzles.y2024m05 (:require [puzzles.solver :as z] [puzzles.recent-helpers :as h] [puzzles.recent-hard :as q]))

(def info {:id "2024-05-number-cross-4" :category "constraint" :description "Search digit regions, isolated black cells and eleven exact arithmetic row clues."})

(def regions [[5 5 5 2 2 2 3 3 0 0 0] [5 1 1 1 2 2 3 0 0 0 12] [5 1 1 2 2 2 3 0 0 0 12] [5 1 1 2 2 4 4 0 12 12 12] [5 1 2 2 0 0 4 0 12 10 12] [5 0 0 0 0 0 0 0 10 10 11] [6 0 0 0 0 8 8 0 10 10 10] [6 6 7 0 7 8 8 0 0 10 0] [6 6 7 7 7 8 8 0 0 0 0] [6 7 7 6 6 6 8 0 0 0 9] [6 6 6 6 6 8 8 8 0 0 9]])

(defn pattern? [row l num]
  (let [digits (h/digits num)]
    (every? (fn [k]
              (= (= (get-in regions [row (+ l k)]) (get-in regions [row (+ l k 1)]))
                 (= (nth digits k) (nth digits (inc k)))))
            (range (dec (count digits))))))

(defn prime-powers []
  (let [limit 316228 sieve (js/Uint8Array. limit) result (js/Array.)]
    (doseq [p (range 2 limit) :when (zero? (aget sieve p))]
      (when (< (* p p) limit)
        (doseq [v (range (* p p) limit p)] (aset sieve v 1)))
      (doseq [exponent [2 3 5 7 11 13 17 19 23 29 31]]
        (let [value (js/Math.pow p exponent)]
          (when (< value 100000000000) (.push result value)))))
    result))

(defn candidate-lists []
  (let [squares (js/Array.) powers (js/Array.) fibs (js/Array.)]
    (doseq [_ (range 12)] (.push squares (js/Array.)) (.push powers (js/Array.)) (.push fibs (js/Array.)))
    (doseq [r (range 4 316228) :let [n (* r r) length (.-length (str n))]]
      (when (< length 12) (.push (aget squares length) n)))
    (.forEach (prime-powers) (fn [n] (.push (aget powers (.-length (str n))) n)))
    (loop [a 0 b 1]
      (when (< b 100000000000)
        (when (>= b 10) (.push (aget fibs (.-length (str b))) b))
        (recur b (+ a b))))
    {:squares squares :powers powers :fibonacci fibs}))

(defn palindrome-offset [ctx xs offset _prefix]
  (let [n (count xs) decrement? (= offset 1)
        changed (fn [pivot]
                  (mapv (fn [k]
                          (cond (< k pivot) (nth xs k)
                                (= k pivot) (z/add (nth xs k) (- offset))
                                :else (.val (.-Int ctx) (if decrement? 9 0)))) (range n)))
        cases (for [pivot (range n)
                    :let [ps (changed pivot)
                          tail (map (fn [k] (z/eq (nth xs k) (if decrement? 0 9))) (range (inc pivot) n))
                          can-change (if decrement? (z/ge (nth xs pivot) 1) (z/le (nth xs pivot) 8))]]
                (h/all ctx (concat [can-change (z/gt (first ps) 0)] tail (map z/eq ps (reverse ps)))))]
    (h/any ctx (if decrement?
                 (cons (q/equals-digits ctx xs (js/Math.pow 10 (dec n))) cases)
                 cases))))

(defn product-one [ctx xs]
  (let [allowed (map (fn [x] (h/any ctx (map (fn [d] (z/eq x d)) [1 3 7 9]))) xs)
        logs (map (fn [x] (z/ite ctx (z/eq x 1) 0 (z/ite ctx (z/eq x 3) 1 (z/ite ctx (z/eq x 7) 3 2)))) xs)]
    (h/all ctx (cons (z/eq (z/mod (h/zsum ctx logs) 4) 0) allowed))))

(defn clue-expr [ctx row l r xs lists]
  (let [candidates (fn [key] (.filter (aget (get lists key) (- r l)) (fn [n] (pattern? row l n))))]
    (case row
      0 (q/domain ctx xs (candidates :squares))
      1 (palindrome-offset ctx xs 1 (str "pal+" l "_" r "_"))
      2 (q/domain ctx xs (candidates :powers))
      3 (z/eq (h/zsum ctx xs) 7)
      4 (q/domain ctx xs (candidates :fibonacci))
      5 (q/domain ctx xs (candidates :squares))
      6 (q/multiple-expr ctx xs 37)
      7 (h/all ctx (cons (q/multiple-expr ctx xs 23) (map z/eq xs (reverse xs))))
      8 (product-one ctx xs)
      9 (q/multiple-expr ctx xs 88)
      10 (palindrome-offset ctx xs -1 (str "pal-" l "_" r "_")))))

(defn build-model [ctx]
  (let [s (q/finite-solver ctx 300000) xs (h/variables ctx "digit" 121) lists (candidate-lists)]
    (h/bounds s xs -1 9)
    (doseq [i (range 121) :let [r (quot i 11) c (mod i 11) x (nth xs i)]]
      (when (contains? #{1 9} c) (h/constrain s [(z/ne x -1)]))
      (doseq [j (h/neighbours 11 i) :when (> j i)]
        (let [y (nth xs j)]
          (h/constrain s [(h/any ctx [(z/ne x -1) (z/ne y -1)])
                          (z/implies ctx (h/all ctx [(z/ne x -1) (z/ne y -1)])
                                     (if (= (get-in regions [r c]) (get-in regions [(quot j 11) (mod j 11)])) (z/eq x y) (z/ne x y)))])))
      (when (< c 9) (h/constrain s [(h/any ctx [(z/ne x -1) (z/ne (nth xs (+ i 2)) -1)])])))
    (doseq [row (range 11) l (range 11) r (range (+ l 2) 12)]
      (let [digits (subvec xs (+ (* row 11) l) (+ (* row 11) r))
            active (h/all ctx (concat (when (pos? l) [(z/eq (nth xs (+ (* row 11) l -1)) -1)])
                                     (when (< r 11) [(z/eq (nth xs (+ (* row 11) r)) -1)])
                                     (map (fn [x] (z/ne x -1)) digits)))]
        (h/constrain s [(z/implies ctx active (h/all ctx [(z/gt (first digits) 0) (clue-expr ctx row l r digits lists)]))])))
    {:solver s :cells xs}))

(defn prime-power? [x]
  (loop [p 2]
    (cond
      (> (* p p) x) false
      (zero? (mod x p))
      (let [[remaining exponent]
            (loop [v x exponent 0]
              (if (zero? (mod v p)) (recur (quot v p) (inc exponent)) [v exponent]))]
        (and (= remaining 1) (q/prime? p) (q/prime? exponent)))
      :else (recur (if (= p 2) 3 (+ p 2))))))

(defn row-valid? [row num]
  (let [digits (h/digits num) root (js/Math.round (js/Math.sqrt num))]
    (case row
      0 (= (* root root) num)
      1 (q/palindrome? (dec num))
      2 (prime-power? num)
      3 (= 7 (h/sum digits))
      4 (q/fibonacci? num)
      5 (= (* root root) num)
      6 (zero? (mod num 37))
      7 (and (q/palindrome? num) (zero? (mod num 23)))
      8 (= 1 (reduce (fn [a b] (mod (* a b) 10)) 1 digits))
      9 (zero? (mod num 88))
      10 (q/palindrome? (inc num)))))

(defn validate [grid]
  (q/require! (and (= 11 (count grid)) (every? (fn [r] (= 11 (count r))) grid)) "NumberCross4 grid shape")
  (let [flat (vec (mapcat identity grid))]
    (q/require! (every? (fn [v] (and (integer? v) (<= -1 v 9))) flat) "Digit domain")
    (doseq [i (range 121) :let [r (quot i 11) c (mod i 11) x (nth flat i)]]
      (when (= x -1)
        (q/require! (not (contains? #{1 9} c)) "One-digit edge number")
        (doseq [j (concat (h/neighbours 11 i) (when (< c 9) [(+ i 2)]))]
          (q/require! (not= -1 (nth flat j)) "Touching tiles or short number")))
      (doseq [j (h/neighbours 11 i) :let [y (nth flat j)] :when (and (> j i) (not= x -1) (not= y -1))]
        (q/require! (= (= x y) (= (get-in regions [r c]) (get-in regions [(quot j 11) (mod j 11)]))) "Region adjacency")))
    (doseq [r (range 11) run (q/runs (nth grid r) -1) :when (not= -1 (first run))]
      (q/require! (and (>= (count run) 2) (pos? (first run)) (row-valid? r (h/number-from run))) "Arithmetic row clue"))
    true))

(defn solve-context [ctx]
  (let [p (build-model ctx)]
    (.then (z/check (:solver p))
           (fn [model]
             (let [grid (h/model-grid model (:cells p) 11)]
               (validate grid)
               {:status :solved :answer (h/sum (mapcat (fn [row] (q/numbers row -1)) grid)) :grid grid
                :checks {:regions true :tiles true :all-eleven-clues true}
                :method "filtered finite powers/squares/Fibonacci domains and exact linear arithmetic"})))))

(defn solve [] (.then (z/context) solve-context))
