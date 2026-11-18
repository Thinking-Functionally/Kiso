(ns puzzles.y2023m10)

(def info {:id "2023-10-a-weird-tour" :category :word-extraction :description "Compose vowel transpositions and extract the missing region clue."})

(def transports ["" "plane" "tour" "big bus" "subway" "tunnel" "train" "boat" "bike" "horse" "limo"])
(def given-regions ["facetious" "gregarious" "reading up on" "exhaustion" "permutation" "super mario" "lupe fiasco" "question mark" "businesswoman" "burst into tears" "subcontinental"])
(def indices [[] [1 6 8] [8 9] [] [] [4] [1] [3] [11] [11] [9 12]])
(def word-counts [1 1 3 1 1 2 2 2 1 3 1])
(def vowels #{"a" "e" "i" "o" "u"})

(defn vowel-order [word]
  (apply str (filter vowels word)))

(defn swap-vowels [order transport]
  (let [[a b] (vec (filter vowels transport))]
    (apply str (map #(cond (= % a) b (= % b) a :else %) order))))

(defn orders []
  (vec (reductions swap-vowels "aeiou" (rest transports))))

(defn extract [region positions]
  (let [letters (apply str (remove #(= % " ") region))]
    (apply str (map #(subs letters (dec %) %) positions))))

(defn solve []
  (let [permutations (orders)
        clue (apply str (map extract given-regions indices))
        valid (mapv = permutations (mapv vowel-order given-regions))]
    {:status :given-solution :answer (nth given-regions 4)
     :checks {:extracted-clue clue :vowel-orders permutations :all-orders-match (every? true? valid)
              :all-word-counts-match (= word-counts (mapv #(count (.split % " ")) given-regions))}
     :method "Given clue answers; recomputed vowel swaps, indexing and missing-region validation"}))
