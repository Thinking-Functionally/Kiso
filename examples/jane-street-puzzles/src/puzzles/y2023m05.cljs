(ns puzzles.y2023m05)

(def info {:id "2023-05-game-night" :category :word-extraction :description "Recompute the four Codenames board extractions."})

(def boards
  [[["POLO" "ENGLAND" "SKYSCRAPER" "DRESS" "TUXEDO"]
    ["AGENT" "COMPOUND" "DECK" "SHOE" "SHORTS"]
    ["BOOT" "PLANE" "SCHOOL" "CAP" "TEXAS"]
    ["BOMB" "DASH" "TELESCOPE" "TIN" "GLOVE"]
    ["KISS" "GOVERNOR" "SHERLOCK" "SUIT" "SUN"]]
   [["SPACE" "MILL" "CIRCLE" "DUCK" "POWDER"]
    ["FEVER" "SCORPION" "OCTOPUS" "SILK" "WAR"]
    ["HOTEL" "FOAM" "CUCKOO" "SHEET" "PENGUIN"]
    ["RABBIT" "MUD" "GLASSES" "SHARK" "DOG"]
    ["TURTLE" "CLOAK" "REINDEER" "ICE" "EAGLE"]]
   [["BANK" "SOUP" "CHEESE" "WELL" "POTATO"]
    ["MAGAZINE" "PIE" "SALAD" "CARROT" "PIZZA"]
    ["ARMY" "PADDLE" "HAMBURGER" "HIMALAYAS" "COUNTRY"]
    ["CYCLE" "BRIDE" "BISCUIT" "PACIFIC" "LAB"]
    ["ASH" "KID" "QUEEN" "NOVEL" "JET"]]])

(def given-selections
  [#{"POLO" "DRESS" "TUXEDO" "SHOE" "SHORTS" "BOOT" "CAP" "GLOVE" "SUIT"}
   #{"DUCK" "SCORPION" "OCTOPUS" "CUCKOO" "PENGUIN" "RABBIT" "SHARK" "DOG" "TURTLE" "REINDEER" "EAGLE"}
   #{"SOUP" "CHEESE" "POTATO" "PIE" "SALAD" "CARROT" "PIZZA" "HAMBURGER" "BISCUIT"}])

(def points [1 3 3 2 1 4 2 4 1 8 5 1 3 1 1 3 10 1 1 1 1 4 4 8 4 10])

(defn scrabble-score [word]
  (reduce + (map #(nth points (- (.charCodeAt % 0) 65)) word)))

(defn decode-row [bits]
  (js/String.fromCharCode (+ 64 (reduce (fn [n bit] (+ (* 2 n) (if bit 1 0))) 0 bits))))

(defn decode-board [board predicate]
  (apply str (map #(decode-row (map predicate %)) board)))

(defn middle-letter [word]
  (subs word (quot (count word) 2) (inc (quot (count word) 2))))

(defn solve []
  (let [rows (vec (mapcat identity boards))
        first-clue (apply str (map decode-board boards given-selections))
        odd-clue (decode-board rows #(odd? (scrabble-score %)))
        length-clue (decode-board rows #(> (count %) 5))]
    {:status :given-solution
     :answer (apply str (map middle-letter (last rows)))
     :checks {:selection-clue first-clue :odd-score-clue odd-clue :length-clue length-clue}
     :method "Supplied semantic selections; computed binary and letter extraction"}))
