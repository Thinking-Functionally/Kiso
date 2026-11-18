(ns puzzles.middle-constraints (:require [puzzles.solver :as z]))

(defn all [ctx xs] (z/and ctx (into-array (vec xs))))
(defn any [ctx xs] (z/or ctx (into-array (vec xs))))
(defn total [ctx xs] (z/sum ctx (into-array (vec xs))))
(defn assert-all [s xs] (z/assert s (into-array (vec xs))))
(defn gcd [a b] (if (zero? b) a (recur b (mod a b))))

(defn neighbours [rows cols i]
  (let [r (quot i cols) c (mod i cols)]
    (vec (concat (when (pos? r) [(- i cols)])
                 (when (< r (dec rows)) [(+ i cols)])
                 (when (pos? c) [(dec i)])
                 (when (< c (dec cols)) [(inc i)])))))

(defn adjacency [rows cols]
  (mapv (fn [i] (neighbours rows cols i)) (range (* rows cols))))

(defn components [adj cells]
  (let [unseen (js/Set. (into-array (vec cells))) result (array)]
    (doseq [start cells]
      (when (.has unseen start)
        (let [todo (array start) part (array)]
          (.delete unseen start)
          (while (pos? (.-length todo))
            (let [i (.pop todo)]
              (.push part i)
              (doseq [j (nth adj i)]
                (when (.has unseen j)
                  (.delete unseen j)
                  (.push todo j)))))
          (.push result (vec part)))))
    (vec result)))

(defn boundary [adj cells]
  (let [inside (set cells)]
    (vec (set (remove (fn [j] (contains? inside j))
                      (mapcat (fn [i] (nth adj i)) cells))))))

(defn runs [digits mask]
  (loop [i 0 current 0 result []]
    (if (= i (count digits))
      (if (pos? current) (conj result current) result)
      (if (pos? (bit-and mask (bit-shift-left 1 i)))
        (recur (inc i) (+ (* current 10) (nth digits i)) result)
        (recur (inc i) 0 (if (pos? current) (conj result current) result))))))

(defn mask-gcd [digits mask] (reduce gcd 0 (runs digits mask)))

(defn grid [xs cols] (mapv vec (partition cols xs)))
