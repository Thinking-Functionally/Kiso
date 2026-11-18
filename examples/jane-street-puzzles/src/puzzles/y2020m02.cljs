(ns puzzles.y2020m02
  (:require [puzzles.mixed-helpers :as h]))

(def info {:id "2020-02-single-cross" :category :probability :description "Single Cross: optimize one lattice crossing"})

(defn long-segment-primitive [d theta]
  (+ (* 2 theta) (* 2 d (js/Math.cos theta)) (* -1 d (js/Math.sin theta))
     (* (/ (* d d) 2) (js/Math.pow (js/Math.sin theta) 2))))

(defn probability [d]
  (cond
    (neg? d) (throw (js/Error. "Length must be nonnegative"))
    (<= d 1) (/ (* 2 d (- 2 d)) js/Math.PI)
    (<= d (js/Math.sqrt 2)) (/ (* 2 (+ (* 2 d d) (* -4 (js/Math.sqrt (- (* d d) 1))) (* -4 d) (* 4 (js/Math.acos (/ 1 d))) 3)) js/Math.PI)
    (< d (js/Math.sqrt 5)) (* (/ 4 js/Math.PI)
                              (- (long-segment-primitive d (js/Math.asin (/ 1 d)))
                                 (long-segment-primitive d (if (<= d 2) 0 (js/Math.acos (/ 2 d))))))
    :else 0))

(defn num-crossings-1d [length x]
  (js/Math.floor (+ (if (neg? length) (- 1 x) x) (js/Math.abs length))))

(defn num-crossings [d x y theta]
  (+ (num-crossings-1d (* d (js/Math.cos theta)) x)
     (num-crossings-1d (* d (js/Math.sin theta)) y)))

(defn projection-probabilities [length]
  [(max 0 (- 1 length)) (max 0 (- 1 (js/Math.abs (- length 1))))])

(defn angular-integral [d n]
  (* (/ 2 js/Math.PI)
     (h/simpson (fn [theta]
                  (let [[x0 x1] (projection-probabilities (* d (js/Math.cos theta)))
                        [y0 y1] (projection-probabilities (* d (js/Math.sin theta)))]
                    (+ (* x1 y0) (* x0 y1))))
                0 (/ js/Math.PI 2) n)))

(defn solve []
  {:status :solved :answer {:length 1 :probability (probability 1)}
   :checks {:angular-integral (angular-integral 1 4096)}
   :method "Piecewise angular integration: increasing to D=1, decreasing on (1,sqrt(2)); beyond sqrt(2), the one-crossing angular integrand is pointwise nonincreasing. No one-crossing segment exceeds sqrt(5)."})
