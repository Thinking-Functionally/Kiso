(ns puzzles.y2018m12
  (:require [puzzles.solver :as z] [puzzles.early-csp :as e]
            [puzzles.recent-helpers :as h]))
(def info {:id "2018-12-block-party-2" :category :optimization :description "Minimize regional products using a counting lower bound and matching grid."})
(def regions [[0 1 1 2 2 3 3] [0 0 1 5 2 3 7] [4 4 5 5 6 7 7] [8 4 10 10 6 6 12]
              [8 8 9 10 11 12 12] [13 9 9 15 11 11 14] [13 13 15 15 15 14 14]])
(def pairs (vec (for [a (range 2 7) b (range (inc a) 7)] [a b])))
(defn lower-model [ctx]
  (let [s (z/optimize ctx 120000) xs (e/vars ctx "count" (count pairs))]
    (e/bounded s xs 0 16) (e/put s [(z/eq (e/sum ctx xs) 16)])
    (doseq [v (range 2 31)]
      (let [terms (keep-indexed (fn [i [a b]] (when (or (= v a) (= v b) (= v (* a b))) (nth xs i))) pairs)]
        (e/put s [(z/le (e/sum ctx terms) 7)])))
    (let [objective (e/sum ctx (map (fn [x [a b]] (z/mul x (* a b))) xs pairs))]
      (.minimize s objective)
      {:solver s :counts xs :objective objective})))
(defn permutations [xs]
  (if (empty? xs) [[]]
      (mapcat (fn [x] (map (fn [tail] (vec (cons x tail))) (permutations (remove (fn [y] (= x y)) xs)))) xs)))

(defn region-pair [ctx cells r [a b]]
  (let [xs (mapv (fn [i] (nth cells i)) (e/region-cells regions r))
        values (if (= r 15) [1 a b (* a b)] [a b (* a b)])]
    (e/any ctx (map (fn [ordering] (e/all ctx (map z/eq xs ordering))) (permutations values)))))
(defn regional-maximum [ctx cells r i]
  (e/all ctx (map (fn [j] (z/ge (nth cells i) (nth cells j))) (e/region-cells regions r))))
(defn placement-options [ctx counts]
  (vec (for [r (range 16) p (range (count pairs)) :when (pos? (nth counts p))
             :let [[a b] (nth pairs p) cells (e/region-cells regions r)
                   values (if (= r 15) [1 a b (* a b)] [a b (* a b)])]
             ordering (permutations values)]
         {:region r :pair p :assignments (mapv vector cells ordering)
          :maximum (first (keep-indexed (fn [i v] (when (= v (* a b)) (nth cells i))) ordering))
          :chosen (z/boolean ctx (str "r" r "p" p "v" (apply str (map (fn [v] (str v "_")) ordering))))})))
(defn at-most-one [ctx options]
  (.PbLe ctx (into-array (vec options)) (into-array (mapv (fn [_] 1) options)) 1))
(defn placement-conflicts [ctx s options axis]
  (doseq [line (range 7) value (range 1 31)]
    (let [choices (keep (fn [option]
                          (when (some (fn [[i v]] (and (= v value) (= line (if (= axis :row) (quot i 7) (mod i 7)))))
                                      (:assignments option))
                            (:chosen option))) options)]
      (when (> (count choices) 1) (e/put s [(at-most-one ctx choices)])))))

(defn upper-model [ctx counts]
  (let [s (z/solver ctx 240000) options (placement-options ctx counts)
        maxima (mapv (fn [i] (e/any ctx (map :chosen (filter (fn [o] (= i (:maximum o))) options)))) (range 49))]
    (doseq [r (range 16)]
      (e/put s [(e/exactly ctx (mapv :chosen (filter (fn [o] (= r (:region o))) options)) 1)]))
    (doseq [p (range (count pairs)) :when (pos? (nth counts p))]
      (e/put s [(e/exactly ctx (mapv :chosen (filter (fn [o] (= p (:pair o))) options)) (nth counts p))]))
    (placement-conflicts ctx s options :row) (placement-conflicts ctx s options :column)
    (doseq [i (range 49) j (h/neighbours 7 i) :when (< i j)]
      (e/put s [(z/not ctx (e/all ctx [(nth maxima i) (nth maxima j)]))]))
    {:solver s
     :cells (mapv (fn [i]
                    (e/sum ctx (keep (fn [o]
                                       (when-let [entry (first (filter (fn [[j _]] (= i j)) (:assignments o)))]
                                         (z/ite ctx (:chosen o) (second entry) 0))) options)))
                  (range 49))}))
(defn score [board]
  (let [xs (vec (mapcat identity board))]
    (reduce + 0 (map (fn [r] (apply max (map (fn [i] (nth xs i)) (e/region-cells regions r)))) (range 16)))))
(defn realize-upper
  ([ctx lower-model-value] (realize-upper ctx lower-model-value 0))
  ([ctx lower-model-value rejected]
   (let [{:keys [counts objective solver]} lower-model-value]
     (.then (z/check solver)
            (fn [m]
              (let [ks (mapv (fn [x] (z/value m x)) counts)
                    bound (z/value m objective)
                    upper (upper-model ctx ks)]
                (.then (z/check (:solver upper))
                       (fn [model]
                         (assoc (e/result model (:cells upper) 7 score)
                                :lower-bound bound :pair-counts ks :rejected-histograms rejected
                                :method :matching-lower-and-upper-bounds))
                       (fn [error]
                         (if (and (= "UNSAT" (.-code error)) (< rejected 256))
                           (do (e/put solver [(e/any ctx (map z/ne counts ks))])
                               (realize-upper ctx lower-model-value (inc rejected)))
                           (throw error))))))))))
(defn solve []
  (.then (z/context) (fn [ctx] (realize-upper ctx (lower-model ctx)))))
