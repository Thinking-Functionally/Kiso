(ns puzzles.early-csp
  (:require [puzzles.solver :as z]
            [puzzles.recent-helpers :as h]))

(defn all [ctx xs] (z/and ctx (into-array (vec xs))))
(defn any [ctx xs] (z/or ctx (into-array (vec xs))))
(defn sum [ctx xs] (z/sum ctx (into-array (vec xs))))
(defn put [s xs] (z/assert s (into-array (vec xs))))
(defn vars [ctx prefix n] (mapv (fn [i] (z/integer ctx (str prefix i))) (range n)))
(defn bounded [s xs lo hi]
  (put s (mapcat (fn [x] [(z/ge x lo) (z/le x hi)]) xs)))
(defn exactly [ctx xs n]
  (.PbEq ctx (into-array (vec xs)) (into-array (mapv (fn [_] 1) xs)) n))
(defn different [ctx xs] (z/distinct ctx (into-array (vec xs))))
(defn rows [n xs] (mapv vec (partition n xs)))
(defn columns [n xs]
  (mapv (fn [j] (mapv (fn [i] (nth xs (+ (* i n) j))) (range n))) (range n)))
(defn region-cells [regions r]
  (vec (keep-indexed (fn [i x] (when (= r x) i)) (vec (mapcat identity regions)))))
(defn givens [s xs board]
  (doseq [[x v] (map vector xs (mapcat identity board))]
    (when (pos? v) (put s [(z/eq x v)]))))
(defn grid [model xs n] (rows n (mapv (fn [x] (z/value model x)) xs)))
(defn result [model xs n answer]
  (let [board (grid model xs n)]
    {:status :solved :grid board :answer (answer board)}))
(defn areas [board] (h/areas (count board) (vec (mapcat identity board))))
(defn area-product [board] (reduce * 1 (areas board)))
(defn connected? [board] (h/connected? (count board) (vec (mapcat identity board))))
(defn no-squares [ctx s n xs]
  (doseq [i (range (dec n)) j (range (dec n))]
    (put s [(any ctx (map (fn [k] (z/eq (nth xs k) 0))
                          [(+ (* i n) j) (+ (* i n) j 1)
                           (+ (* (inc i) n) j) (+ (* (inc i) n) j 1)]))])))
(defn connected [ctx s n xs]
  (h/add-connected ctx s n xs (fn [i] (z/eq (nth xs i) 1))))
(defn multiplicities [ctx s xs n]
  (doseq [d (range 1 (inc n))]
    (put s [(exactly ctx (mapv (fn [x] (z/eq x d)) xs) d)])))
(defn knight-neighbours [n i]
  (let [r (quot i n) c (mod i n)]
    (vec (for [[dr dc] [[-2 -1] [-2 1] [-1 -2] [-1 2] [1 -2] [1 2] [2 -1] [2 1]]
               :let [a (+ r dr) b (+ c dc)]
               :when (and (<= 0 a) (< a n) (<= 0 b) (< b n))]
           (+ (* a n) b)))))
(defn knight-path [ctx s n xs length regions]
  (bounded s xs 0 length)
  (doseq [k (range 1 (inc length))]
    (put s [(exactly ctx (mapv (fn [x] (z/eq x k)) xs) 1)]))
  (doseq [i (range (* n n))]
    (let [x (nth xs i)
          js (vec (filter (fn [j] (or (nil? regions) (not= (nth regions i) (nth regions j))))
                          (knight-neighbours n i)))
          moves (mapv (fn [j] (z/eq (z/add x 1) (nth xs j))) js)]
      (put s [(z/implies ctx (all ctx [(z/ne x 0) (z/ne x length)])
                           (if (empty? moves) false (exactly ctx moves 1)))]))))
(defn nearest-distance [n i j]
  (let [dr (js/Math.abs (- (quot i n) (quot j n)))
        dc (js/Math.abs (- (mod i n) (mod j n)))]
    (if (or (zero? dr) (zero? dc)) (+ dr dc) 1000)))
(defn block-answer [regions board]
  (let [rs (vec (mapcat identity regions)) n (count board) xs (vec (mapcat identity board))]
    (reduce + 0
            (for [r (range (inc (apply max rs)))]
              (apply max (for [i (range n)]
                           (h/number-from (for [j (range n) :let [k (+ (* i n) j)] :when (= r (nth rs k))]
                                            (nth xs k)))))))))
(defn block-model [ctx regions givens-board]
  (let [n (count regions) rs (vec (mapcat identity regions))
        s (z/solver ctx 120000) xs (vars ctx "x" (* n n))
        sizes (mapv (fn [r] (count (region-cells regions r))) (range (inc (apply max rs))))]
    (givens s xs givens-board)
    (doseq [r (range (count sizes))]
      (let [vs (mapv (fn [i] (nth xs i)) (region-cells regions r))]
        (bounded s vs 1 (nth sizes r)) (put s [(different ctx vs)])))
    (doseq [i (range (* n n)) k (range 1 (inc (nth sizes (nth rs i))))]
      (let [close (filter (fn [j] (< 0 (nearest-distance n i j) k)) (range (* n n)))
            perimeter (filter (fn [j] (= k (nearest-distance n i j))) (range (* n n)))]
        (put s [(z/implies ctx (z/eq (nth xs i) k)
                             (all ctx (cons (any ctx (map (fn [j] (z/eq (nth xs j) k)) perimeter))
                                            (map (fn [j] (z/ne (nth xs j) k)) close))))])))
    {:solver s :cells xs}))
(defn hooks-model [ctx n squares?]
  (let [s (z/solver ctx 120000) xs (vars ctx "x" (* n n)) os (vars ctx "o" n)]
    (bounded s xs 0 n) (bounded s os 0 3) (multiplicities ctx s xs n)
    (doseq [i (range n) j (range n) k (range n)]
      (let [x (nth xs (+ (* i n) j))]
        (put s [(z/implies ctx (h/hook-membership ctx os n k i j)
                             (any ctx [(z/eq x 0) (z/eq x (- n k))]))])))
    (when squares? (no-squares ctx s n xs) (connected ctx s n xs))
    {:solver s :cells xs :orientations os}))
(defn assignment-product [board]
  (let [n (count board) limit (bit-shift-left 1 n) best (js/Array. limit)]
    (.fill best 0) (aset best 0 1)
    (doseq [mask (range limit)]
      (let [row (loop [m mask k 0]
                  (if (zero? m) k (recur (bit-and m (dec m)) (inc k))))]
        (when (< row n)
          (doseq [j (range n) :when (zero? (bit-and mask (bit-shift-left 1 j)))]
            (let [next (bit-or mask (bit-shift-left 1 j)) v (* (aget best mask) (get-in board [row j]))]
              (when (> v (aget best next)) (aset best next v)))))))
    (aget best (dec limit))))
(defn visible-product [ctx line clue]
  (any ctx
       (for [l (range (count line)) k (range l)]
         (all ctx
              (concat (map (fn [x] (z/eq x 0)) (concat (take k line) (take (- l k 1) (drop (inc k) line))))
                      [(any ctx (for [a (range 1 10) :when (and (zero? (mod clue a)) (<= (quot clue a) 9))]
                                  (all ctx [(z/eq (nth line k) a) (z/eq (nth line l) (quot clue a))])))])))))

(defn knight-domains [n length fixed]
  (let [occupied (set (map first fixed))
        by-step (into {} (map (fn [[i k]] [k i]) fixed))
        initial (mapv (fn [k] (if (contains? by-step k) #{(get by-step k)}
                                 (set (remove (fn [i] (contains? occupied i)) (range (* n n))))))
                      (range 1 (inc length)))]
    (loop [domains initial]
      (let [next (mapv (fn [k]
                         (set (filter (fn [i]
                                        (let [ns (knight-neighbours n i)]
                                          (and (or (zero? k) (some (fn [j] (contains? (nth domains (dec k)) j)) ns))
                                               (or (= k (dec length)) (some (fn [j] (contains? (nth domains (inc k)) j)) ns)))))
                                      (nth domains k))))
                       (range length))]
        (if (= domains next) domains (recur next))))))
(defn restrict-knight [ctx s xs domains]
  (doseq [i (range (count xs))]
    (let [steps (keep-indexed (fn [k cells] (when (contains? cells i) (inc k))) domains)]
      (put s [(any ctx (cons (z/eq (nth xs i) 0) (map (fn [k] (z/eq (nth xs i) k)) steps)))]))))

(defn subsets [xs k]
  (cond (zero? k) [[]]
        (or (neg? k) (< (count xs) k)) []
        :else (concat (map (fn [tail] (vec (cons (first xs) tail))) (subsets (rest xs) (dec k)))
                      (subsets (rest xs) k))))
(defn hook-line-options [labels removed corner digit k]
  (let [eligible (filter (fn [i] (and (not= i removed) (>= (nth labels i) digit))) (range (count labels)))]
    (subsets eligible (- k corner))))
(defn residual-labels [labels removed selected digit]
  (let [filled (set selected)]
    (vec (for [i (range (count labels)) :when (not= i removed)]
           (- (nth labels i) (if (contains? filled i) digit 0))))))
(defn hook-direction [o d]
  [(if (or (= o 0) (= o 3)) 0 (dec d))
   (if (or (= o 0) (= o 1)) 0 (dec d))])
(defn hook-candidates [state]
  (let [{:keys [row-labels col-labels row-ids col-ids cells orientations n]} state d (count row-labels)]
    (for [o (if (= d 1) [0] (range 4)) :let [[r c] (hook-direction o d)
                                                row (nth row-labels r) col (nth col-labels c)]
          :when (and (zero? (mod row d)) (zero? (mod col d)))
          :let [a (quot row d) b (quot col d) corner (- (+ a b) d)]
          :when (and (<= 0 corner) (<= corner 1))
          row-filled (hook-line-options col-labels c corner d a)
          col-filled (hook-line-options row-labels r corner d b)
          :let [rr (residual-labels row-labels r col-filled d)
                cc (residual-labels col-labels c row-filled d)]
          :when (every? (fn [v] (<= 0 v (* (dec d) (dec d)))) (concat rr cc))]
      {:row-labels rr :col-labels cc :n n
       :row-ids (vec (concat (take r row-ids) (drop (inc r) row-ids)))
       :col-ids (vec (concat (take c col-ids) (drop (inc c) col-ids)))
       :orientations (conj orientations o)
       :cells (reduce (fn [board [i j]] (assoc board (+ (* i n) j) d)) cells
                      (concat (map (fn [j] [(nth row-ids r) (nth col-ids j)]) row-filled)
                              (map (fn [i] [(nth row-ids i) (nth col-ids c)]) col-filled)
                              (when (= corner 1) [[(nth row-ids r) (nth col-ids c)]])))})))
(defn search-hook-state [state]
  (if (empty? (:row-labels state)) state
      (some search-hook-state (hook-candidates state))))
(defn search-sum-hooks [row-labels col-labels]
  (let [n (count row-labels)]
    (search-hook-state {:row-labels row-labels :col-labels col-labels :row-ids (vec (range n))
                        :col-ids (vec (range n)) :n n :cells (vec (repeat (* n n) 0)) :orientations []})))

(defn temporal-knight [ctx s n xs length fixed regions]
  (let [domains (knight-domains n length fixed)
        states (mapv (fn [k] (into {} (map (fn [i] [i (z/eq (nth xs i) (inc k))]) (nth domains k)))) (range length))]
    (restrict-knight ctx s xs domains)
    (doseq [step states] (put s [(exactly ctx (vec (vals step)) 1)]))
    (doseq [k (range length) i (nth domains k)]
      (let [js (filter (fn [j] (or (nil? regions) (not= (nth regions i) (nth regions j)))) (knight-neighbours n i))]
        (doseq [t [(dec k) (inc k)] :when (<= 0 t (dec length))]
          (put s [(z/implies ctx (get-in states [k i])
                               (any ctx (keep (fn [j] (get-in states [t j])) js)))]))))))
