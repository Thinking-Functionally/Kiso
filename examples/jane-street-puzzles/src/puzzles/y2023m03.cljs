(ns puzzles.y2023m03
  (:require [puzzles.middle-helpers :as h]))

(def info {:id "2023-03-robot-long-jump" :category "game-theory" :description "隨機跳遠嘅對稱閾值均衡"})

(defn cdf [l s]
  (let [v (cond (< s l) 0
                (< s 1) (/ (* (- s l) (- s l)) 2)
                (< s (+ 1 l)) (/ (* (- 1 l) (- (* 2 s) l 1)) 2)
                (< s 2) (+ (* (- s 1 l) (- 2 s)) (/ (* (- 2 s) (- 2 s)) 2) (* (- 1 l) (- s 1)))
                :else (- 1 l))]
    (+ 1 (* (+ v l -1) (js/Math.exp l)))))

(defn density [l s]
  (* (js/Math.exp l)
     (cond (< s l) 0 (< s 1) (- s l) (< s (+ 1 l)) (- 1 l) (< s 2) (- 2 s) :else 0)))

(defn win [l m]
  (let [a (cdf l 0) b (cdf m 0)
        cuts (sort (distinct [0 l m 1 (+ 1 l) (+ 1 m) 2]))
        q (reduce + 0 (map (fn [[x y]] (h/integrate (fn [s] (* (density l s) (- (cdf m s) b))) x y 8)) (map vector cuts (rest cuts))))]
    (/ (+ (* (- 1 a) b) q) (- 1 (* a b)))))

(defn gradient [l]
  (/ (- (win (+ l 1e-5) l) (win (- l 1e-5) l)) 2e-5))

(defn solve []
  (let [l (h/bisect gradient 0.3 0.6 36)]
    {:status :solved :answer (cdf l 0) :method :piecewise-polynomial-quadrature :precision 1e-8
     :checks {:threshold l :stationarity (gradient l) :symmetric-win (win l l)
              :normalization (+ (cdf l 0) (h/integrate (fn [s] (density l s)) l 1 100)
                                (h/integrate (fn [s] (density l s)) 1 (+ 1 l) 100)
                                (h/integrate (fn [s] (density l s)) (+ 1 l) 2 100))}}))
