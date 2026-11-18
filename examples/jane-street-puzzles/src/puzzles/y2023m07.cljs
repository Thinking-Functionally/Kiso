(ns puzzles.y2023m07 (:require [puzzles.middle-constraints :as h]))

(def info {:id "2023-07-choco-banana" :category :constraint-search
           :description "Full 12 by 20 Choco Banana via rectangle-domain propagation and component-aware DFS."})

(def clues
  [[6 6 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 6 6]
   [6 0 0 0 0 0 0 0 0 8 12 0 0 0 0 0 0 0 0 6]
   [0 0 0 10 10 0 0 0 0 0 0 0 0 0 0 12 12 0 0 0]
   [0 0 0 10 0 0 10 10 0 0 0 0 11 11 0 0 4 0 0 0]
   [0 0 0 0 0 0 10 0 0 0 0 0 0 11 0 0 0 0 0 0]
   [0 15 0 0 0 0 0 0 0 3 4 0 0 0 0 0 0 0 3 0]
   [0 4 0 0 0 0 0 0 0 6 5 0 0 0 0 0 0 0 12 0]
   [0 0 0 0 0 0 9 0 0 0 0 0 0 8 0 0 0 0 0 0]
   [0 0 0 15 0 0 9 9 0 0 0 0 8 8 0 0 8 0 0 0]
   [0 0 0 1 9 0 0 0 0 0 0 0 0 0 0 1 7 0 0 0]
   [4 0 0 0 0 0 0 0 0 12 8 0 0 0 0 0 0 0 0 4]
   [4 4 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 0 4 4]])

(defn closure [cells cols]
  (let [rows (map (fn [i] (quot i cols)) cells) cs (map (fn [i] (mod i cols)) cells)]
    (vec (for [r (range (apply min rows) (inc (apply max rows)))
               c (range (apply min cs) (inc (apply max cs)))] (+ (* r cols) c)))))

(defn rectangle-domains [nums adj rows cols i]
  (let [k (nth nums i) r (quot i cols) c (mod i cols)]
    (vec (for [a (range 1 (inc k)) :when (zero? (mod k a))
               :let [b (quot k a)]
               top (range (max 0 (inc (- r a))) (min (inc r) (inc (- rows a))))
               left (range (max 0 (inc (- c b))) (min (inc c) (inc (- cols b))))
               :let [cells (vec (for [x (range top (+ top a)) y (range left (+ left b))] (+ (* x cols) y)))]
               :when (every? (fn [j] (or (zero? (nth nums j)) (= k (nth nums j)))) cells)]
           {:black cells :white (h/boundary adj cells)}))))

(defn prepare [input]
  (let [rows (count input) cols (count (first input)) nums (vec (mapcat identity input))
        adj (h/adjacency rows cols) numbered (vec (keep-indexed (fn [i k] (when (pos? k) i)) nums))]
    {:rows rows :cols cols :nums nums :adj adj :numbered numbered
     :rectangles (into {} (map (fn [i] [i (rectangle-domains nums adj rows cols i)]) numbered))}))

(defn restrict! [board i color]
  (aset board i (bit-and (aget board i) color)))

(defn region [problem board cells color]
  (let [nums (:nums problem) border (h/boundary (:adj problem) cells)]
    {:cells cells :color color :size (count cells)
     :digits (set (filter pos? (map (fn [i] (nth nums i)) cells)))
     :border border :unknown (vec (filter (fn [i] (= 3 (aget board i))) border))
     :rectangle (closure cells (:cols problem))}))

(defn regions [problem board]
  (vec (mapcat (fn [color]
                 (map (fn [cells] (region problem board cells color))
                      (h/components (:adj problem) (vec (filter (fn [i] (= color (aget board i))) (range (.-length board))))))) [1 2])))

(defn invalid-region? [part]
  (let [digits (:digits part) k (first digits) size (:size part)
        finished (empty? (:unknown part)) rectangular (= size (count (:rectangle part)))]
    (or (> (count digits) 1)
        (and k (or (> size k) (and finished (not= size k))))
        (and finished (= 1 (:color part)) rectangular)
        (and finished (= 2 (:color part)) (not rectangular)))))

(defn propagate-region! [problem board part]
  (let [color (:color part) opposite (- 3 color) k (first (:digits part))
        unknown (:unknown part) nums (:nums problem)]
    (when (= color 2)
      (doseq [i (:rectangle part)] (restrict! board i 2)))
    (when (and k (= k (:size part)))
      (doseq [i (:border part)] (restrict! board i opposite)))
    (when (and k (< (:size part) k) (= 1 (count unknown)))
      (restrict! board (first unknown) color))
    (when k
      (doseq [i (:border part)]
        (when (and (pos? (nth nums i)) (not= k (nth nums i)))
          (restrict! board i opposite))))))

(defn prevent-joins! [problem board]
  (let [snapshot (.slice board) parts (regions problem snapshot) membership (js/Map.)]
    (doseq [[k part] (map-indexed vector parts) i (:cells part)] (.set membership i k))
    (doseq [i (range (.-length board)) :when (= 3 (aget snapshot i)) color [1 2]]
      (let [indices (set (keep (fn [j] (when (= color (aget snapshot j)) (.get membership j))) (nth (:adj problem) i)))
            touched (map (fn [k] (nth parts k)) indices)
            digits (set (concat (when (pos? (nth (:nums problem) i)) [(nth (:nums problem) i)]) (mapcat :digits touched)))
            size (inc (reduce + 0 (map :size touched)))]
        (when (or (> (count digits) 1) (and (seq digits) (> size (first digits))))
          (restrict! board i (- 3 color)))))))

(defn valid-board? [board] (.every board (fn [x] (pos? x))))

(defn fits? [board rect]
  (and (every? (fn [i] (pos? (bit-and 2 (aget board i)))) (:black rect))
       (every? (fn [i] (pos? (bit-and 1 (aget board i)))) (:white rect))))

(defn paint [board rect]
  (let [copy (.slice board)]
    (doseq [i (:black rect)] (restrict! copy i 2))
    (doseq [i (:white rect)] (restrict! copy i 1))
    copy))

(defn expansions [problem board i]
  (let [rects (get (:rectangles problem) i)
        black (map (fn [rect] (paint board rect)) (filter (fn [rect] (fits? board rect)) rects))]
    (vec (concat (when (= 3 (aget board i)) [(paint board {:black [] :white [i]})]) black))))

(defn unfinished [problem board parts]
  (let [sizes (js/Map.)]
    (doseq [part parts :when (= 2 (:color part)) i (:cells part)] (.set sizes i (:size part)))
    (vec (filter (fn [i]
                   (or (= 3 (aget board i))
                       (and (= 2 (aget board i)) (< (.get sizes i) (nth (:nums problem) i)))))
                 (:numbered problem)))))

(defn domain-step! [problem board parts]
  (let [best (atom nil) valid (atom true)]
    (doseq [i (unfinished problem board parts) :when (not= 1 (aget board i))]
      (let [choices (expansions problem board i)]
        (when (empty? choices) (reset! valid false))
        (when (and (seq choices) (or (nil? @best) (< (count choices) (count @best)))) (reset! best choices))
        (when (seq choices)
          (doseq [j (range (.-length board))]
            (restrict! board j (reduce (fn [mask choice] (bit-or mask (aget choice j))) 0 choices))))))
    (when @valid {:choices @best})))

(defn fixed-point [problem board]
  (loop []
    (let [previous (.join board ",") parts (regions problem board)]
      (when-not (some invalid-region? parts)
        (doseq [part parts] (propagate-region! problem board part))
        (when (valid-board? board) (prevent-joins! problem board))
        (when (valid-board? board)
          (let [domain (domain-step! problem board (regions problem board))]
            (when (and domain (valid-board? board))
              (if (= previous (.join board ",")) domain (recur)))))))))

(defn search [problem initial]
  (let [stack (array initial) nodes (atom 0) answer (atom nil)]
    (while (and (pos? (.-length stack)) (nil? @answer))
      (let [board (.pop stack) domain (fixed-point problem board)]
        (swap! nodes inc)
        (when domain
          (if (.every board (fn [x] (not= x 3)))
            (reset! answer board)
            (let [choices (or (:choices domain)
                              (let [i (.findIndex board (fn [x] (= x 3)))]
                                [(paint board {:black [] :white [i]}) (paint board {:black [i] :white []})]))]
              (doseq [choice choices] (.push stack choice)))))))
    (when-not @answer (throw (js/Error. "Choco Banana has no solution")))
    {:board @answer :nodes @nodes}))

(defn solve-input [input]
  (let [problem (prepare input)
        initial (into-array (mapv (fn [k] (if (= k 1) 2 3)) (:nums problem)))
        found (search problem initial)
        values (mapv dec (vec (:board found)))
        grid (h/grid values (:cols problem))
        white-counts (mapv (fn [row] (count (filter zero? row))) grid)]
    {:status :solved :answer (reduce * 1 white-counts) :grid grid
     :checks {:white-counts white-counts :nodes (:nodes found) :all-components-validated true}
     :method "Complete binary/rectangle DFS with area, color, shape and component propagation"}))

(defn solve [] (solve-input clues))
