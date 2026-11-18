(ns puzzles.y2022m11)

(def info {:id "2022-11-pent-up-frustration-2" :category :computational-geometry :description "Search nonintersecting regular-pentagon chains using convex SAT and segment distances."})
(def tolerance 1e-9)
(def alpha (/ (* 3 js/Math.PI) 5))
(def cosine (js/Math.cos alpha))
(def sine (js/Math.sin alpha))

(defn turn-from [a b]
  (let [dx (- (aget b 0) (aget a 0)) dy (- (aget b 1) (aget a 1))]
    (array (+ (aget a 0) (- (* cosine dx) (* sine dy)))
           (+ (aget a 1) (* sine dx) (* cosine dy)))))

(defn pentagon [side x y]
  (let [e (turn-from x y) d (turn-from e x) c (turn-from d e)
        vertices (array x y c d e) result (array) k (mod (- side) 5)]
    (dotimes [i 5] (.push result (aget vertices (mod (+ k i) 5))))
    result))

(defn attach [pent side]
  (pentagon side (aget pent (mod (inc side) 5)) (aget pent side)))

(defn bounds [p]
  (let [b (array js/Infinity js/Infinity (- js/Infinity) (- js/Infinity))]
    (dotimes [i 5]
      (let [v (aget p i) x (aget v 0) y (aget v 1)]
        (aset b 0 (min (aget b 0) x)) (aset b 1 (min (aget b 1) y))
        (aset b 2 (max (aget b 2) x)) (aset b 3 (max (aget b 3) y))))
    b))

(defn bounds-disjoint? [a b]
  (or (< (aget a 2) (- (aget b 0) tolerance)) (< (aget b 2) (- (aget a 0) tolerance))
      (< (aget a 3) (- (aget b 1) tolerance)) (< (aget b 3) (- (aget a 1) tolerance))))

(defn separating-edge? [a b i]
  (let [v (aget a i) w (aget a (mod (inc i) 5))
        nx (- (aget w 1) (aget v 1)) ny (- (aget v 0) (aget w 0))
        span (array js/Infinity (- js/Infinity) js/Infinity (- js/Infinity))]
    (dotimes [j 5]
      (let [p (aget a j) q (aget b j)
            x (+ (* nx (aget p 0)) (* ny (aget p 1)))
            y (+ (* nx (aget q 0)) (* ny (aget q 1)))]
        (aset span 0 (min (aget span 0) x)) (aset span 1 (max (aget span 1) x))
        (aset span 2 (min (aget span 2) y)) (aset span 3 (max (aget span 3) y))))
    (or (< (aget span 1) (- (aget span 2) tolerance))
        (< (aget span 3) (- (aget span 0) tolerance)))))

(defn intersects? [a b]
  (loop [i 0]
    (cond (= i 5) true
          (or (separating-edge? a b i) (separating-edge? b a i)) false
          :else (recur (inc i)))))

(defn segment-distance [p a b]
  (let [dx (- (aget b 0) (aget a 0)) dy (- (aget b 1) (aget a 1))
        px (- (aget p 0) (aget a 0)) py (- (aget p 1) (aget a 1))
        t (max 0 (min 1 (/ (+ (* px dx) (* py dy)) (+ (* dx dx) (* dy dy)))))]
    (js/Math.hypot (- px (* t dx)) (- py (* t dy)))))

(defn polygon-distance [a b]
  (if (intersects? a b)
    0
    (let [best (array js/Infinity)]
      (dotimes [i 5]
        (dotimes [j 5]
          (aset best 0 (min (aget best 0)
                           (segment-distance (aget a i) (aget b j) (aget b (mod (inc j) 5)))
                           (segment-distance (aget b i) (aget a j) (aget a (mod (inc j) 5)))))))
      (aget best 0))))

(defn collision? [p pb chain boxes]
  (loop [i 0]
    (if (>= i (- (.-length chain) 2))
      false
      (if (and (not (bounds-disjoint? pb (aget boxes i))) (intersects? p (aget chain i)))
        true (recur (inc i))))))

(defn initial-chain []
  (let [p0 (pentagon 0 (array 0 0) (array 1 0)) p1 (attach p0 1) p2 (attach p1 4)]
    (array p0 p1 p2)))

(defn record-best! [state chain sides distance]
  (when (and (> distance 1e-6) (< distance (- (aget state 0) 1e-6)))
    (aset state 0 distance)
    (aset state 1 (.slice chain))
    (aset state 2 (.slice sides))))

(defn search-node! [state chain boxes sides last-side remaining deadline]
  (aset state 3 (inc (aget state 3)))
  (when (and (zero? (mod (aget state 3) 1024)) (> (js/Date.now) deadline))
    (aset state 4 true))
  (let [d (polygon-distance (aget chain 0) (aget chain (dec (.-length chain))))]
    (record-best! state chain sides d)
    (when (and (pos? remaining) (not (aget state 4)) (< d (* (inc remaining) 1.7)))
      (dotimes [side 5]
        (when (and (not= side last-side) (not (aget state 4)))
          (let [p (attach (aget chain (dec (.-length chain))) side) pb (bounds p)]
            (when-not (collision? p pb chain boxes)
              (.push chain p) (.push boxes pb) (.push sides side)
              (search-node! state chain boxes sides side (dec remaining) deadline)
              (.pop chain) (.pop boxes) (.pop sides))))))))

(defn search
  ([maximum-length budget-ms]
   (let [chain (initial-chain) boxes (.map chain bounds) state (array js/Infinity nil nil 0 false)
         start (js/Date.now)]
     (search-node! state chain boxes (array 1 4) -1 (- maximum-length 3) (+ start budget-ms))
     {:distance (aget state 0) :pentagons (aget state 1) :sides (aget state 2)
      :nodes (aget state 3) :exhaustive (not (aget state 4)) :elapsed-ms (- (js/Date.now) start)})))

(defn solve []
  (let [result (search 17 60000)]
    {:status :approximate :answer (:distance result)
     :grid (:pentagons result)
     :checks {:sides (:sides result) :nodes (:nodes result) :exhaustive (:exhaustive result)
              :elapsed-ms (:elapsed-ms result) :maximum-pentagons 17}
     :precision {:collision-tolerance tolerance :improvement-threshold 1e-6 :arithmetic :float64}
     :method "Bounded DFS from the reference three-pentagon prefix; SAT includes boundary contact"}))
