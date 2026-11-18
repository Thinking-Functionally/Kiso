(ns puzzles.y2023m08
  (:require [puzzles.middle-helpers :as h]))

(def info {:id "2023-08-single-cross-2" :category "geometric-probability" :description "立方格一次穿越嘅最優線段長度"})

(defn probability [d]
  (/ (* d (+ (* 3 d d) (* -16 d) (* 6 js/Math.PI))) (* 4 js/Math.PI)))

(defn derivative [d]
  (/ (+ (* 9 d d) (* -32 d) (* 6 js/Math.PI)) (* 4 js/Math.PI)))

(defn angular-probability [d n]
  (* (/ 4 js/Math.PI)
     (h/integrate (fn [theta]
                    (h/integrate (fn [phi]
                                   (let [x (* d (js/Math.cos theta) (js/Math.sin phi))
                                         y (* d (js/Math.sin theta) (js/Math.sin phi))
                                         z (* d (js/Math.cos phi))]
                                     (* (js/Math.sin phi) (+ (* x (- 1 y) (- 1 z)) (* (- 1 x) y (- 1 z)) (* (- 1 x) (- 1 y) z)))))
                                 0 (/ js/Math.PI 2) n))
                  0 (/ js/Math.PI 4) n)))

(defn solve []
  (let [d (/ (- 16 (js/Math.sqrt (- 256 (* 54 js/Math.PI)))) 9) p (probability d)]
    {:status :solved :answer [d p] :precision 1e-9 :optimal false
     :method :analytic-stationary-point
     :checks {:derivative (derivative d) :quadrature-residual (- (angular-probability d 64) p)
              :domain [0 1] :global-caveat "Reference locates optimum below 1 experimentally, not by a global proof."}}))
