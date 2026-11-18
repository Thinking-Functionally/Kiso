(ns puzzles.y2024m01 (:require [puzzles.solver :as z] [puzzles.recent-helpers :as h]))

(def info {:id "2024-01-some-f-squares" :category "constraint" :description "Solve scaled F-pentomino coverage, equal regions and marginal sums."})

(def regions [[0 0 1 1 2 2 2 2 2 2 3 3 3 3 3 3 3]
              [0 0 0 1 1 1 1 2 2 2 3 4 4 4 4 3 3]
              [0 5 5 5 1 1 1 2 6 2 3 4 3 3 4 7 3]
              [0 5 5 1 1 1 1 6 6 2 3 3 3 4 4 7 3]
              [0 5 8 1 6 6 6 6 9 10 10 3 3 4 7 7 3]
              [0 5 8 8 6 8 9 9 9 11 10 3 3 4 4 7 7]
              [0 5 12 8 8 8 9 9 9 11 10 3 3 13 4 7 7]
              [0 5 12 12 8 9 9 11 11 11 10 3 10 13 7 7 7]
              [0 5 12 12 12 9 9 11 10 10 10 10 10 13 13 7 7]
              [0 5 12 12 12 12 11 11 14 14 10 13 10 13 7 7 7]
              [0 5 12 12 12 11 11 15 15 14 14 13 13 13 13 13 7]
              [0 5 12 12 11 11 15 15 15 16 14 14 17 17 7 13 7]
              [0 5 12 15 15 15 15 15 16 16 16 14 14 17 7 7 7]
              [0 5 15 15 15 15 15 15 16 18 16 17 17 17 17 7 7]
              [0 5 5 15 0 0 19 16 16 18 17 17 18 18 17 17 7]
              [0 0 5 5 0 19 19 18 18 18 18 18 18 18 7 7 7]
              [0 0 0 0 0 0 19 19 19 19 19 19 19 18 7 7 7]])

(def row-clues [14 24 24 39 43 nil 22 23 29 28 34 36 29 26 26 24 20])
(def col-clues [13 20 22 28 30 36 35 39 49 39 39 nil 23 32 23 17 13])
(def f-shape [[0 0] [0 1] [1 1] [1 2] [2 1]])

(defn scaled-shape [k]
  (vec (for [[r c] f-shape a (range k) b (range k)] [(+ (* r k) a) (+ (* c k) b)])))

(defn all-placements []
  (vec (mapcat (fn [k] (map (fn [cells] {:digit k :cells cells}) (h/placements 17 (scaled-shape k)))) [1 2 3])))

(defn sum-options []
  (let [a (reduce + 0 (filter some? row-clues)) b (reduce + 0 (filter some? col-clues))]
    (vec (filter (fn [k] (and (<= a (* 20 k) (+ a 51)) (<= b (* 20 k) (+ b 51)))) (range 1 44)))))

(defn cell-bool [occupied i k] (nth occupied (+ (* i 3) (dec k))))

(defn weighted-sum [ctx occupied cells total]
  (.PbEq ctx (into-array (vec (for [i cells k [1 2 3]] (cell-bool occupied i k))))
         (into-array (vec (for [i cells k [1 2 3]] k))) total))

(defn add-coverage [ctx s occupied placements]
  (let [covering (atom {})]
    (doseq [[p placement] (map-indexed vector placements)]
      (let [b (z/boolean ctx (str "f" p)) k (:digit placement) cells (:cells placement)]
        (h/constrain s [(z/implies ctx b (h/all ctx (map (fn [i] (cell-bool occupied i k)) cells)))])
        (doseq [i cells] (swap! covering update [i k] (fn [xs] (conj (or xs []) b))))))
    (doseq [i (range 289) k [1 2 3]]
      (h/constrain s [(z/implies ctx (cell-bool occupied i k) (h/any ctx (get @covering [i k] [])))]))
    (doseq [i (range 289) a [1 2 3] b [1 2 3] :when (< a b)]
      (h/constrain s [(z/not ctx (h/all ctx [(cell-bool occupied i a) (cell-bool occupied i b)]))]))))

(defn add-sums [ctx s occupied]
  (doseq [r (range 17) :let [total (nth row-clues r)] :when total]
    (h/constrain s [(weighted-sum ctx occupied (range (* r 17) (* (inc r) 17)) total)]))
  (doseq [c (range 17) :let [total (nth col-clues c)] :when total]
    (h/constrain s [(weighted-sum ctx occupied (map (fn [r] (+ (* r 17) c)) (range 17)) total)]))
  (let [options (sum-options) choices (mapv (fn [k] (z/boolean ctx (str "region-sum" k))) options)
        ids (vec (mapcat identity regions))]
    (h/constrain s [(.PbEq ctx (into-array choices) (into-array (mapv (fn [_] 1) choices)) 1)])
    (doseq [[total chosen] (map vector options choices) region (range 20)]
      (h/constrain s [(z/implies ctx chosen
                                (weighted-sum ctx occupied (filter (fn [i] (= region (nth ids i))) (range 289)) total))]))))

(defn model-grid [ctx model occupied]
  (mapv (fn [i] (reduce + 0 (map (fn [k] (z/value model (z/ite ctx (cell-bool occupied i k) k 0))) [1 2 3]))) (range 289)))

(defn marginals [flat]
  {:rows (mapv (fn [r] (reduce + 0 (subvec flat (* r 17) (* (inc r) 17)))) (range 17))
   :cols (mapv (fn [c] (reduce + 0 (map (fn [r] (nth flat (+ (* r 17) c))) (range 17)))) (range 17))
   :regions (mapv (fn [k] (reduce + 0 (keep-indexed (fn [i v] (when (= k (get-in regions [(quot i 17) (mod i 17)])) v)) flat))) (range 20))})

(defn valid-cover? [flat placements]
  (let [covered (reduce (fn [seen {:keys [digit cells]}]
                          (if (every? (fn [i] (= digit (nth flat i))) cells) (into seen cells) seen)) #{} placements)]
    (every? (fn [i] (or (zero? (nth flat i)) (contains? covered i))) (range 289))))

(defn valid-grid? [flat placements]
  (let [sums (marginals flat)]
    (and (= 289 (count flat)) (every? (fn [x] (contains? #{0 1 2 3} x)) flat)
         (every? (fn [[given actual]] (or (nil? given) (= given actual))) (map vector row-clues (:rows sums)))
         (every? (fn [[given actual]] (or (nil? given) (= given actual))) (map vector col-clues (:cols sums)))
         (apply = (:regions sums)) (valid-cover? flat placements))))

(defn solve []
  (.then (z/context)
         (fn [ctx]
           (let [s (z/solver ctx 120000) placements (all-placements)
                 occupied (mapv (fn [i] (z/boolean ctx (str "cell" i))) (range 867))]
             (add-coverage ctx s occupied placements)
             (add-sums ctx s occupied)
             (.then (z/check s)
                    (fn [model]
                      (let [flat (model-grid ctx model occupied) areas (h/areas 17 flat) sums (marginals flat)]
                        (when-not (valid-grid? flat placements) (throw (js/Error. "F-square independent verification failed")))
                        {:status :solved :answer (reduce * 1 areas) :grid (mapv vec (partition 17 flat))
                         :areas areas :marginals sums :checks {:coverage true :marginal-sums true :equal-regions true}
                         :method "Pseudo-Boolean scaled F coverage CSP; all rotations/reflections and translations, no solved-board seed; missing sums inferred"})))))))
