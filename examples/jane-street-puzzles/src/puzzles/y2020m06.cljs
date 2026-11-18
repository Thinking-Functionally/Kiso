(ns puzzles.y2020m06)

(def info {:id "2020-06-circle-time" :category "geometry" :description "Sum the self-similar ring areas using the positive geometric scale factor."})

(defn solve []
  (let [root3 (js/Math.sqrt 3)
        x (/ (+ 1 (* 2 root3) (* -2 (js/Math.sqrt (+ 1 root3)))) 3)
        z (/ x root3)
        y (- (/ 1 3) z)
        p (/ 2 (* 3 (- 1 (* x x))))]
    {:status :approximate :answer p
     :scale x :geometry {:x x :y y :z z}
     :checks {:positive (and (pos? x) (pos? y) (pos? z) (< x 1))
              :definition (- (* 3 (+ y z)) 1)
              :tangent (- (* 4 x x) (* x x) (* 9 z z))
              :pythagorean (- (* (+ 1 x) (+ 1 x)) (* (+ 1 (* 3 y)) (+ 1 (* 3 y))) (* x x))
              :area (- p (/ 2 3) (* x x p))}
     :formula "x=(1+2*sqrt(3)-2*sqrt(1+sqrt(3)))/3; p=2/(3*(1-x^2))"
     :precision "IEEE-754 double evaluation of an analytic expression"}))
