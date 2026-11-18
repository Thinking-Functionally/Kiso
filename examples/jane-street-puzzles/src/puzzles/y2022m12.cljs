(ns puzzles.y2022m12
  (:require [puzzles.mixed-helpers :as h]))

(def info {:id "2022-12-die-agony" :category :search :description "Die Agony: breadth-first cube-face constraint search"})

(def grid [[57 33 132 268 492 732] [81 123 240 443 353 508] [186 42 195 704 452 228] [-7 2 357 452 317 395] [5 23 -4 592 445 620] [0 77 32 403 337 452]])
(def directions [[0 1] [0 -1] [-1 0] [1 0]])
(def permutations {[0 1] [3 2 0 1 4 5] [0 -1] [2 3 1 0 4 5] [-1 0] [5 4 2 3 0 1] [1 0] [4 5 2 3 1 0]})
(def initial {:step 0 :coord [5 0] :die [nil nil nil nil nil nil] :path [[5 0]]})

(defn tilt [direction die]
  (mapv (fn [i] (nth die i)) (get permutations direction [0 1 2 3 4 5])))

(defn inside? [[r c]] (and (<= 0 r) (< r 6) (<= 0 c) (< c 6)))

(defn move [direction state]
  (let [coord (mapv + (:coord state) direction) step (inc (:step state))
        die (tilt direction (:die state)) top (first die)]
    (when (inside? coord)
      (let [delta (- (get-in grid coord) (get-in grid (:coord state)))
            valid (if (nil? top) (zero? (mod delta step)) (= delta (* step top)))]
        (when valid
          {:step step :coord coord :die (if (nil? top) (assoc die 0 (/ delta step)) die)
           :path (conj (:path state) coord)})))))

(defn successors [state]
  (vec (keep (fn [direction] (move direction state)) directions)))

(defn deduplicate [states]
  (:states (reduce (fn [{:keys [seen states] :as acc} state]
                    (let [key [(:coord state) (:die state)]]
                      (if (contains? seen key) acc {:seen (conj seen key) :states (conj states state)})))
                  {:seen #{} :states []} states)))

(defn step-bound []
  (apply max (for [r (range 6) c (range 6) d directions
                   :let [next (mapv + [r c] d)] :when (inside? next)]
               (js/Math.abs (- (get-in grid next) (get-in grid [r c]))))))

(defn search []
  (loop [frontier [initial] depth 0 expanded 0]
    (let [found (first (filter (fn [state] (= [0 5] (:coord state))) frontier))]
      (cond
        found (assoc found :expanded expanded)
        (or (empty? frontier) (>= depth (step-bound))) (throw (js/Error. "No die path"))
        :else (recur (deduplicate (vec (mapcat successors frontier))) (inc depth) (+ expanded (count frontier)))))))

(defn path-directions [path]
  (mapv (fn [a b] (mapv - b a)) path (rest path)))

(defn validate-path [state]
  (let [dirs (path-directions (:path state))
        original (reduce (fn [die direction] (tilt (mapv - direction) die)) (:die state) (reverse dirs))
        replay (reduce (fn [current direction] (when current (move direction current))) (assoc initial :die original) dirs)]
    (and (some? replay) (= (:step state) (:step replay)) (= (:die state) (:die replay))
         (= (:path state) (:path replay)) (= [0 5] (:coord replay)))))

(defn solve []
  (let [state (search) visited (set (:path state))
        total (h/sum (mapcat identity grid)) used (h/sum (map (fn [p] (get-in grid p)) visited))]
    {:status :solved :answer (- total used) :state state :grid grid
     :checks {:path-valid (validate-path state) :unique-visited (count visited) :total total :visited-sum used :step-bound (step-bound)}
     :method "BFS in source direction order; nullable faces assigned by divisibility; revisits allowed; sum each visited tile once. Distinct adjacent values force nonzero faces, bounding steps by maximum adjacent difference."}))
