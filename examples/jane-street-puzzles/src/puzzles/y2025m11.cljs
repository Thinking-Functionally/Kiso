(ns puzzles.y2025m11 (:require [puzzles.solver :as z] [puzzles.recent-helpers :as h] [puzzles.recent-hard :as q]))

(def info {:id "2025-11-shut-the-box" :category "constraint" :description "Search the arrow-constrained connected net and fold it injectively onto a cuboid, without fast-mode hints or supplied faces."})

(def clues [[1 11 4] [1 15 4] [2 7 5] [3 12 7] [3 14 5] [4 10 4] [4 13 7] [4 17 4] [5 6 4] [5 8 7] [6 7 9] [7 17 6] [8 2 7] [8 11 5] [9 14 5] [10 5 4] [10 7 7] [10 18 3] [13 3 5] [13 6 6] [13 9 2] [15 6 5] [17 12 5] [17 13 5] [18 8 4]])
(def arrows [[0 1 "→"] [0 8 "←↓"] [0 12 "↓"] [0 15 "↓"] [0 19 "←↓"] [1 4 "→"] [1 13 "←↓→"] [2 6 "→"] [2 9 "←↓→"] [2 18 "←↓↑"] [3 1 "↓"] [3 3 "↓→"] [4 0 "→"] [4 5 "↓→"] [4 15 "↑←→"] [5 11 "↓→"] [6 3 "↓"] [6 10 "←→"] [6 13 "↑↓←"] [6 16 "→"] [6 19 "←↓"] [7 1 "↓→"] [7 14 "←↓"] [8 5 "↑↓→"] [8 9 "↑↓←→"] [9 1 "↑→"] [9 12 "↑←→"] [9 16 "↓→"] [9 18 "↑↓←"] [10 1 "↑"] [10 3 "↑↓"] [11 8 "↑←→"] [11 10 "←→"] [11 14 "↑←→"] [11 17 "←↑"] [12 2 "↑→"] [12 5 "↑↓←→"] [12 18 "↑"] [13 0 "→"] [13 12 "←↑"] [13 16 "↑"] [14 8 "↑↓←"] [14 11 "↑↓"] [14 13 "↓"] [15 2 "↑→"] [15 4 "↑"] [15 9 "←↓"] [15 14 "←↓"] [15 19 "←"] [16 5 "↑"] [16 7 "↑→"] [16 16 "←"] [16 18 "←↑"] [17 1 "→"] [17 10 "↑↓←"] [18 4 "↑→"] [18 6 "→"] [18 14 "←↑"] [19 0 "→"] [19 4 "↑→"] [19 7 "→"] [19 11 "←"] [19 18 "←↑"]])
(def directions [[-1 0] [1 0] [0 -1] [0 1]])
(def symbols ["↑" "↓" "←" "→"])

(defn ray [r c [di dj]]
  (mapv (fn [k] (+ (* 20 (+ r (* k di))) c (* k dj)))
        (range 1 (inc (cond (= di -1) r (= di 1) (- 19 r) (= dj -1) c :else (- 19 c))))))

(defn king-cells [r c]
  (vec (for [i (range (max 0 (dec r)) (min 20 (+ r 2)))
             j (range (max 0 (dec c)) (min 20 (+ c 2)))] (+ (* 20 i) j))))

(defn arrow-expr [ctx xs r c text]
  (let [rays (mapv (fn [d] (ray r c d)) directions)
        wanted (mapv (fn [symbol] (.includes text symbol)) symbols)
        limit (apply min (keep-indexed (fn [d yes?] (when yes? (count (nth rays d)))) wanted))]
    (h/any ctx
           (for [distance (range 1 (inc limit))]
             (h/all ctx
                    (mapcat (fn [d]
                              (let [cells (nth rays d) chosen? (nth wanted d)]
                                (concat (map (fn [i] (z/eq (nth xs i) 0)) (take (if chosen? (dec distance) distance) cells))
                                        (when chosen? [(z/eq (nth xs (nth cells (dec distance))) 1)]))))
                            (range 4)))))))

(defn build-model [ctx]
  (let [s (z/solver ctx 180000) xs (h/variables ctx "inside" 400)]
    (h/bounds s xs 0 1)
    (doseq [[r c n] clues]
      (h/constrain s [(z/eq (nth xs (+ (* 20 r) c)) 1)
                      (z/eq (h/zsum ctx (map (fn [i] (nth xs i)) (king-cells r c))) n)]))
    (doseq [[r c text] arrows]
      (h/constrain s [(z/eq (nth xs (+ (* 20 r) c)) 0) (arrow-expr ctx xs r c text)]))
    {:solver s :cells xs :models (atom 0)}))

(defn padded [flat]
  (vec (for [r (range 22) c (range 22)]
         (if (or (= r 0) (= c 0) (= r 21) (= c 21)) 1 (- 1 (nth flat (+ (* 20 (dec r)) (dec c))))))))

(defn padded-exprs [ctx xs]
  (vec (for [r (range 22) c (range 22)]
         (if (or (= r 0) (= c 0) (= r 21) (= c 21)) (.val (.-Int ctx) 1)
             (z/sub (.val (.-Int ctx) 1) (nth xs (+ (* 20 (dec r)) (dec c))))))))

(defn v+ [a b] (mapv + a b))
(defn v- [a b] (mapv - a b))
(defn scale [a k] (mapv (fn [x] (* x k)) a))

(defn surface-step [dimensions [point u v normal] [dr dc]]
  (let [direction (v+ (scale u dc) (scale v dr)) next (v+ point (scale direction 2))]
    (if (every? true? (map (fn [x limit] (<= 0 x (* 2 limit))) next dimensions))
      [next u v normal]
      [(v- (v+ point direction) normal)
       (if (zero? dc) u (scale normal (- dc)))
       (if (zero? dr) v (scale normal (- dr))) direction])))

(defn surface-key [[point _ _ normal]] (str point "/" normal))

(defn fold-neighbor! [flat dimensions states used queue cell state next]
  (if (zero? (nth flat next)) true
      (let [dr (- (quot next 20) (quot cell 20)) dc (- (mod next 20) (mod cell 20))
            moved (surface-step dimensions state [dr dc]) key (surface-key moved)]
        (if (.has states next) (= moved (.get states next))
            (if (.has used key) false
                (do (.set states next moved) (.add used key) (.push queue next) true))))))

(defn fold-at [flat dimensions root initial]
  (let [states (js/Map.) used (js/Set.) queue (js/Array.)]
    (.set states root initial) (.add used (surface-key initial)) (.push queue root)
    (loop [head 0]
      (if (= head (.-length queue)) states
          (let [cell (aget queue head) state (.get states cell)
                valid? (every? (fn [next] (fold-neighbor! flat dimensions states used queue cell state next))
                               (h/neighbours 20 cell))]
            (when valid? (recur (inc head))))))))

(defn start-states [[a b c]]
  (let [faces [[a b c [0 0 1] [1 0 0] [0 1 0]] [b c a [1 0 0] [0 1 0] [0 0 1]] [c a b [0 1 0] [0 0 1] [1 0 0]]]]
    (for [[width height depth normal u v] faces
          i (range width) j (range height) rotation (range 4)
          :let [along-u (scale u (inc (* 2 i)))
                along-v (scale v (inc (* 2 j)))
                point (v+ (v+ along-u along-v) (scale normal (* 2 depth)))
                x (case rotation 0 u 1 v 2 (scale u -1) 3 (scale v -1))
                y (case rotation 0 v 1 (scale u -1) 2 (scale v -1) 3 u)]]
      [point x y normal])))

(defn dimensions-for [area]
  (vec (for [a (range 1 20) b (range a 20) c (range b 20)
             :when (= area (* 2 (+ (* a b) (* b c) (* c a))))] [a b c])))

(defn fold-net [flat]
  (let [area (h/sum flat) root (first (keep-indexed (fn [i x] (when (pos? x) i)) flat))]
    (some (fn [dimensions]
            (some (fn [initial]
                    (when-let [states (fold-at flat dimensions root initial)]
                      (when (= area (.-size states))
                        {:dimensions dimensions :states states})))
                  (start-states dimensions)))
          (dimensions-for area))))

(defn first-distance [flat r c direction]
  (inc (count (take-while (fn [i] (zero? (nth flat i))) (ray r c direction)))))

(defn validate-arrow [flat [r c text]]
  (q/require! (zero? (nth flat (+ (* 20 r) c))) "Arrow inside net")
  (let [distances (mapv (fn [d] (first-distance flat r c d)) directions)
        wanted (keep-indexed (fn [d symbol] (when (.includes text symbol) d)) symbols)
        distance (nth distances (first wanted))]
    (doseq [d (range 4)]
      (if (.includes text (nth symbols d))
        (q/require! (and (= distance (nth distances d)) (<= distance (count (ray r c (nth directions d))))) "Arrow nearest hit")
        (q/require! (or (> (nth distances d) distance) (> (nth distances d) (count (ray r c (nth directions d))))) "Unmarked direction too close")))))

(defn validate-net [flat]
  (q/require! (and (= 400 (count flat)) (every? (fn [x] (contains? #{0 1} x)) flat)) "Net dimensions/domain")
  (q/require! (h/connected? 20 flat) "Disconnected net")
  (q/require! (h/connected? 22 (padded flat)) "Net has an enclosed hole")
  (doseq [[r c n] clues]
    (q/require! (= 1 (nth flat (+ (* 20 r) c))) "Clue outside net")
    (q/require! (= n (h/sum (map (fn [i] (nth flat i)) (king-cells r c)))) "King neighborhood count"))
  (doseq [arrow arrows] (validate-arrow flat arrow))
  true)

(defn face-index [[_ _ _ normal]]
  (let [axis (first (keep-indexed (fn [i x] (when (not (zero? x)) i)) normal))]
    (+ (* 2 axis) (if (pos? (nth normal axis)) 1 0))))

(defn fold-result [_flat folding]
  (let [states (:states folding)
        embedding (mapv (fn [i] (when (.has states i) (.get states i))) (range 400))
        face-sums (reduce (fn [sums [r c value]]
                            (update sums (face-index (.get states (+ (* 20 r) c))) + value))
                          [0 0 0 0 0 0] clues)]
    {:dimensions (:dimensions folding) :embedding embedding :face-sums face-sums
     :answer (h/product face-sums)}))

(defn validate-surface-cell [flat dimensions embedding i]
  (let [[point u v normal] (nth embedding i)]
    (q/require! (and (= 1 (h/sum (map abs normal))) (= 1 (h/sum (map abs u))) (= 1 (h/sum (map abs v)))) "Surface axes")
    (doseq [axis (range 3)]
      (if (zero? (nth normal axis))
        (q/require! (and (odd? (nth point axis)) (< 0 (nth point axis) (* 2 (nth dimensions axis)))) "Surface center")
        (q/require! (= (nth point axis) (if (pos? (nth normal axis)) (* 2 (nth dimensions axis)) 0)) "Face plane")))
    (doseq [j (h/neighbours 20 i) :when (pos? (nth flat j))]
      (q/require! (= (nth embedding j) (surface-step dimensions (nth embedding i) [(- (quot j 20) (quot i 20)) (- (mod j 20) (mod i 20))])) "Fold edge inconsistency"))))

(defn validate-fold [flat dimensions embedding]
  (let [occupied (vec (keep-indexed (fn [i x] (when (pos? x) i)) flat))
        states (mapv (fn [i] (nth embedding i)) occupied)
        area (* 2 (+ (* (nth dimensions 0) (nth dimensions 1)) (* (nth dimensions 1) (nth dimensions 2)) (* (nth dimensions 2) (nth dimensions 0))))]
    (q/require! (= (count occupied) area (count (set (map surface-key states)))) "Surface cover is not bijective")
    (doseq [i occupied] (validate-surface-cell flat dimensions embedding i))
    true))

(defn search-net [ctx p outside]
  (.then (z/check (:solver p))
         (fn [model]
           (swap! (:models p) inc)
           (q/require! (<= @(:models p) 10000) "Net enumeration exceeded 10000 models")
           (let [flat (mapv (fn [x] (z/value model x)) (:cells p))
                 in? (h/connected? 20 flat) out? (h/connected? 22 (padded flat))]
             (if (and in? out?)
               (if-let [folding (fold-net flat)]
                 (do (validate-net flat) (fold-result flat folding))
                 (do (h/constrain (:solver p) [(z/not ctx (h/all ctx (map z/eq (:cells p) flat)))])
                     (search-net ctx p outside)))
               (do
                 (when-not in? (q/connected-cuts! ctx (:solver p) 20 (:cells p) flat pos?))
                 (when-not out? (q/connected-cuts! ctx (:solver p) 22 outside (padded flat) pos?))
                 (search-net ctx p outside)))))))

(defn solve-context [ctx]
  (let [p (build-model ctx) outside (padded-exprs ctx (:cells p))]
    (.then (search-net ctx p outside)
           (fn [result]
             (let [flat (mapv (fn [state] (if state 1 0)) (:embedding result))]
               (validate-fold flat (:dimensions result) (:embedding result))
               (merge result {:status :solved :grid (mapv vec (partition 20 flat)) :models @(:models p)
                              :checks {:clues true :arrows true :inside-connected true :outside-connected true :cuboid-surface-bijection true}
                              :method "exact connectivity cuts and exhaustive cuboid surface embeddings; no reference fast-mode facts"}))))))

(defn solve [] (.then (z/context) solve-context))
