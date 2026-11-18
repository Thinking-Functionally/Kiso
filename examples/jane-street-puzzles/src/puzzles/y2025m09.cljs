(ns puzzles.y2025m09 (:require [puzzles.solver :as z] [puzzles.recent-helpers :as h] [puzzles.recent-hard :as q]))

(def info {:id "2025-09-hooks-11" :category "constraint" :description "Connected nested hooks with exact pentomino cover, visibility and multiples-of-five sums."})

(def clues [[4 5] [12 4] [40 1] [68 8] [76 9]])
(def shapes [[[0 1] [0 2] [1 0] [1 1] [2 1]] [[0 0] [1 0] [2 0] [3 0] [3 1]] [[0 0] [0 1] [1 0] [1 1] [2 1]] [[0 1] [1 1] [2 0] [2 1] [3 0]] [[0 0] [0 1] [0 2] [1 1] [2 1]] [[0 0] [0 2] [1 0] [1 1] [1 2]] [[0 2] [1 2] [2 0] [2 1] [2 2]] [[0 2] [1 1] [1 2] [2 0] [2 1]] [[0 1] [1 0] [1 1] [1 2] [2 1]] [[0 1] [1 1] [2 0] [2 1] [3 1]] [[0 1] [0 2] [1 1] [2 0] [2 1]] [[0 0] [0 1] [0 2] [0 3] [0 4]]])
(def visibility {4 5 6 0 7 8 9 3 11 8 12 0})
(def digit-sights [[3 :column 2 true] [6 :row 3 false] [7 :column 6 false] [2 :row 5 true]])
(def pento-sights [[12 :row 0 false] [6 :row 0 true] [9 :row 3 true] [4 :row 5 false] [11 :row 8 false] [7 :row 8 true]])

(defn line [xs axis index reverse?]
  (let [values (if (= axis :row) (subvec xs (* 9 index) (* 9 (inc index)))
                   (mapv (fn [r] (nth xs (+ (* 9 r) index))) (range 9)))]
    (if reverse? (vec (reverse values)) values)))

(defn valid-placement? [type cells]
  (let [s (set cells) target (get visibility type)]
    (and (or (nil? target) (some (fn [i] (= target (quot i 9))) cells))
         (not-any? (fn [i] (and (< (quot i 9) 8) (< (mod i 9) 8)
                                (every? s [i (inc i) (+ i 9) (+ i 10)]))) cells))))

(defn placements []
  (vec (mapcat (fn [type]
                 (map (fn [cells] {:type type :cells cells})
                      (filter (fn [cells] (valid-placement? type cells)) (h/placements 9 (nth shapes (dec type))))))
               (range 1 13))))

(defn shell-cells [top left bottom right o]
  (let [row (if (contains? #{0 3} o) top bottom) col (if (contains? #{0 1} o) left right)]
    (vec (set (concat (map (fn [c] (+ (* row 9) c)) (range left (inc right)))
                      (map (fn [r] (+ (* r 9) col)) (range top (inc bottom))))))))

(defn shell-sight? [members digit]
  (every? (fn [[value axis index reverse?]]
            (if (not= value digit) true
                (let [indices (line (vec (range 81)) axis index reverse?)
                      before-clue (take-while (fn [i] (not (some (fn [[p d]] (and (= p i) (not= d digit))) clues))) indices)]
                  (some (set members) before-clue)))) digit-sights))

(defn configuration-search! [top left bottom right used os ds values result]
  (let [side (inc (- bottom top)) final? (= side 1)]
    (doseq [o (if final? [0] (range 4))
            :let [row (if (contains? #{0 3} o) top bottom) col (if (contains? #{0 1} o) left right)]
            :when (or final? (and (not= row 4) (not= col 4)))
            :let [members (shell-cells top left bottom right o)
                  forced (set (keep (fn [[i d]] (when (some (fn [j] (= i j)) members) d)) clues))]
            :when (<= (count forced) 1)
            digit (if (seq forced) forced (range 1 10))
            :when (and (not (contains? used digit)) (<= digit (count members))
                       (= final? (= digit 1)) (shell-sight? members digit))
            :let [remaining (remove (conj used digit) (range 1 10))]
            :when (or final? (every? (fn [d] (<= d (- (* 2 side) 3))) remaining))]
      (doseq [i members] (aset values i digit))
      (if final?
        (.push result {:values (.slice values) :orientations (conj os o) :digits (conj ds digit)})
        (configuration-search! (if (= row top) (inc top) top) (if (= col left) (inc left) left)
                               (if (= row bottom) (dec bottom) bottom) (if (= col right) (dec right) right)
                               (conj used digit) (conj os o) (conj ds digit) values result)))))

(defn hook-configurations []
  (let [result (js/Array.)]
    (configuration-search! 0 0 8 8 #{} [] [] (js/Int8Array. 81) result)
    result))

(defn piece-tests [configs tests cells]
  (keep-indexed (fn [j test]
                  (let [values (:values (aget configs j))
                        total (h/sum (map (fn [cell] (aget values cell)) cells))]
                    (when (zero? (mod total 5)) test))) tests))

(defn config-pentominos [ctx s xs configs tests]
  (let [ps (placements) choices (mapv (fn [i] (z/boolean ctx (str "piece" i))) (range (count ps)))
        labels (h/variables ctx "pento" 81)]
    (h/bounds s labels 0 12)
    (doseq [type (range 1 13)]
      (let [bs (vec (keep-indexed (fn [i p] (when (= type (:type p)) (nth choices i))) ps))]
        (h/constrain s [(.PbLe ctx (into-array bs) (into-array (mapv (fn [_] 1) bs)) 1)])))
    (doseq [cell (range 81)]
      (let [bs (vec (keep-indexed (fn [i p] (when (some (fn [v] (= v cell)) (:cells p)) (nth choices i))) ps))
            terms (conj bs (z/eq (nth xs cell) 0))]
        (h/constrain s [(.PbEq ctx (into-array terms) (into-array (mapv (fn [_] 1) terms)) 1)
                        (z/iff (z/eq (nth xs cell) 0) (z/eq (nth labels cell) 0))])))
    (doseq [i (range (count ps))]
      (let [p (nth ps i) choice (nth choices i)]
        (h/constrain s [(z/implies ctx choice (h/any ctx (piece-tests configs tests (:cells p))))])
        (h/constrain s (map (fn [cell] (z/implies ctx choice (z/eq (nth labels cell) (:type p)))) (:cells p)))))
    {:labels labels :placements ps :choices choices}))

(defn build-model [ctx]
  (let [s (z/solver ctx 300000) xs (h/variables ctx "x" 81)
        configs (hook-configurations) index (z/integer ctx "configuration")
        tests (mapv (fn [i] (z/eq index i)) (range (.-length configs)))]
    (h/bounds s xs 0 9) (h/bounds s [index] 0 (dec (.-length configs)))
    (doseq [cell (range 81)]
      (h/constrain s [(h/any ctx
                             (cons (z/eq (nth xs cell) 0)
                                   (for [d (range 1 10)]
                                     (h/all ctx [(z/eq (nth xs cell) d)
                                                 (h/any ctx (keep-indexed (fn [i test] (when (= d (aget (:values (aget configs i)) cell)) test)) tests))]))))]))
    (doseq [d (range 1 10)]
      (let [bs (mapv (fn [x] (z/eq x d)) xs)]
        (h/constrain s [(.PbEq ctx (into-array bs) (into-array (mapv (fn [_] 1) bs)) d)])))
    (doseq [r (range 8) c (range 8)]
      (h/constrain s [(h/any ctx (map (fn [i] (z/eq (nth xs i) 0)) [(+ (* r 9) c) (+ (* r 9) c 1) (+ (* r 9) c 9) (+ (* r 9) c 10)]))]))
    (h/constrain s (map (fn [[i value]] (z/eq (nth xs i) value)) clues))
    (doseq [[value axis i rev?] digit-sights] (h/first-seen ctx s (line xs axis i rev?) value))
    (let [pieces (config-pentominos ctx s xs configs tests)]
      (doseq [[value axis i rev?] pento-sights] (h/first-seen ctx s (line (:labels pieces) axis i rev?) value))
      (merge pieces {:solver s :cells xs :configurations configs :configuration index}))))

(defn sight-valid? [xs [value axis index reverse?]]
  (= value (first (filter pos? (line xs axis index reverse?)))))

(defn validate-hooks [flat orientations digits]
  (q/require! (and (= 9 (count orientations)) (every? (fn [o] (contains? #{0 1 2 3} o)) orientations)) "Hook orientation domain")
  (q/require! (and (= 9 (count digits)) (= (set digits) (set (range 1 10)))) "Hook digit permutation")
  (loop [k 0 top 0 left 0 bottom 8 right 8]
    (when (< k 9)
      (let [o (nth orientations k) d (nth digits k) r (if (contains? #{0 3} o) top bottom) c (if (contains? #{0 1} o) left right)
            members (set (concat (map (fn [j] (+ (* r 9) j)) (range left (inc right)))
                                 (map (fn [i] (+ (* i 9) c)) (range top (inc bottom)))))]
        (q/require! (every? (fn [i] (contains? #{0 d} (nth flat i))) members) "Nested hook membership")
        (recur (inc k) (if (= r top) (inc top) top) (if (= c left) (inc left) left)
               (if (= r bottom) (dec bottom) bottom) (if (= c right) (dec right) right))))))

(defn validate [grid labels orientations digits]
  (let [flat (vec (mapcat identity grid)) pf (vec (mapcat identity labels))]
    (q/require! (and (= 81 (count flat)) (= 81 (count pf))) "Hooks dimensions")
    (q/require! (every? (fn [x] (and (integer? x) (<= 0 x 9))) flat) "Hook cell domain")
    (doseq [d (range 1 10)] (q/require! (= d (count (filter (fn [x] (= d x)) flat))) "Digit multiplicity"))
    (doseq [[i v] clues] (q/require! (= v (nth flat i)) "Given digit"))
    (doseq [r (range 8) c (range 8)]
      (q/require! (some (fn [i] (zero? (nth flat i))) [(+ (* 9 r) c) (+ (* 9 r) c 1) (+ (* 9 r) c 9) (+ (* 9 r) c 10)]) "Filled 2 by 2"))
    (q/require! (h/connected? 9 flat) "Disconnected hooks")
    (validate-hooks flat orientations digits)
    (q/require! (every? true? (map (fn [x p] (= (zero? x) (zero? p))) flat pf)) "Pentomino coverage")
    (doseq [type (range 1 13) :let [members (vec (keep-indexed (fn [i p] (when (= p type) i)) pf))] :when (seq members)]
      (q/require! (= 5 (count members)) "Pentomino size/reuse")
      (q/require! (some (fn [shape] (= (h/normalize-shape (map (fn [i] [(quot i 9) (mod i 9)]) members)) shape))
                       (h/orientations (nth shapes (dec type)))) "Pentomino shape")
      (q/require! (valid-placement? type members) "Pentomino row visibility")
      (q/require! (zero? (mod (h/sum (map (fn [i] (nth flat i)) members)) 5)) "Pentomino digit sum"))
    (q/require! (every? (fn [sight] (sight-valid? flat sight)) digit-sights) "First digit")
    (q/require! (every? (fn [sight] (sight-valid? pf sight)) pento-sights) "First pentomino")
    true))

(defn connected-model [ctx p]
  (.then (z/check (:solver p))
         (fn [model]
           (let [flat (mapv (fn [x] (z/value model x)) (:cells p))]
             (if (h/connected? 9 flat) model
                 (do (q/connected-cuts! ctx (:solver p) 9 (:cells p) flat pos?)
                     (connected-model ctx p)))))))

(defn solve-context [ctx]
  (let [p (build-model ctx)]
    (.then (connected-model ctx p)
           (fn [model]
             (let [grid (h/model-grid model (:cells p) 9) labels (h/model-grid model (:labels p) 9)
                   configuration (aget (:configurations p) (z/value model (:configuration p)))
                   orientations (:orientations configuration) digits (:digits configuration)
                   areas (h/areas 9 (vec (mapcat identity grid)))]
               (validate grid labels orientations digits)
               {:status :solved :answer (h/product areas) :grid grid :pentominos labels :orientations orientations :hook-digits digits :areas areas
                :checks {:connected true :nested-hooks true :pentomino-exact-cover true :visibility true :multiples-of-five true}
                :method "clue-derived hook configurations + Boolean pentomino exact cover + exact connectivity cuts"})))))

(defn solve [] (.then (z/context) solve-context))
