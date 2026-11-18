(ns puzzles.y2024m06)

(def info {:id "2024-06-altered-state" :category "search" :description "Score a given state-name wordsearch allowing one altered letter and revisits."})

(def states [["California" 39538223] ["Texas" 29145505] ["Florida" 21538187]
             ["New York" 20201249] ["Pennsylvania" 13002700] ["Illinois" 12812508]
             ["Ohio" 11799448] ["Georgia" 10711908] ["North Carolina" 10439388]
             ["Michigan" 10077331] ["New Jersey" 9288994] ["Virginia" 8631393]
             ["Washington" 7705281] ["Arizona" 7151502] ["Massachusetts" 7029917]
             ["Tennessee" 6910840] ["Indiana" 6785528] ["Maryland" 6177224]
             ["Missouri" 6154913] ["Wisconsin" 5893718] ["Colorado" 5773714]
             ["Minnesota" 5706494] ["South Carolina" 5118425] ["Alabama" 5024279]
             ["Louisiana" 4657757] ["Kentucky" 4505836] ["Oregon" 4237256]
             ["Oklahoma" 3959353] ["Connecticut" 3605944] ["Utah" 3271616]
             ["Iowa" 3190369] ["Nevada" 3104614] ["Arkansas" 3011524]
             ["Mississippi" 2961279] ["Kansas" 2937880] ["New Mexico" 2117522]
             ["Nebraska" 1961504] ["Idaho" 1839106] ["West Virginia" 1793716]
             ["Hawaii" 1455271] ["New Hampshire" 1377529] ["Maine" 1362359]
             ["Rhode Island" 1097379] ["Montana" 1084225] ["Delaware" 989948]
             ["South Dakota" 886667] ["North Dakota" 779094] ["Alaska" 733391]
             ["Vermont" 643077] ["Wyoming" 576851]])

(def given-grid ["TSHOL" "ECALI" "SNIDN" "EROFO" "WYLSI"])

(defn normalize [word] (.toUpperCase (.replaceAll word " " "")))

(defn neighbours [n i]
  (vec (for [dr [-1 0 1] dc [-1 0 1]
             :let [r (+ (quot i n) dr) c (+ (mod i n) dc)]
             :when (and (not (and (zero? dr) (zero? dc))) (<= 0 r) (< r n) (<= 0 c) (< c n))]
         (+ (* n r) c))))

(defn suffix-path [letters adjacency word i k remaining memo]
  (let [left (- remaining (if (= (nth letters i) (subs word k (inc k))) 0 1))
        key (str i ":" k ":" left)]
    (cond
      (neg? left) nil
      (= (inc k) (count word)) [i]
      (.has memo key) (.get memo key)
      :else (let [tail (some (fn [j] (suffix-path letters adjacency word j (inc k) left memo)) (nth adjacency i))
                  answer (when tail (into [i] tail))]
              (.set memo key answer)
              answer))))

(defn find-state [grid state]
  (let [n (count grid) letters (vec (mapcat (fn [row] (.split row "")) grid))
        adjacency (mapv (fn [i] (neighbours n i)) (range (* n n)))
        word (normalize state) memo (js/Map.)]
    (some (fn [i] (suffix-path letters adjacency word i 0 1 memo)) (range (* n n)))))

(defn valid-witness? [grid state path]
  (let [n (count grid) word (normalize state) letters (vec (mapcat (fn [row] (.split row "")) grid))]
    (and (= (count word) (count path))
         (every? (fn [i] (<= 0 i (dec (* n n)))) path)
         (<= (count (filter (fn [[k i]] (not= (nth letters i) (subs word k (inc k)))) (map-indexed vector path))) 1)
         (every? (fn [[a b]] (some (fn [j] (= j b)) (neighbours n a))) (map vector path (rest path))))))

(defn score [grid]
  (mapv (fn [[name population]]
          (let [path (find-state grid name)]
            {:state name :population population :exists (boolean path) :path path})) states))

(defn solve []
  (let [results (score given-grid) found (vec (filter :exists results))
        points (reduce + 0 (map :population found))
        valid (every? (fn [row] (valid-witness? given-grid (:state row) (:path row))) found)]
    (when-not valid (throw (js/Error. "State wordsearch witness verification failed")))
    {:status :given-solution :answer (.toLowerCase (apply str given-grid)) :grid given-grid
     :points points :states results :checks {:paths true :above-threshold (> points 165379868)}
     :method "Reference-provided manual board, not discovered; exhaustive memoized wordsearch with at most one substitution; cells may be reused"}))
