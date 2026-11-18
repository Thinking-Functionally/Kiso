(ns puzzles.y2024m04 (:require [puzzles.recent-helpers :as h]))

(def info {:id "2024-04-robot-capture-the-flag" :category "optimization" :description "Minimize Aaron's capture probability over Erin's radius."})

(defn probability [x]
  (let [s (js/Math.sqrt (* x (- 2 x)))]
    (/ (+ (* (+ 32 (* 3 js/Math.PI)) x x) (* -8 (+ 1 x) s) (* 24 (js/Math.acos s))) (* 24 js/Math.PI))))

(defn conditional [x r]
  (if (<= r (/ x 2)) 1
      (/ (js/Math.acos (min 1 (/ (js/Math.sqrt (* x (- (* 2 r) x))) r))) js/Math.PI)))

(defn radial-integrand [x t]
  (let [scale (- 1 (/ x 2))
        r (+ (/ x 2) (* scale t t))]
    (* 4 t scale r (conditional x r))))

(defn solve []
  (let [x (h/minimum probability 0 1)
        answer (probability x)
        numeric (+ (h/square (/ x 2)) (h/integral (fn [t] (radial-integrand x t)) 0 1 4000))]
    {:status :solved :answer answer :radius x :checks {:quadrature numeric :residual (- numeric answer) :derivative (h/derivative probability x)} :precision "IEEE-754; transformed radial Simpson check"}))
