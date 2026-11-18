(ns puzzles.y2025m06 (:require [puzzles.recent-hard :as q]))

(def info {:id "2025-06-some-ones-somewhere" :category "constraint" :description "Exact-cover search for nine 45 by 45 square packings and extraction of their unit squares."})

(def boards
  [[[9 0 9] [18 0 9] [27 0 9] [36 0 9] [37 9 8] [29 9 8] [24 9 5] [19 9 5] [13 9 6] [38 38 7] [38 31 7] [30 37 8] [22 37 8] [30 29 8] [15 38 7] [8 38 7] [0 37 8] [0 33 4] [4 33 4] [0 24 9] [0 15 9] [0 11 4] [4 12 3] [8 33 5] [13 29 9]]
   [[0 0 4] [0 4 4] [0 8 4] [0 12 7] [0 19 7] [0 26 6] [0 32 8] [0 40 5] [5 40 5] [4 0 9] [4 9 3] [13 0 8] [13 8 8] [10 36 9] [19 36 9] [19 27 9] [36 0 9] [36 9 9] [36 18 9] [36 27 9] [36 36 9] [29 0 7] [29 7 7] [29 14 7] [28 21 8] [28 29 8] [28 37 8] [25 21 3] [24 16 5]]
   [[0 0 9] [9 0 9] [18 0 9] [27 0 9] [36 0 9] [0 9 8] [8 9 8] [16 9 7] [0 17 9] [9 17 7] [0 26 5] [5 26 4] [5 30 2] [0 36 9] [38 9 7] [39 16 6] [39 22 6] [36 28 9] [27 28 9] [32 16 7] [34 23 5] [29 23 5] [29 20 3] [24 28 3] [21 31 6] [15 31 6] [41 41 4] [41 37 4] [33 37 8] [25 37 8] [17 37 8]]
   [[0 0 9] [0 9 9] [9 0 8] [17 0 5] [22 0 5] [27 0 9] [36 0 9] [36 9 9] [36 18 9] [17 5 3] [16 8 4] [9 8 7] [9 15 3] [0 38 7] [0 31 7] [20 5 7] [0 18 6] [6 18 6] [7 37 8] [15 37 8] [23 37 8] [31 37 8] [39 39 6] [39 33 6] [35 33 4] [33 35 2] [28 32 5] [15 33 4] [19 28 9]]
   [[36 36 9] [0 36 9] [0 29 7] [0 22 7] [7 31 5] [2 0 4] [6 0 7] [13 0 7] [20 0 8] [20 8 8] [28 0 8] [28 8 8] [28 16 8] [36 0 9] [36 9 9] [29 38 7] [29 31 7] [21 37 8] [25 33 4] [15 39 6] [12 42 3] [6 7 5] [6 12 5] [11 7 9]]
   [[0 0 9] [9 0 9] [18 0 9] [27 0 9] [36 0 9] [0 9 4] [0 13 4] [0 17 7] [0 24 7] [0 31 7] [0 38 7] [7 25 8] [7 33 6] [7 39 6] [13 36 9] [37 9 8] [29 9 8] [26 9 3] [29 17 7] [36 17 9] [40 40 5] [40 35 5] [34 39 6] [28 39 6] [22 39 6] [22 32 7] [20 34 2]]
   [[0 0 9] [9 0 9] [18 0 9] [27 0 9] [36 0 9] [0 9 7] [7 9 8] [15 9 7] [15 16 7] [12 17 3] [22 9 7] [29 9 8] [37 9 8] [36 17 9] [36 26 4] [40 26 5] [40 31 5] [36 36 9] [38 34 2] [28 37 8] [20 37 8] [16 41 4] [0 37 8] [0 28 9] [0 22 6]]
   [[0 0 9] [0 9 9] [0 18 9] [0 27 4] [0 31 5] [0 36 9] [9 38 7] [16 38 7] [23 37 8] [5 34 2] [9 0 9] [18 0 9] [27 0 9] [34 42 3] [37 37 8] [37 29 8] [41 25 4] [9 9 7] [16 9 7] [9 16 6] [15 16 6] [21 16 8] [9 22 5] [14 22 7]]
   [[0 0 6] [0 6 6] [0 12 6] [0 18 5] [0 23 4] [6 0 8] [6 8 8] [36 0 9] [36 9 9] [36 18 9] [36 27 9] [36 36 9] [27 36 9] [18 36 9] [29 0 7] [22 0 7] [28 7 8] [28 15 8] [28 23 8] [31 31 5] [26 31 5] [21 31 5] [21 24 7] [24 20 4] [25 7 3]]])

(defn cells [[r c size]]
  (for [i (range r (+ r size)) j (range c (+ c size))] (+ (* 45 i) j)))

(defn fits? [grid r c size]
  (and (<= (+ r size) 45) (<= (+ c size) 45)
       (loop [i 0]
         (if (= i size) true
             (and (loop [j 0]
                    (cond (= j size) true
                          (pos? (aget grid (+ (* 45 (+ r i)) c j))) false
                          :else (recur (inc j))))
                  (recur (inc i)))))))

(defn paint! [grid r c size value]
  (doseq [i (range r (+ r size)) j (range c (+ c size))]
    (aset grid (+ (* 45 i) j) value)))

(defn tile! [grid remaining start placed nodes deadline]
  (swap! nodes inc)
  (when (zero? (mod @nodes 16384))
    (q/require! (< (js/Date.now) deadline) "Square search exceeded 120 seconds"))
  (let [p (loop [i start] (if (or (= i 2025) (zero? (aget grid i))) i (recur (inc i))))]
    (if (= p 2025) placed
        (let [r (quot p 45) c (mod p 45)]
          (loop [size 9]
            (when (pos? size)
              (if (and (pos? (aget remaining size)) (fits? grid r c size))
                (do
                  (paint! grid r c size size)
                  (aset remaining size (dec (aget remaining size)))
                  (let [result (tile! grid remaining (inc p) (conj placed [r c size]) nodes deadline)]
                    (paint! grid r c size 0)
                    (aset remaining size (inc (aget remaining size)))
                    (or result (recur (dec size)))))
                (recur (dec size)))))))))

(defn validate [fixed solution]
  (q/require! (= 45 (count solution)) "Square count")
  (q/require! (every? (set solution) fixed) "A fixed square moved")
  (doseq [k (range 1 10)]
    (q/require! (= k (count (filter (fn [s] (= k (nth s 2))) solution))) "Size multiplicity"))
  (let [covered (js/Uint8Array. 2025)]
    (doseq [[r c size :as sq] solution]
      (q/require! (and (<= 0 r) (<= 0 c) (<= (+ r size) 45) (<= (+ c size) 45)) "Square outside board")
      (doseq [i (cells sq)]
        (q/require! (zero? (aget covered i)) "Overlapping squares")
        (aset covered i 1)))
    (q/require! (every? (fn [i] (= 1 (aget covered i))) (range 2025)) "Uncovered cell")))

(defn solve-board [fixed]
  (let [grid (js/Uint8Array. 2025) remaining (js/Int8Array. 10) nodes (atom 0)]
    (doseq [k (range 1 10)] (aset remaining k k))
    (doseq [[r c size] fixed]
      (q/require! (fits? grid r c size) "Conflicting fixed inputs")
      (paint! grid r c size size)
      (aset remaining size (dec (aget remaining size))))
    (let [result (tile! grid remaining 0 (vec fixed) nodes (+ (js/Date.now) 120000))]
      (q/require! result "No square tiling")
      (validate fixed result)
      {:squares result :nodes @nodes})))

(defn extract [solutions]
  (str "THE"
       (apply str (map-indexed
                   (fn [index solution]
                     (let [[r c] (first (filter (fn [s] (= 1 (nth s 2))) (:squares solution)))
                           a (quot index 3) b (mod index 3)]
                       (str (if (= index 6) "A" "")
                            (.charAt "ABCDEFGHIJKLMNOPQRSTUVWXYZ" (mod (+ r (* 45 a)) 26))
                            (.charAt "ABCDEFGHIJKLMNOPQRSTUVWXYZ" (mod (+ c (* 45 b)) 26))))) solutions))))

(defn solve []
  (let [solutions (mapv solve-board boards)]
    {:status :solved :answer (extract solutions) :boards solutions
     :method "row-major exact-cover backtracking; identical sizes are unlabelled"
     :checks {:all-nine-exact-covers true :fixed-inputs true :multiplicities true}}))
