(ns puzzles.y2021m12
  (:require [puzzles.mixed-helpers :as h]))

(def info {:id "2021-12-robot-archery" :category :probability :description "Robot Archery: six coupled probability ODEs"})

(defn derivative [x [a b c d e f]]
  (let [ap (- 1 a) bp (- 1 b c) cp (+ (- b a) (* (- 1 x) ap))
        dp (- 1 d e f) ep (+ (- d b) (* (- 1 x) bp))
        fp (+ (- e c) (* (- 1 x) cp))]
    [ap bp cp dp ep fp]))

(defn advance [state delta scale]
  (mapv (fn [a b] (+ a (* scale b))) state delta))

(defn rk4 [x state step]
  (let [k1 (derivative x state)
        k2 (derivative (+ x (/ step 2)) (advance state k1 (/ step 2)))
        k3 (derivative (+ x (/ step 2)) (advance state k2 (/ step 2)))
        k4 (derivative (+ x step) (advance state k3 step))
        weighted (mapv (fn [a b c d] (/ (+ a (* 2 b) (* 2 c) d) 6)) k1 k2 k3 k4)]
    (advance state weighted step)))

(defn integrate [n]
  (loop [i 0 state [0 0 0 0 0 0]]
    (if (= i n) state (recur (inc i) (rk4 (/ i n) state (/ 1 n))))))

(defn closed-form []
  (+ (* (/ (* -5 (js/Math.sqrt 2)) 4) (js/Math.sin (+ (/ js/Math.PI 4) 1)))
     (* (js/Math.exp -0.5) (js/Math.cos (/ (js/Math.sqrt 3) 2)))
     (/ (js/Math.exp -1) 2)
     (* (/ (* 5 (js/Math.sqrt 3)) 3) (js/Math.exp -0.5) (js/Math.sin (/ (js/Math.sqrt 3) 2)))))

(defn probabilities [[a b c d e f]]
  {:p21 a :p22 (- 1 a) :p31 b :p32 c :p33 (- 1 b c)
   :p41 d :p42 e :p43 f :p44 (- 1 d e f)})

(defn solve []
  (let [coarse (probabilities (integrate 256)) fine (probabilities (integrate 512))
        exact (closed-form)]
    {:status :approximate :answer (:p44 fine) :probabilities fine
     :checks {:closed-form exact :closed-form-error (js/Math.abs (- (:p44 fine) exact))
              :refinement-error (js/Math.abs (- (:p44 coarse) (:p44 fine))) :steps 512}
     :method "Fourth-order Runge-Kutta on the six probability equations; independent closed-form and step-halving checks."}))
