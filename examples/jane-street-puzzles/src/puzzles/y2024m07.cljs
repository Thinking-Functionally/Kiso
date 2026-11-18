(ns puzzles.y2024m07)

(def info {:id "2024-07-more-happy-returns" :category "wordplay" :description "Reverse manually identified answers and extract indexed letters."})

(def top [[1 "giftee"] [1 "taco"] [1 "biting"] [1 "reneged"] [1 "ballet"] [1 "senior"] [2 "caress"] [1 "egret"] [2 "animal"] [2 "cartel"] [10 "tacit"] [9 "rating"] [1 "seceder"] [7 "sneer"] [6 "omelet"] [10 "draught"] [4 "tuber"] [6 "acetone"] [7 "tango"] [9 "rotative"] [0 "gnomes"]])

(def bottom ["allocator" "cognates" "rebuttal" "detergent" "masticator" "smithereens" "tellable" "heroines" "laminate" "ignitible" "tesseract" "dignitary" "telemovie" "streetfight" "singletrack" "enoteca" "degenerate" "mouthguard" "predecessor" "levitator" "cheesemonger"])

(defn matches [[index word]]
  (if (zero? index) ["cheesemonger"]
      (filter (fn [s] (.includes s (apply str (reverse word)))) bottom)))

(defn solve []
  (let [joined (mapv (fn [[i word :as row]] [i word (first (matches row))]) top)
        message (apply str (map (fn [[i _ word]] (if (zero? i) "" (subs word (dec i) i))) joined))]
    {:status :given-solution :answer message :rows joined :method :given-crossword-answers :checks {:unique-matches (every? (fn [row] (= 1 (count (matches row)))) top) :message (= message "saidthedairyproducer")}}))
