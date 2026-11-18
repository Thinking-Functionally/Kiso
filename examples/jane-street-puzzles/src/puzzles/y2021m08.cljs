(ns puzzles.y2021m08
  (:require [puzzles.math :as math]))

(def info {:id "2021-08-robot-tug-of-war" :category "probability" :description "Solve the reflected integral equation for the fair starting position."})

(defn win-probability [x]
  (/ (js/Math.sin (+ x (/ js/Math.PI 4)))
     (js/Math.sin (+ 0.5 (/ js/Math.PI 4)))))

(defn integral-residual [x]
  (- (win-probability x)
     (- 1 (math/simpson (fn [v] (win-probability (- v))) x 0.5 256))))

(defn solve []
  (let [x (- (js/Math.asin (/ (js/Math.sin (+ 0.5 (/ js/Math.PI 4))) 2)) (/ js/Math.PI 4))
        samples [-0.5 x 0 0.25 0.5]]
    {:status :approximate :answer x :win-probability (win-probability x)
     :checks {:fairness (- (win-probability x) 0.5)
              :boundary (- (win-probability 0.5) 1)
              :integral-residuals (mapv integral-residual samples)
              :sample-positions samples}
     :formula "p(x)=sin(x+pi/4)/sin(1/2+pi/4); x=asin(sin(1/2+pi/4)/2)-pi/4"
     :precision "IEEE-754 double; independent Simpson integral-equation residuals"}))
