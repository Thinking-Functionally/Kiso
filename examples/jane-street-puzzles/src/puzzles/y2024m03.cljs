(ns puzzles.y2024m03 (:require [puzzles.recent-helpers :as h] [puzzles.solver :as z]))

(def info {:id "2024-03-hooks-10" :category "constraint" :description "Nested digit hooks with neighbor-sum clues and connected fill."})

(def clues [[1 18] [6 7] [13 12] [20 9] [25 31] [37 5] [39 11] [41 22] [43 22] [55 9] [60 19] [67 14] [74 22] [79 15]])

(defn connected-model [ctx p]
  (.then (z/check (:solver p))
         (fn [model]
           (let [flat (mapv (fn [x] (z/value model x)) (:cells p))]
             (if (h/connected? 9 flat)
               model
               (do
                 (h/constrain (:solver p)
                              [(z/not ctx (h/all ctx (map (fn [x v] (z/eq x v)) (:cells p) flat)))])
                 (connected-model ctx p)))))))

(defn solve-context [ctx]
  (let [p (h/hooks ctx 9 false) s (:solver p) xs (:cells p) ds (:digits p)]
    (.set s "timeout" 120000)
    (h/constrain s [(z/eq (nth ds 8) 1) (z/eq (nth ds 7) 2)
                    (z/eq (nth (:orientations p) 8) 0)])
    (doseq [i (range 81)]
      (h/constrain s [(z/implies ctx (z/gt (nth xs i) 0)
                                (h/any ctx (map (fn [j] (z/gt (nth xs j) 0)) (h/neighbours 9 i))))]))
    (doseq [[i clue] clues]
      (h/constrain s [(z/eq (nth xs i) 0) (z/eq (h/zsum ctx (map (fn [j] (nth xs j)) (h/neighbours 9 i))) clue)]))
    (.then (connected-model ctx p)
           (fn [model]
             (let [grid (h/model-grid model xs 9) flat (vec (mapcat identity grid)) areas (h/areas 9 flat)]
               {:status :solved :answer (h/product areas) :grid grid :areas areas
                :checks {:connected (h/connected? 9 flat)
                         :orientations (mapv (fn [o] (z/value model o)) (:orientations p))
                         :hook-digits (mapv (fn [d] (z/value model d)) ds)}})))))

(defn solve [] (.then (z/context) solve-context))
