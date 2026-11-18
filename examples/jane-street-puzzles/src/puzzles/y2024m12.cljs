(ns puzzles.y2024m12)

(def info {:id "2024-12-games-night" :category "wordplay" :description "Extract initials of manually identified missing game pieces."})

(def table [["Uno" "M" "Yellow"] ["Catan" "I" "Ore"] ["Risk" "S" "Ural"] ["Monopoly" "S" " "] ["Dominion" "I" "Silver"] ["Scrabble" "N" "U"] ["Sushi Go" "G" "Nigiri"] ["Chess" "O" "King"] ["Clue" "N" " "] ["Stratego" "E" "Miners"] ["Bananagram" "S" "Y"]])

(defn extract [rows column] (apply str (map (fn [row] (subs (nth row column) 0 1)) rows)))

(defn solve []
  (let [instruction (apply str (map second table)) message (extract table 2)]
    {:status :given-solution :answer "BATTLESHIP" :instruction instruction :message message :method :given-piece-identifications :checks {:instruction (= instruction "MISSINGONES") :message (= message "YOU SUNK MY")}}))
