(ns puzzles.y2022m09
  (:require [puzzles.mixed-helpers :as h]))

(def info {:id "2022-09-pair-dance-2" :category :wordplay :description "Pair Dance: dictionary pair-distance search and anagram extraction"})

(def hints ["disgust" "mollifies" "calling in" "it's pickled" "staple that's approx 1 to 2 mm" "one who will take a leaner, maybe" "a 90's spoof (if you insert a space)" "guts" "like most sets" "swinging makes one less impressive" "show up again" "the player at bat after you, say"])
(def patterns [[3 1 1] [4 1 3 2] [3 1 3 4 2] [4 4 4 4] [4 4 4 4] [6 6 7 2 4] [4 4 4 4] [6 6 3 5 5] [2 2 3 4 2] [5 3 1] [7 4 4 1] [6 6 3 1]])
(def bold [1 0 4 0 0 0 0 3 0 0 1 2])
(def selected ["appall" "appeases" "arraigning" "chowchow" "couscous" "horseshoer" "hotshots" "intestines" "nonordered" "pullup" "reappear" "teammate"])

(defn pair-pattern [word]
  (let [letters (vec (distinct (vec word))) counts (frequencies (vec word))]
    (when (every? (fn [c] (= 2 (get counts c))) letters)
      (mapv (fn [c] (- (.lastIndexOf word c) (.indexOf word c))) letters))))

(defn dictionary-search [dictionary]
  (let [wanted (set patterns)]
    (reduce (fn [groups word]
              (let [p (when (contains? #{6 8 10} (count word)) (pair-pattern word))]
                (if (contains? wanted p) (update groups p (fn [xs] (conj (or xs []) word))) groups)))
            {} dictionary)))

(defn solve-dictionary [dictionary]
  (let [groups (dictionary-search dictionary)
        dictionary-set (set (filter (set selected) dictionary))
        rows (mapv (fn [hint pattern word index]
                     {:hint hint :pattern pattern :selected word :candidates (get groups pattern [])
                      :valid (and (contains? dictionary-set word) (= pattern (pair-pattern word)))
                      :letter (nth (vec (distinct (vec word))) index)}) hints patterns selected bold)
        letters (h/join "" (map :letter rows)) target (frequencies (vec letters))
        anagrams (vec (filter (fn [word] (and (= (count letters) (count word)) (= target (frequencies (vec word))))) dictionary))]
    {:status :given-solution :answer (pair-pattern (first anagrams)) :anagrams anagrams
     :rows rows :extraction letters :checks {:all-selected-valid (every? :valid rows)}
     :method "Clue selection is manual source input; all candidates, dictionary membership, pair distances, bold letters and final exact-frequency anagram are computed."}))

(defn solve []
  (.then (h/reference "utils/words.txt") (fn [text] (solve-dictionary (h/lines text)))))
