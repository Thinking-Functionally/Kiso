(ns puzzles.y2022m04)

(def info {:id "2022-04-almost-magic" :category :integer-optimization
           :description "Minimize four overlapping almost-magic squares with distinct positive entries."})
(def corners [[0 1] [2 0] [3 2] [1 3]])

(defn square-cells [[r c]]
  (vec (for [i (range r (+ r 3)) j (range c (+ c 3))] (+ (* i 6) j))))

(defn lines [[r c]]
  (vec (concat (for [i (range 3)] (mapv (fn [j] (+ (* (+ r i) 6) c j)) (range 3)))
               (for [j (range 3)] (mapv (fn [i] (+ (* (+ r i) 6) c j)) (range 3)))
               [(mapv (fn [i] (+ (* (+ r i) 6) c i)) (range 3))
                (mapv (fn [i] (+ (* (+ r i) 6) c (- 2 i))) (range 3))])))

(def cost-coefficients
  [4 2 3 -1 -3 0 -2 -3
   3 0 2 1 -1 0 -3 -2
   2 1 3 1 -2 0 -2 -3
   3 1 4 -1 -2 0 -3 -2])

(defn result-map [result xs]
  (let [status (.statusName result)]
    (when-not (= status "OPTIMAL")
      (let [error (js/Error. (str "Local CP-SAT returned " status "; objective " (.-objectiveValue result) "; bound " (.-bestObjectiveBound result)))]
        (set! (.-code error) (if (= status "INFEASIBLE") "UNSAT" "TIMEOUT"))
        (throw error)))
    (let [values (mapv (fn [x] (js/Number (.value result x))) xs)
          answer (reduce + 0 values) lower (.-bestObjectiveBound result)]
      (when-not (and (= answer lower) (= answer (.-objectiveValue result)))
        (throw (js/Error. "CP-SAT optimum certificate does not match the extracted grid")))
      {:status :solved :answer answer :grid (mapv vec (partition 6 values))
       :checks {:lower-bound lower :upper-bound answer :optimal true :solver-status status
                :wall-seconds (.-wallTime result) :executor "direct"}
       :method "Exact original integer model using local OR-Tools CP-SAT WASM; certified OPTIMAL"})))

(defn model [api]
  (.setCloudNoticeEnabled api false)
  (let [model (new (.-CpModel api))
        active (set (mapcat square-cells corners))
        xs (mapv (fn [i] (.newIntVar model (if (contains? active i) 1 0)
                                     (if (contains? active i) 60 0) (str "x" i))) (range 36))]
    (.addAllDifferent model (into-array (mapv (fn [i] (nth xs i)) (vec active))))
    (doseq [[r _ :as corner] corners]
      (let [base (.newIntVar model 3 180 (str "base" r))]
        (doseq [line (lines corner)]
          (let [sum (.sum api (into-array (mapv (fn [i] (nth xs i)) line)))]
            (.add model (.ge sum base))
            (.add model (.le sum (.plus base 1)))))))
    (doseq [i [14 15 20]] (.add model (.lt (nth xs 21) (nth xs i))))
    (.minimize model (.sum api (into-array xs)))
    (.then (.solve (.-CpSat api) model #js {:executor "direct" :numWorkers 2 :maxTimeInSeconds 120})
           (fn [result] (result-map result xs)))))

(defn solve [] (.then (js/import "cp-sat-wasm") model))
