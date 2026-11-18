(ns puzzles.y2023m11
  (:require [puzzles.exact :as big]
            [puzzles.math :as math]))

(def info {:id "2023-11-knight-moves-5" :category :graph-simulation :description "Verify the supplied 3D knight route using exact rational platform heights."})

(def initial-heights
  [[9 8 10 12 11 8 10 17] [7 9 11 9 10 12 14 12]
   [4 7 5 8 8 6 13 10] [4 10 7 9 6 8 7 9]
   [2 6 4 2 5 9 8 11] [0 3 1 4 2 7 10 7]
   [1 2 0 1 2 5 7 6] [0 2 4 3 5 6 2 4]])

(def given-moves
  [[0 "b1"] [0 "c1"] [36 "c2"] [0 "a1"] [0 "b1"] [42 "c1"] [0 "c2"] [0 "a1"]
   [3 "c2"] [0 "d2"] [0 "d1"] [0 "e1"] [4 "f1"] [0 "f3"] [0 "f5"] [0 "h5"]
   [0 "h4"] [18 "h3"] [0 "g5"] [0 "e5"] [0 "e6"] [0 "e7"] [0 "f7"] [0 "f8"]
   [0 "d8"] [12 "b8"] [0 "c8"] [0 "e7"] [0 "e6"] [0 "g6"] [0 "g4"] [0 "g2"]
   [45 "f2"] [0 "e4"] [0 "e5"] [0 "f5"] [0 "d5"] [25 "e5"] [0 "e6"] [0 "e7"]
   [0 "f7"] [0 "f8"] [0 "g8"] [0 "h8"]])

(defn coordinate [name]
  [(- 8 (js/Number (subs name 1))) (- (.charCodeAt name 0) 97)])

(defn index-of [name]
  (let [[r c] (coordinate name)] (+ (* 8 r) c)))

(defn subtract [a b]
  (math/add-rational a (assoc b :numerator (big/neg (:numerator b)))))

(defn absolute-integer? [value n]
  (= (if (< (:numerator value) (big/big 0)) (big/neg (:numerator value)) (:numerator value))
     (big/mul (big/big n) (:denominator value))))

(defn initial-state []
  {:heights (mapv #(math/rational % 1) (mapcat identity initial-heights))
   :visits (assoc (vec (repeat 64 0)) 56 1) :position "a1" :time 0 :steps []})

(defn wait-state [state dt]
  (let [zs (:heights state) i (index-of (:position state)) opposite (- 63 i)
        z (nth zs i)
        rates (mapv (fn [j] (+ (if (= (nth zs j) z) -1 0) (if (= j opposite) 1 0))) (range 64))
        n (count (filter #(= % -1) rates))]
    (when (zero? n) (throw (js/Error. "No sinking platforms")))
    (assoc state :time (+ (:time state) dt)
           :heights (mapv (fn [height rate] (math/add-rational height (math/rational (* dt rate) n))) zs rates)
           :sinking n)))

(defn jump [state move]
  (let [[dt destination] move
        [r c] (coordinate (:position state)) [rr cc] (coordinate destination)
        next-state (wait-state state dt)
        dz (subtract (nth (:heights next-state) (index-of destination))
                     (nth (:heights next-state) (index-of (:position state))))
        dx (abs (- rr r)) dy (abs (- cc c))
        missing (first (remove #{dx dy} [0 1 2]))
        visits (nth (:visits state) (index-of destination))]
    (when-not (and (not= dx dy) (<= 0 dx 2) (<= 0 dy 2)
                   (some? missing) (absolute-integer? dz missing) (< visits 3) (not (neg? dt)))
      (throw (js/Error. (str "Illegal move " move))))
    (assoc next-state :position destination
           :visits (update (:visits state) (index-of destination) inc)
           :steps (conj (:steps state) {:move move :sinking (:sinking next-state) :height-change dz}))))

(defn verify [moves]
  (let [final-state (reduce jump (initial-state) moves)]
    {:valid (and (= (:position final-state) "h8") (>= (:time final-state) 180)
                 (= (nth (:visits final-state) 7) 1) (every? #(<= % 3) (:visits final-state)))
     :time (:time final-state) :position (:position final-state)
     :visits (:visits final-state) :heights (:heights final-state) :steps (:steps final-state)}))

(defn solve []
  (let [checks (verify given-moves)]
    (when-not (:valid checks) (throw (js/Error. "Supplied route failed verification")))
    {:status :given-solution :answer given-moves :checks checks
     :method "Exact rational linear height updates and 3D knight graph verification"}))
