(ns puzzles.y2019m08
  (:require [puzzles.hook-family :as f] [puzzles.recent-helpers :as h]))

(def info {:id "2019-08-knight-moves-3" :category "constraint" :description "Enumerate all clue-compatible knight paths and minimize empty-region area product."})

(def clues [[18 19 30 10 16 11 12 0] [35 36 27 20 33 19 29 0]
            [6 23 4 37 25 36 26 0] [13 14 12 2 1 5 7 0]])

(defn rotated-line [side k]
  (mapv (fn [j]
          (case side
            0 (+ (* k 8) j)
            1 (+ (* j 8) (- 7 k))
            2 (+ (* (- 7 k) 8) (- 7 j))
            3 (+ (* (- 7 j) 8) k))) (range 8)))

(def visible-lines
  (vec (for [side (range 4) k (range 8) :let [v (get-in clues [side k])] :when (pos? v)]
         [v (rotated-line side k)])))

(defn visibility-prune [domains]
  (let [forbidden (set (mapcat (fn [[v line]]
                                (take-while (fn [i] (not (contains? (nth domains (dec v)) i))) line)) visible-lines))
        fixed (vec (keep-indexed (fn [k ds] (when (= (count ds) 1) [k (first ds)])) domains))
        occupied (set (map second fixed))
        cleaned (mapv (fn [k ds]
                        (set (filter (fn [i]
                                       (and (not (contains? forbidden i))
                                            (every? (fn [[l j]] (or (= l k) (not= i j))) fixed))) ds)))
                      (range (count domains)) domains)]
    (reduce (fn [ds [v line]]
              (let [prefix (take-while (fn [i] (not (contains? occupied i))) line)
                    allowed (set (take (inc (count prefix)) line))]
                (update ds (dec v) (fn [options] (f/intersect-set options allowed))))) cleaned visible-lines)))

(defn clue-domains [steps]
  (let [initial (reduce (fn [ds [v line]] (update ds (dec v) (fn [a] (f/intersect-set a (set line)))))
                        (vec (repeat steps (set (range 64)))) visible-lines)]
    (loop [domains initial]
      (let [next (f/path-arc 8 (visibility-prune domains))]
        (if (= domains next) domains (recur next))))))

(defn propagate-path [domains]
  (loop [ds domains]
    (let [refined (f/path-arc 8 (visibility-prune ds))]
      (if (= ds refined) ds (recur refined)))))

(defn record-path! [domains stats]
  (let [flat (reduce (fn [grid [k ds]] (assoc grid (first ds) (inc k)))
                     (vec (repeat 64 0)) (map-indexed vector domains))
        areas (h/areas 8 flat) answer (h/product areas)
        result {:status :solved :answer answer :grid (mapv vec (partition 8 flat)) :areas areas
                :method :arc-consistent-path-enumeration}]
    (swap! stats (fn [state]
                   (assoc state :count (inc (:count state))
                          :best (if (or (nil? (:best state)) (< answer (:answer (:best state)))) result (:best state)))))))

(defn enumerate-paths [domains stats deadline]
  (when (> (js/Date.now) deadline) (throw (js/Error. "Knight enumeration exceeded 600-second budget")))
  (swap! stats update :nodes inc)
  (let [ds (propagate-path domains)]
    (when (every? seq ds)
      (let [unknown (vec (keep-indexed (fn [k options] (when (> (count options) 1) k)) ds))]
        (if (empty? unknown) (record-path! ds stats)
            (let [k (apply min-key (fn [i] (count (nth ds i))) unknown)]
              (doseq [i (sort (nth ds k))]
                (enumerate-paths (assoc ds k #{i}) stats deadline))))))))

(defn search-lengths [steps counts best deadline]
  (let [stats (atom {:count 0 :best best :nodes 0})]
    (enumerate-paths (clue-domains steps) stats deadline)
    (let [k (:count @stats) totals (conj counts [steps k])]
      (if (zero? k)
        (assoc (:best @stats) :checks {:solution-counts totals :exhausted-length steps :globally-minimal true})
        (search-lengths (inc steps) totals (:best @stats) deadline)))))

(defn solve [] (search-lengths 37 [] nil (+ (js/Date.now) 600000)))
