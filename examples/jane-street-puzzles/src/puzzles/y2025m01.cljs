(ns puzzles.y2025m01)

(def info {:id "2025-01-somewhat-square-sudoku-ortools" :category "constraint" :description "Maximize the common divisor of nine Sudoku row numbers."})

(def input-grid [[-1 -1 -1 -1 -1 -1 -1 2 -1]
                 [-1 -1 -1 -1 2 -1 -1 -1 5]
                 [-1 2 -1 -1 -1 -1 -1 -1 -1]
                 [-1 -1 0 -1 -1 -1 -1 -1 -1]
                 [-1 -1 -1 -1 -1 -1 -1 -1 -1]
                 [-1 -1 -1 2 -1 -1 -1 -1 -1]
                 [-1 -1 -1 -1 0 -1 -1 -1 -1]
                 [-1 -1 -1 -1 -1 2 -1 -1 -1]
                 [-1 -1 -1 -1 -1 -1 5 -1 -1]])

(defn divisors [n]
  (vec (mapcat (fn [d] (when (zero? (mod n d))
                        (if (= (* d d) n) [d] [d (quot n d)])))
               (range 1 (inc (js/Math.floor (js/Math.sqrt n)))))))

(defn gcd [a b]
  (if (zero? b) a (recur b (mod a b))))

(defn row-number [row] (reduce (fn [a b] (+ (* a 10) b)) 0 row))

(defn decimal-row [n]
  (mapv (fn [c] (js/Number c)) (.split (.padStart (str n) 9 "0") "")))

(defn permitted-row? [row omitted]
  (and (= 9 (count row)) (= 9 (count (set row)))
       (not (some (fn [d] (= d omitted)) row))))

(defn row-candidates [g omitted]
  (vec (filter (fn [row] (permitted-row? row omitted))
               (map (fn [k] (decimal-row (* k g)))
                    (range 1 (inc (quot 987654320 g)))))))

(defn matches-clues? [r row]
  (every? (fn [c] (let [given (get-in input-grid [r c])]
                    (or (neg? given) (= given (nth row c))))) (range 9)))

(defn different-boxes? [row other]
  (every? (fn [b]
            (empty? (filter (set (subvec row b (+ b 3))) (subvec other b (+ b 3)))))
          [0 3 6]))

(defn compatible? [r row board]
  (every? (fn [[s other]]
            (and (every? (fn [c] (not= (nth row c) (nth other c))) (range 9))
                 (or (not= (quot r 3) (quot s 3)) (different-boxes? row other))))
          board))

(defn arrange-rows [domains board]
  (if (empty? domains)
    (mapv (fn [r] (get board r)) (range 9))
    (let [remaining (mapv (fn [[r rows]] [r (vec (filter (fn [row] (compatible? r row board)) rows))]) domains)
          chosen (first (sort-by (fn [[r rows]] [(count rows) r]) remaining))
          r (first chosen) rows (second chosen)
          rest-domains (vec (filter (fn [[s _]] (not= s r)) remaining))]
      (some (fn [row] (arrange-rows rest-domains (assoc board r row))) rows))))

(defn candidates []
  (vec (sort-by (fn [[o g]] [(- g) o])
                (for [o (range 10) :when (not (contains? #{0 2 5} o))
                      g (divisors (* 111111111 (- 45 o)))
                      :when (<= 1 g 98765432)] [o g]))))

(defn units [grid]
  (concat grid
          (map (fn [c] (mapv (fn [r] (get-in grid [r c])) (range 9))) (range 9))
          (for [a [0 3 6] b [0 3 6]]
            (vec (for [r (range a (+ a 3)) c (range b (+ b 3))] (get-in grid [r c]))))))

(defn valid-grid? [grid omitted g]
  (and (= 9 (count grid))
       (every? (fn [row] (permitted-row? row omitted)) (units grid))
       (every? (fn [r] (matches-clues? r (nth grid r))) (range 9))
       (every? (fn [row] (let [n (row-number row)] (and (>= n g) (zero? (mod n g))))) grid)))

(defn domains-for [rows]
  (mapv (fn [r] [r (vec (filter (fn [row] (matches-clues? r row)) rows))]) (range 9)))

(defn nonempty-domains? [domains] (every? (fn [[_ rows]] (seq rows)) domains))

(defn solved-result [grid o g excluded]
  (let [numbers (mapv row-number grid) actual (reduce gcd numbers)]
    (when-not (and (= actual g) (valid-grid? grid o g)) (throw (js/Error. "Sudoku verification failed")))
    {:status :solved :answer g :grid grid :omitted o :rows numbers
     :optimal true :excluded excluded
     :checks {:sudoku true :clues true :divisibility true :gcd actual :larger-candidates-exhausted true}
     :method "Descending complete divisors of 111111111*(45-omitted); all row multiples and complete MRV row search"}))

(defn solve []
  (let [started (js/Date.now)]
    (loop [todo (candidates) excluded []]
      (when (> (- (js/Date.now) started) 120000)
        (throw (js/Error. "Sudoku exhaustive candidate search exceeded 120000 ms")))
      (when (empty? todo) (throw (js/Error. "No Sudoku solution in the complete candidate set")))
      (let [[o g] (first todo) rows (row-candidates g o) domains (domains-for rows)
            grid (when (nonempty-domains? domains) (arrange-rows domains {}))]
        (if grid
          (solved-result grid o g excluded)
          (recur (rest todo)
                 (conj excluded {:omitted o :gcd g :rows (count rows)
                                 :reason (if (nonempty-domains? domains) "incompatible-sudoku" "empty-row-domain")})))))))
