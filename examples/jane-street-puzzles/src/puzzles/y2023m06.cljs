(ns puzzles.y2023m06 (:require [puzzles.solver :as z] [puzzles.middle-constraints :as h]))

(def info {:id "2023-06-hooks-9" :category :constraint-search
           :description "Search the source's manually supplied hook configuration using exact run GCD constraints."})
(def row-gcd [55 1 6 1 24 3 6 7 2])
(def col-gcd [5 1 6 1 8 1 22 7 8])
;; The explicitly enabled input configuration in the Python source, not a filled solution.
(def configuration [[0 5] [2 8] [2 7] [0 9] [1 6] [0 4] [0 3] [2 2] [0 1]])

(defn hook-cells [[top left bottom right] [orientation digit]]
  (let [up (or (= orientation 0) (= orientation 3))
        west (< orientation 2)
        r (if up top (dec bottom)) c (if west left (dec right))]
    {:cells (vec (set (concat (map (fn [j] (+ (* r 9) j)) (range left right))
                              (map (fn [i] (+ (* i 9) c)) (range top bottom)))))
     :digit digit
     :bounds [(if up (inc top) top) (if west (inc left) left)
              (if up bottom (dec bottom)) (if west right (dec right))]}))

(defn hooks []
  (loop [bounds [0 0 9 9] remaining configuration result []]
    (if (empty? remaining) result
      (let [hook (hook-cells bounds (first remaining))]
        (recur (:bounds hook) (rest remaining) (conj result hook))))))

(defn patterns [digits target]
  (vec (filter (fn [mask] (= target (h/mask-gcd digits mask))) (range 1 512))))

(defn line-constraint [ctx cells allowed]
  (h/any ctx (map (fn [mask]
                   (h/all ctx (map-indexed (fn [j cell]
                                            (if (pos? (bit-and mask (bit-shift-left 1 j))) cell (z/not ctx cell))) cells))) allowed)))

(defn add-cut [ctx s occupied adj part]
  (let [remove-cell (map (fn [i] (z/not ctx (nth occupied i))) part)
        add-boundary (map (fn [i] (nth occupied i)) (h/boundary adj part))]
    (h/assert-all s [(h/any ctx (concat remove-cell add-boundary))])))

(defn result [filled digits adj cuts]
  (let [values (mapv (fn [i] (if (nth filled i) (nth digits i) 0)) (range 81))
        blanks (vec (keep-indexed (fn [i b] (when-not b i)) filled))
        areas (mapv count (h/components adj blanks))]
    {:status :solved :answer (reduce * 1 areas) :grid (h/grid values 9)
     :configuration configuration :areas areas
     :checks {:connected true :connectivity-cuts cuts :row-gcd row-gcd :col-gcd col-gcd}
     :method "Source's manual hook input; exhaustive line masks, cardinalities, and lazy connectivity cuts"}))

(defn finish [ctx s occupied digits cuts]
  (.then (z/check s)
         (fn [m]
           (let [filled (mapv (fn [b] (= "true" (.toString (.eval m b true)))) occupied)
                 positive (vec (keep-indexed (fn [i b] (when b i)) filled))
                 adj (h/adjacency 9 9) parts (h/components adj positive)]
             (if (= 1 (count parts))
               (result filled digits adj cuts)
               (do (doseq [part parts] (add-cut ctx s occupied adj part))
                   (finish ctx s occupied digits (+ cuts (count parts)))))))))

(defn model [ctx]
  (let [s (z/solver ctx 120000) hs (hooks)
        digits (reduce (fn [xs hook] (reduce (fn [ys i] (assoc ys i (:digit hook))) xs (:cells hook))) (vec (repeat 81 0)) hs)
        occupied (mapv (fn [i] (z/boolean ctx (str "filled" i))) (range 81))]
    (doseq [hook hs]
      (let [cells (mapv (fn [i] (nth occupied i)) (:cells hook))]
        (h/assert-all s [(.PbEq ctx (into-array cells) (into-array (mapv (fn [_] 1) cells)) (:digit hook))])))
    (doseq [r (range 8) c (range 8)]
      (h/assert-all s [(h/any ctx (map (fn [i] (z/not ctx (nth occupied i))) [(+ (* r 9) c) (+ (* r 9) c 1) (+ (* (inc r) 9) c) (+ (* (inc r) 9) c 1)]))]))
    (doseq [i (range 9)]
      (let [row (mapv (fn [j] (+ (* i 9) j)) (range 9))
            col (mapv (fn [j] (+ (* j 9) i)) (range 9))]
        (doseq [[indices target] [[row (nth row-gcd i)] [col (nth col-gcd i)]]]
          (h/assert-all s [(line-constraint ctx (mapv (fn [j] (nth occupied j)) indices)
                                           (patterns (mapv (fn [j] (nth digits j)) indices) target))]))))
    (finish ctx s occupied digits 0)))

(defn solve [] (.then (z/context) model))
