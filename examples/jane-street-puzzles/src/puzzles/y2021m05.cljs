(ns puzzles.y2021m05
  (:require [puzzles.mixed-helpers :as h]))

(def info {:id "2021-05-past-tens" :category :wordplay :description "Past Tens: album first-word extraction and manual music recognition"})

(defn extract [records]
  (let [selected (mapv (fn [i] (nth records i)) (range 9 (count records) 10))]
    {:records selected :question (h/join " " (map (fn [record] (aget (.split (nth record 1) " ") 0)) selected))}))

(defn solve []
  (.then (h/inputs)
         (fn [data]
           {:status :given-solution :answer "Paul McCartney & Wings"
            :extraction (extract (get data "records"))
            :method "Compute every tenth album's first word; identifying the band behind My Love (1973) is manual source knowledge, not an algorithm."})))
