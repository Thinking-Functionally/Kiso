(ns puzzles.y2025m08)

(def info {:id "2025-08-dogs-playing-poker" :category "wordplay" :description "Index emoji names and apply modular Caesar shifts."})

(def table [["Flushed Face" 4 5 1 0] ["Drooling Face" 6 9 22 23] ["Cowboy Hat Face" 9 4 7 12] ["Woozy Face" 5 8 10 11] ["Anguished Face" 7 5 23 6] ["Pouting Cat" 1 8 16 0] ["Confounded Face" 5 6 23 0] ["Squinting Face with Tongue" 8 6 14 25]])

(defn shift-letter [letter amount] (js/String.fromCharCode (+ 65 (mod (+ (- (.charCodeAt letter 0) 65) amount) 26))))

(defn decode-row [[name c1 c2 n1 n2]]
  (let [letters (.replace (.toUpperCase name) #"\s+" "")]
    (str (shift-letter (subs letters (dec c1) c1) n1) (shift-letter (subs letters (dec c2) c2) n2))))

(defn solve []
  (let [message (apply str (map decode-row table))]
    {:status :given-solution :answer "KC,9C" :message message :method :given-emoji-and-count-identifications :checks {:message (= message "THECANINEOFCLUBS")}}))
