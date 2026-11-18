(ns puzzles.y2022m08
  (:require [puzzles.mixed-helpers :as h]))

(def info {:id "2022-08-new-york-minute" :category :wordplay :description "A New York Minute: simultaneous substitution and eight-direction word search"})

(def translation {"c" "d" "m" "c" "μ" "m" "n" "μ" "p" "n" "f" "p" "a" "f" "z" "a"})

(def words ["yabars" "bronxyoo" "laguardia" "jfk" "newμseum" "hollandtunnel" "lincolncenter" "radiocity" "brooklynbridge" "centralpark" "madisonsquare" "coneyisland" "grandcentral" "koreatown" "stonestreet" "cloisters" "highline" "wallstreet" "statueofliberty" "yankeestadium" "taxi" "subway" "duanereade" "chinatoon"])

(def directions [[-1 -1] [-1 0] [-1 1] [0 -1] [0 1] [1 -1] [1 0] [1 1]])

(defn translate [soup]
  (mapv (fn [row] (mapv (fn [c] (get translation c c)) (vec row))) soup))

(defn word-path [grid word [r c] [dr dc]]
  (let [path (mapv (fn [i] [(+ r (* i dr)) (+ c (* i dc))]) (range (count word)))
        valid (every? (fn [[a b]] (and (<= 0 a) (< a (count grid)) (<= 0 b) (< b (count (first grid))))) path)]
    (when (and valid (= word (h/join "" (map (fn [p] (get-in grid p)) path)))) path)))

(defn find-word [grid word]
  (vec (keep identity (for [r (range (count grid)) c (range (count (first grid))) d directions]
                        (word-path grid word [r c] d)))))

(defn search [soup]
  (let [grid (translate soup)
        found (mapv (fn [word] {:word word :paths (find-word grid word)}) words)
        used (set (mapcat (fn [entry] (mapcat identity (:paths entry))) found))
        unused (for [r (range (count grid)) c (range (count (first grid))) :when (not (contains? used [r c]))] (get-in grid [r c]))]
    {:grid grid :words found :used-count (count used) :answer (.toUpperCase (h/join "" unused))}))

(defn solve []
  (.then (h/inputs)
         (fn [data]
           (assoc (search (get data "soup")) :status :given-solution
                  :method "Landmark recognition is supplied by the source; substitution, all eight directions, cell union and remaining letters are computed."))))
