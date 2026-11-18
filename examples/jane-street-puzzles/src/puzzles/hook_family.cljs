(ns puzzles.hook-family
  (:require [puzzles.solver :as z] [puzzles.recent-helpers :as h]))

(defn cardinality [ctx s bs total]
  (h/constrain s [(.PbEq ctx (into-array (vec bs))
                           (into-array (mapv (fn [_] 1) bs)) total)]))

(defn lines [n side k]
  (let [indices (if (< (mod (inc side) 4) 2) (range n) (reverse (range n)))]
    (mapv (fn [j] (if (even? side) (+ (* k n) j) (+ (* j n) k))) indices)))

(defn values-at [xs indices] (mapv (fn [i] (nth xs i)) indices))

(defn givens [s xs grid]
  (doseq [[i v] (map-indexed vector (vec (mapcat identity grid)))]
    (when (pos? v) (h/constrain s [(z/eq (nth xs i) v)]))))

(defn no-squares [ctx s xs n]
  (doseq [i (range (dec n)) j (range (dec n))]
    (h/constrain s [(h/any ctx (map (fn [k] (z/eq (nth xs k) 0))
                                   [(+ (* i n) j) (+ (* i n) j 1)
                                    (+ (* (inc i) n) j) (+ (* (inc i) n) j 1)]))])))

(defn neighbor-fill [ctx s xs n]
  (doseq [i (range (* n n))]
    (h/constrain s [(z/implies ctx (z/gt (nth xs i) 0)
                              (h/any ctx (map (fn [j] (z/gt (nth xs j) 0)) (h/neighbours n i))))])))

(defn block-model [ctx s xs flat]
  (h/constrain s [(h/any ctx (map (fn [x v] (z/ne x v)) xs flat))]))

(defn connected-model [ctx s xs n]
  (.then (z/check s)
         (fn [model]
           (let [flat (mapv (fn [x] (z/value model x)) xs)]
             (if (h/connected? n flat) model
                 (do (block-model ctx s xs flat) (connected-model ctx s xs n)))))))

(defn grid-result [model xs n]
  (let [grid (h/model-grid model xs n) flat (vec (mapcat identity grid)) areas (h/areas n flat)]
    {:status :solved :answer (h/product areas) :grid grid :areas areas
     :checks {:connected (h/connected? n flat)}}))

(defn region-sums [ctx s xs regions target]
  (let [flat (vec (mapcat identity regions))]
    (doseq [r (distinct flat)]
      (h/constrain s [(z/eq (h/zsum ctx (keep-indexed (fn [i v] (when (= r v) (nth xs i))) flat)) target)]))))

(defn hooks [ctx fixed?]
  (let [p (h/hooks ctx 9 false) s (:solver p)]
    (.set s "timeout" 180000)
    (h/constrain s [(z/eq (nth (:orientations p) 8) 0)
                    (z/eq (nth (:digits p) 8) 1) (z/eq (nth (:digits p) 7) 2)])
    (doseq [[k d] (map-indexed vector (:digits p))]
      (h/constrain s [(z/le d (min 9 (dec (* 2 (- 9 k)))))]))
    (when fixed?
      (h/constrain s (map-indexed (fn [k d] (z/eq d (- 9 k))) (:digits p))))
    (neighbor-fill ctx s (:cells p) 9)
    p))

(defn finish-hooks [ctx p]
  (.then (connected-model ctx (:solver p) (:cells p) 9)
         (fn [model]
           (assoc (grid-result model (:cells p) 9)
                  :orientations (mapv (fn [o] (z/value model o)) (:orientations p))
                  :hook-digits (mapv (fn [d] (z/value model d)) (:digits p))))))

(defn sub-line [xs n a b side k]
  (mapv (fn [j]
          (nth xs (if (zero? side)
                    (+ (* (+ a k) n) b j)
                    (+ (* (+ a j) n) b k)))) (range 7)))

(defn twenty-rules [ctx s xs n a b]
  (let [indices (vec (for [i (range a (+ a 7)) j (range b (+ b 7))] (+ (* i n) j)))
        cells (values-at xs indices)]
    (doseq [d (range 1 8)] (cardinality ctx s (map (fn [x] (z/eq x d)) cells) d))
    (doseq [side [0 1] k (range 7)]
      (let [line (sub-line xs n a b side k)]
        (h/constrain s [(z/eq (h/zsum ctx line) 20)])
        (cardinality ctx s (map (fn [x] (z/gt x 0)) line) 4)))))

(defn views [ctx s xs n clues]
  (doseq [side (range 4) k (range n) :let [v (get-in clues [side k])]
          :when (pos? v)]
    (let [line (values-at xs (lines n side k))]
      (if (> v 7) (h/constrain s [(z/eq (h/zsum ctx line) v)])
          (h/first-seen ctx s line v)))))

(defn twenty-board [ctx grid clues]
  (let [s (z/solver ctx 180000) xs (h/variables ctx "x" 49)]
    (h/bounds s xs 0 7)
    (givens s xs grid)
    (twenty-rules ctx s xs 7 0 0)
    (no-squares ctx s xs 7)
    (views ctx s xs 7 clues)
    (.then (connected-model ctx s xs 7) (fn [model] (h/model-grid model xs 7)))))

;; Separate AST managers prevent retired boards' finalizers racing a new async check.
(defn next-twenty-board [results grid clues]
  (.then (z/context)
         (fn [ctx]
           (.then (twenty-board ctx grid clues) (fn [solution] (conj results solution))))))

(defn twenty-four [grids clues]
  (.then (reduce (fn [promise k]
                   (.then promise (fn [results] (next-twenty-board results (nth grids k) (nth clues k)))))
                 (js/Promise.resolve []) (range 4))
         (fn [results]
           (let [flats (mapv (fn [g] (vec (mapcat identity g))) results)
                 totals (apply mapv + flats)]
             {:status :solved :answer (h/sum (map h/square totals)) :grids results
              :checks {:connected (every? (fn [g] (h/connected? 7 g)) flats)}}))))

(def knight-directions [[-2 -1] [-2 1] [-1 -2] [-1 2] [1 -2] [1 2] [2 -1] [2 1]])

(defn knight-neighbors [n i]
  (let [r (quot i n) c (mod i n)]
    (vec (keep (fn [[a b]]
                 (let [x (+ r a) y (+ c b)]
                   (when (and (<= 0 x) (< x n) (<= 0 y) (< y n)) (+ (* x n) y))))
               knight-directions))))

(defn gcd [a b]
  (loop [x a y b] (if (zero? y) x (recur y (mod x y)))))

(defn finish-run [kind total run]
  (case kind 0 (+ total run) 1 (gcd total run) 2 (* total run)))

(defn line-score [digits pattern kind reverse?]
  (loop [j 0 run 0 total (if (= kind 2) 1 0) seen? false]
    (if (= j 9)
      (if (pos? run) (finish-run kind total run) (if seen? total 0))
      (let [k (if reverse? (- 8 j) j) filled? (pos? (bit-and pattern (bit-shift-left 1 k)))
            d (aget digits k)]
        (if filled?
          (recur (inc j) (if (zero? kind) (* (if (zero? run) 1 run) d) (+ (* 10 run) d)) total true)
          (recur (inc j) 0 (if (pos? run) (finish-run kind total run) total) seen?))))))

(defn patterns-for [cache hooks indices specs]
  (let [digits (.map indices (fn [i] (aget hooks i))) key (str (.join digits ",") specs)]
    (if (.has cache key) (.get cache key)
        (let [patterns (array)]
          (dotimes [p 512]
            (when (every? (fn [[kind target reverse?]] (= target (line-score digits p kind reverse?))) specs)
              (.push patterns p)))
          (.set cache key patterns)
          patterns))))

(defn revise-line! [domains indices patterns]
  (let [on (reduce (fn [mask j] (if (= (aget domains (aget indices j)) 2) (bit-or mask (bit-shift-left 1 j)) mask)) 0 (range 9))
        off (reduce (fn [mask j] (if (= (aget domains (aget indices j)) 1) (bit-or mask (bit-shift-left 1 j)) mask)) 0 (range 9))]
    (loop [k 0 union 0 intersection 511 found? false]
      (if (= k (.-length patterns))
        (if-not found? -1
          (reduce (fn [changed j]
                    (let [bit (bit-shift-left 1 j) i (aget indices j)
                          v (cond (zero? (bit-and union bit)) 1 (pos? (bit-and intersection bit)) 2 :else 3)]
                      (if (and (not= v 3) (not= (aget domains i) v))
                        (do (aset domains i v) 1) changed))) 0 (range 9)))
        (let [p (aget patterns k)]
          (if (and (= (bit-and p on) on) (zero? (bit-and p off)))
            (recur (inc k) (bit-or union p) (bit-and intersection p) true)
            (recur (inc k) union intersection found?)))))))

(defn revise-group! [domains indices digit]
  (let [filled (.filter indices (fn [i] (= (aget domains i) 2)))
        unknown (.filter indices (fn [i] (= (aget domains i) 3)))
        needed (- digit (.-length filled))]
    (cond
      (or (neg? needed) (> needed (.-length unknown))) -1
      (zero? (.-length unknown)) 0
      (or (zero? needed) (= needed (.-length unknown)))
      (do (.forEach unknown (fn [i] (aset domains i (if (zero? needed) 1 2)))) 1)
      :else 0)))

(def square-indices
  (mapv (fn [[i j]] (into-array [(+ (* i 9) j) (+ (* i 9) j 1)
                                 (+ (* (inc i) 9) j) (+ (* (inc i) 9) j 1)]))
        (for [i (range 8) j (range 8)] [i j])))

(defn revise-square! [domains indices]
  (let [filled (.filter indices (fn [i] (= (aget domains i) 2)))
        unknown (.filter indices (fn [i] (= (aget domains i) 3)))]
    (cond (= (.-length filled) 4) -1
          (and (= (.-length filled) 3) (= (.-length unknown) 1))
          (do (aset domains (aget unknown 0) 1) 1)
          :else 0)))

(defn propagate-domains [domains tables groups squares?]
  (loop []
    (let [changes (concat (map (fn [[indices patterns]] (revise-line! domains indices patterns)) tables)
                          (map (fn [[indices digit]] (revise-group! domains indices digit)) groups)
                          (when squares? (map (fn [indices] (revise-square! domains indices)) square-indices)))
          state (reduce (fn [a b] (bit-or a b)) 0 changes)]
      (cond (neg? state) nil (zero? state) domains :else (recur)))))

(defn full-domain-grid [hooks domains]
  (mapv (fn [i] (if (= (aget domains i) 2) (aget hooks i) 0)) (range 81)))

(defn occupancy-search [hooks domains tables groups squares?]
  (when-let [ds (propagate-domains domains tables groups squares?)]
    (let [unknown (first (for [j (reverse (range 9)) i (range 9)
                               :let [k (+ (* i 9) j)] :when (= (aget ds k) 3)] k))]
      (if (nil? unknown)
        (let [flat (full-domain-grid hooks ds)] (when (h/connected? 9 flat) flat))
        (some (fn [v]
                (let [copy (.slice ds)]
                  (aset copy unknown v)
                  (occupancy-search hooks copy tables groups squares?))) [2 1])))))

(defn hook-indices [a b size o]
  (let [row (if (or (= o 0) (= o 3)) a (+ a size -1))
        col (if (or (= o 0) (= o 1)) b (+ b size -1))]
    {:row row :col col
     :indices (into-array (vec (distinct (concat (map (fn [j] (+ (* row 9) j)) (range b (+ b size)))
                                                 (map (fn [i] (+ (* i 9) col)) (range a (+ a size)))))))}))

(defn completed-tables [cache hooks specs row col]
  (keep (fn [[axis k]]
          (let [constraints (get-in specs [axis k])]
            (when (seq constraints)
              (let [indices (into-array (lines 9 axis k))]
                [indices (patterns-for cache hooks indices constraints)])))) [[0 row] [1 col]]))

(defn orientation-search [cache specs squares? deadline state a b size]
  (when (> (js/Date.now) deadline) (throw (js/Error. "Hook DFS exceeded its 600-second budget")))
  (if (zero? size)
    (when-let [flat (occupancy-search (:hooks state) (:domains state) (:tables state) (:groups state) squares?)]
      {:flat flat :orientations (:orientations state)})
    (some (fn [o]
            (let [hook (hook-indices a b size o) hooks (.slice (:hooks state)) domains (.slice (:domains state))]
              (.forEach (:indices hook) (fn [i] (aset hooks i size)))
              (let [tables (into (:tables state) (completed-tables cache hooks specs (:row hook) (:col hook)))
                    groups (conj (:groups state) [(:indices hook) size])]
                (when (propagate-domains domains tables groups squares?)
                  (orientation-search cache specs squares? deadline
                                      {:hooks hooks :domains domains :tables tables :groups groups
                                       :orientations (conj (:orientations state) o)}
                                      (+ a (if (or (= o 0) (= o 3)) 1 0))
                                      (+ b (if (or (= o 0) (= o 1)) 1 0)) (dec size))))))
          (if (= size 1) [0] [3 2 1 0]))))

(defn scored-hooks [specs squares?]
  (let [state {:hooks (js/Int8Array. 81) :domains (.fill (js/Int8Array. 81) 3)
               :tables [] :groups [] :orientations []}
        result (orientation-search (js/Map.) specs squares? (+ (js/Date.now) 600000) state 0 0 9)]
    (when-not result (throw (js/Error. "No hook solution")))
    (let [flat (:flat result) areas (h/areas 9 flat)]
      {:status :solved :answer (h/product areas) :grid (mapv vec (partition 9 flat)) :areas areas
       :orientations (:orientations result) :hook-digits [9 8 7 6 5 4 3 2 1]
       :method :finite-domain-dfs :checks {:connected (h/connected? 9 flat)}})))

(defn reachable-layers [n start steps]
  (loop [layers [#{start}] k 0]
    (if (= k steps) layers
        (recur (conj layers (set (mapcat (fn [i] (knight-neighbors n i)) (peek layers)))) (inc k)))))

(defn knight-domains [n steps grid]
  (let [givens (keep-indexed (fn [i v] (when (pos? v) [i v])) (vec (mapcat identity grid)))
        walks (mapv (fn [[i v]] [v (reachable-layers n i steps)]) givens)]
    (mapv (fn [k]
            (set (filter (fn [i]
                           (and (every? (fn [[v layers]] (contains? (nth layers (js/Math.abs (- k v))) i)) walks)
                                (every? (fn [[j v]] (or (= k v) (not= i j))) givens)))
                         (range (* n n))))) (range 1 (inc steps)))))

(defn boolean-knight-domains [ctx n domains]
  (let [steps (count domains) s (z/solver ctx 180000) xs (h/variables ctx "x" (* n n))
        rows (mapv (fn [k] (into {} (map (fn [i] [i (z/boolean ctx (str "q" k "_" i))]) (nth domains k)))) (range steps))
        occupied (mapv (fn [i] (z/boolean ctx (str "filled" i))) (range (* n n)))]
    (doseq [row rows] (cardinality ctx s (vals row) 1))
    (doseq [i (range (* n n))]
      (let [entries (vec (keep-indexed (fn [k row] (when-let [q (get row i)] [(inc k) q])) rows))
            qs (mapv second entries)]
        (when (seq qs)
          (h/constrain s [(.PbLe ctx (into-array qs) (into-array (mapv (fn [_] 1) qs)) 1)]))
        (h/constrain s [(z/iff (nth occupied i) (h/any ctx qs))
                        (z/eq (nth xs i) (h/zsum ctx (map (fn [[k q]] (z/ite ctx q k 0)) entries)))])))
    (doseq [k (range steps) delta [-1 1] :let [step-index (+ k delta)] :when (<= 0 step-index (dec steps))
            [i q] (nth rows k)]
      (h/constrain s [(z/implies ctx q (h/any ctx (keep (fn [j] (get (nth rows step-index) j)) (knight-neighbors n i))))]))
    {:solver s :cells xs :domains domains :positions rows :occupied occupied}))

(defn boolean-knight [ctx n steps grid]
  (boolean-knight-domains ctx n (knight-domains n steps grid)))

(defn intersect-set [a b] (set (filter (fn [x] (contains? b x)) a)))

(defn path-arc-pass [n domains reverse?]
  (let [order (if reverse? (reverse (range (dec (count domains)))) (range 1 (count domains)))
        delta (if reverse? 1 -1)]
    (reduce (fn [ds k]
              (let [reachable (set (mapcat (fn [i] (knight-neighbors n i)) (nth ds (+ k delta))))]
                (assoc ds k (intersect-set (nth ds k) reachable)))) domains order)))

(defn path-arc [n domains]
  (loop [ds domains]
    (let [next (path-arc-pass n (path-arc-pass n ds false) true)]
      (if (= ds next) ds (recur next)))))
