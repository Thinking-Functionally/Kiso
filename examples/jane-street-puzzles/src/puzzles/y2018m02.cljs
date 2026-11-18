(ns puzzles.y2018m02
  (:require [puzzles.solver :as z] [puzzles.early-csp :as e]))
(def info {:id "2018-02-hooks-3" :category :constraint-satisfaction :description "Connected nested hooks with first-two-visible products."})
(def clues [[0 49 63 0 18 42 63 54 0] [0 35 42 18 18 0 36 63 0]
            [0 56 0 32 40 15 16 25 0] [0 40 32 40 10 12 0 56 0]])
(defn side-lines [cells]
  (let [rs (e/rows 9 cells) cs (e/columns 9 cells)]
    [(mapv (fn [x] (vec (reverse x))) cs) rs cs (mapv (fn [x] (vec (reverse x))) rs)]))
(defn solve []
  (.then (z/context)
         (fn [ctx]
           (let [{:keys [solver cells orientations]} (e/hooks-model ctx 9 true) sides (side-lines cells)]
             (doseq [side (range 4) i (range 9) :let [clue (get-in clues [side i])] :when (pos? clue)]
               (e/put solver [(e/visible-product ctx (get-in sides [side i]) clue)]))
             (.then (z/check solver)
                    (fn [m] (assoc (e/result m cells 9 e/area-product)
                                   :orientations (mapv (fn [o] (z/value m o)) orientations))))))))
