(ns puzzles.y2023m01)

(def info {:id "2023-01-lesses-more" :category "number-theory" :description "四元差分序列嘅長壽命候選"})

(defn difference [[a b c d]]
  [(js/Math.abs (- b a)) (js/Math.abs (- c b)) (js/Math.abs (- d c)) (js/Math.abs (- a d))])

(defn lifetime [tuple]
  (loop [x tuple n 1]
    (if (every? zero? x) n (recur (difference x) (inc n)))))

(defn predecessor [[a q u v]]
  (let [b (- v q u) c (* 2 (- v u)) d (- (* 3 v) q u)
        k (if (some odd? [b c d]) 2 1)]
    [0 (/ (* k b) 2) (/ (* k c) 2) (/ (* k d) 2)]))

(defn candidate [limit]
  (loop [x [0 1 0 1] previous nil]
    (if (> (apply max x) limit) previous (recur (predecessor x) x))))

(defn solve []
  (let [x (candidate 10000000)]
    {:status :solved :answer x :optimal false :method :reference-conjectural-recurrence
     :checks {:lifetime (lifetime x) :next-exceeds-limit (> (apply max (predecessor x)) 10000000)}}))
