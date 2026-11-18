(ns puzzles.y2024m10)

(def info {:id "2024-10-knight-moves-6" :category "search" :description "Search two simple knight paths scoring 2024 with minimum A+B+C."})

(def grid [[0 1 1 2 2 2] [0 1 1 2 2 2] [0 0 1 1 2 2]
           [0 0 1 1 2 2] [0 0 0 1 1 2] [0 0 0 1 1 2]])

(def moves [[2 1] [1 2] [-1 2] [-2 1] [-2 -1] [-1 -2] [1 -2] [2 -1]])

(defn neighbours [i]
  (let [r (quot i 6) c (mod i 6)]
    (vec (for [[dr dc] moves :let [a (+ r dr) b (+ c dc)]
               :when (and (<= 0 a 5) (<= 0 b 5))] (+ (* a 6) b)))))

(def adjacency (mapv neighbours (range 36)))

(defn cell-value [triple i] (nth triple (get-in grid [(quot i 6) (mod i 6)])))

(defn step-score [previous current total]
  (if (= previous current) (+ total current) (* total current)))

(defn path-score [triple path]
  (reduce (fn [total [a b]] (step-score (cell-value triple a) (cell-value triple b) total))
          (cell-value triple (first path)) (map vector path (rest path))))

(defn target-distances [edges end]
  (let [distances (js/Int32Array. 36) queue (array end)]
    (.fill distances 99)
    (aset distances end 0)
    (loop [cursor 0]
      (when (< cursor (.-length queue))
        (let [i (aget queue cursor) ns (aget edges i)]
          (doseq [j (vec ns)]
            (when (= 99 (aget distances j))
              (aset distances j (inc (aget distances i)))
              (.push queue j))))
        (recur (inc cursor))))
    distances))

(defn walk [values edges distances end i depth score visited path]
  (cond
    (> score 2024) nil
    (= i end) (when (= score 2024) (vec path))
    (> (+ depth (aget distances i)) 15) nil
    :else
    (let [ns (aget edges i) previous (aget values i)]
      (loop [k 0]
        (when (< k (.-length ns))
          (let [j (aget ns k)]
            (if (pos? (aget visited j))
              (recur (inc k))
              (do
                (aset visited j 1)
                (.push path j)
                (let [current (aget values j)
                      next-score (if (= previous current) (+ score current) (* score current))
                      answer (walk values edges distances end j (inc depth) next-score visited path)]
                  (.pop path)
                  (aset visited j 0)
                  (if answer answer (recur (inc k))))))))))))

(defn find-path [triple start end]
  (when (> (apply max triple) 1)
    (let [values (into-array (mapv (fn [i] (cell-value triple i)) (range 36)))
          edges (into-array (mapv into-array adjacency))
          distances (target-distances edges end) visited (js/Uint8Array. 36) path (array start)]
      (aset visited start 1)
      (walk values edges distances end start 1 (aget values start) visited path))))

(defn valid-path? [triple path start end]
  (and (= start (first path)) (= end (peek path)) (<= (count path) 15)
       (= (count path) (count (set path)))
       (every? (fn [[a b]] (some (fn [j] (= j b)) (nth adjacency a))) (map vector path (rest path)))
       (= 2024 (path-score triple path))))

(defn square-name [i] (str (nth ["a" "b" "c" "d" "e" "f"] (mod i 6)) (- 6 (quot i 6))))

(defn join-values [xs] (.join (into-array (mapv str xs)) ","))

(defn solve []
  (let [triples (sort-by (fn [t] [(reduce + 0 t) (nth t 0) (nth t 1) (nth t 2)])
                         (for [a (range 1 8) b (range 1 8) c (range 1 8)
                               :when (< (+ a b c) 10)] [a b c]))
        started (js/Date.now)]
    (loop [todo triples rejected 0]
      (when (> (- (js/Date.now) started) 120000) (throw (js/Error. "Knight search exceeded 120000 ms")))
      (when (empty? todo) (throw (js/Error. "No pair of knight paths with sum below 10")))
      (let [triple (first todo) blue (find-path triple 0 35)
            red (when blue (find-path triple 30 5))]
        (if red
          (let [valid (and (valid-path? triple blue 0 35) (valid-path? triple red 30 5))]
            (when-not valid (throw (js/Error. "Knight path verification failed")))
            {:status :solved :answer (join-values (concat triple (map square-name red) (map square-name blue)))
             :triple triple :blue blue :red red :minimum-sum (reduce + 0 triple)
             :checks {:paths true :blue-score (path-score triple blue) :red-score (path-score triple red)
                      :smaller-triples-exhausted true :rejected-triples rejected}
             :method "Complete simple-path DFS through length 15; ascending triples with sum below 10, as in the reference"})
          (recur (rest todo) (inc rejected)))))))
