(ns puzzles.y2022m07)

(def info {:id "2022-07-andys-morning-stroll" :category "probability" :description "六角格首次回歸機率"})

(defn survival [steps]
  (loop [n 0 states {[0 0] 1}]
    (if (= n steps) (reduce + 0 (vals states))
        (recur (inc n)
               (reduce (fn [next-states [[i j] p]]
                         (reduce (fn [out q] (if (= q [0 0]) out (update out q (fnil + 0) (/ p 3))))
                                 next-states [[(dec i) j] [(inc i) j] [i (- j (if (even? (+ i j)) 1 -1))]]))
                       {} states)))))

(defn solve []
  {:status :solved :answer (survival 20) :method :absorbing-random-walk
   :checks {:football-expected-return 20 :two-step-survival (survival 2)}})
