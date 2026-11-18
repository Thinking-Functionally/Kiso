(ns puzzles.y2022m03
  (:require [puzzles.mixed-helpers :as h]))

(def info {:id "2022-03-hidden-warning" :category :wordplay :description "Hidden Warning: manual clue answers and honest raw extraction"})

(def rows
  [["Early stage of an animal" "BABY" "AB" "B"]
   ["Early stage of a plant" "SEED" "CD" ""]
   ["Creepy" "EERIE" "E" "R"]
   ["Reviled image that might fire up a crowd?" "EFFIGY" "FG" "I"]
   ["In minesweeper, it means you're surrounded" "EIGHT" "H" ""]
   ["Spiced brew" "CHAI" "I" ""] ["Tapper on CNN" "JAKE" "JK" ""]
   ["Iron or Bronze" "AGE" "" "GE"] ["Iron but not bronze" "ELEMENT" "LMN" "T"]
   ["Boy on 'The Andy Griffith Show'" "OPIE" "OP" ""] ["Signal" "CUE" "Q" ""]
   ["Suspect, once apprehended" "ARRESTEE" "RST" ""] ["'__ got mail'" "YOUVE" "UV" ""]
   ["Raise the stakes yet again, in backgammon" "REDOUBLE" "" "R"]
   ["First mammal to be cloned" "EWE" "W" ""] ["Outer: prefix" "EXO" "X" "O"]
   ["With consideration" "WISELY" "YZ" "L"]])

(defn solve []
  {:status :given-solution :answer "BRIDGETROLL" :rows rows
   :raw-extraction (h/join "" (map (fn [row] (nth row 3)) rows))
   :method "Source's supplied clues/extras concatenate to BRIGETROL, not BRIDGETROLL. Final interpretation is manual and preserves this mismatch."})
