(ns puzzles.y2025m02)

(def info {:id "2025-02-top-score-give-or-take" :category "wordplay" :description "Verify give-or-take anagrams and reconstruct film titles and their composer clue."})

(def given-top [["ADMIRERS" 7 "RAIDERS"] ["ASTIR" 2 "STAR"] ["BLACK" 3 "BACK"]
                ["DITHER" 11 "THIRD"] ["DRINK" 12 "KIND"] ["HOAGIES" 9 "GEISHA"]
                ["JOLTS" 13 "LOST"] ["OKRA" 6 "ARK"] ["PREMISE" 10 "EMPIRE"]
                ["STICKERS" 5 "STRIKES"] ["SURFACED" 1 "CRUSADE"] ["SWARM" 4 "WARS"]
                ["WILTS" 14 "LIST"] ["WRAP" 8 "WAR"]])

(def given-bottom [["ARK" 8 "PARK"] ["CHILDREN'S" 10 "SCHINDLER'S"] ["CUIRASS" 13 "JURASSIC"]
                   ["FOR" 6 "ROOF"] ["HOE" 4 "HOME"] ["ISOMER" 7 "MEMOIRS"]
                   ["LANE" 9 "ALONE"] ["LORDS" 14 "WORLDS"] ["NOCTURNES" 11 "ENCOUNTERS"]
                   ["RIDDLE" 1 "FIDDLER"] ["SAT" 3 "LAST"] ["SOLE" 5 "CLOSE"]
                   ["TRIONYM" 2 "MINORITY"] ["TROPE" 12 "REPORT"]])

(def reference-corrections [{:word "OKRA" :source-anagram "ROCK" :anagram "ARK"
                             :reason "ROCK is not OKRA minus O; the film title requires ARK."}])

(def given-composer "John Williams")

(defn letters [word] (.split word ""))

(defn extra-letter [larger smaller]
  (let [a (frequencies (letters larger)) b (frequencies (letters smaller))
        delta (mapv (fn [c] [c (- (get a c 0) (get b c 0))]) (set (concat (keys a) (keys b))))
        extra (filter (fn [[_ n]] (= n 1)) delta)]
    (when (and (= 1 (count extra)) (every? (fn [[_ n]] (or (= n 0) (= n 1))) delta))
      (first (first extra)))))

(defn verify-table [table top?]
  (mapv (fn [[word number anagram]]
          (let [extra (if top? (extra-letter word anagram) (extra-letter anagram word))]
            (when-not extra (throw (js/Error. (str "Invalid give-or-take anagram: " word " / " anagram))))
            {:word word :number number :anagram anagram :extra extra}))
        (sort-by second table)))

(defn title-word [top bottom token]
  (if (string? token) token
      (:anagram (nth (if (= :blue (first token)) top bottom) (dec (second token))))))

(def title-patterns [[[:red 1] "on the" [:red 6]]
                     [[:blue 2] [:blue 4]]
                     [[:red 5] [:red 11] "of the" [:blue 11] [:blue 12]]
                     ["The" [:blue 10] [:blue 5] [:blue 3]]
                     [[:blue 7] "of the" [:blue 13] [:blue 6]]
                     ["INDIANA JONES and the" [:red 3] [:blue 1]]
                     [[:red 4] [:red 9]] [[:red 13] [:red 8]]
                     [[:red 10] [:blue 14]] [[:red 2] [:red 12]]
                     [[:blue 8] "of the" [:red 14]] [[:red 7] "of a" [:blue 9]]])

(defn solve []
  (let [top (verify-table given-top true) bottom (verify-table given-bottom false)
        clue (apply str (map :extra top)) other (apply str (map :extra bottom))
        titles (mapv (fn [pattern] (.join (into-array (mapv (fn [token] (title-word top bottom token)) pattern)) " ")) title-patterns)]
    (when-not (= clue other) (throw (js/Error. "Top and bottom extra-letter messages disagree")))
    {:status :given-solution :answer given-composer :top top :bottom bottom :titles titles :clue clue
     :reference-corrections reference-corrections
     :checks {:anagrams true :matching-messages true :source-typo-detected (nil? (extra-letter "OKRA" "ROCK"))}
     :method "Reference-provided manual word correspondences and composer attribution; letters and all twelve film titles reconstructed, not dictionary-discovered"}))
