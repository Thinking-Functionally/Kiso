(ns puzzles.y2014m01
  (:require [puzzles.solver :as z]))

(def info {:id "2014-01-sum-of-squares" :category "optimization" :description "Maximize the digit sum of a 5 by 5 grid with divisible rows and columns."})

(defn divisible [ctx digits divisor]
  (let [weights (mapv #(mod % divisor) [10000 1000 100 10 1])
        terms (mapv (fn [digit weight] (z/mul digit weight)) digits weights)]
    (z/eq (z/mod (z/sum ctx (into-array terms)) divisor) 0)))

(defn constraints [ctx cells]
  (let [rows (mapv vec (partition 5 cells))
        columns (apply mapv vector rows)]
    (vec (concat
           (mapcat (fn [x] [(z/ge x 0) (z/le x 9)]) cells)
           (map-indexed (fn [i row] (divisible ctx row (inc i))) rows)
           (map-indexed (fn [j column] (divisible ctx column (+ j 6))) columns)))))

(defn certify [ctx rules total score]
  (let [proof (z/solver ctx)]
    (z/assert proof (into-array (conj rules (z/gt total score))))
    (.then (.check proof)
           (fn [status]
             (if (= status "unsat") true
                 (throw (js/Error. (str "Digit-sum optimality was not proved: " status))))))))

(defn optimize-grid [ctx]
  (let [cells (mapv #(z/integer ctx (str "digit_" %)) (range 25))
        rules (constraints ctx cells)
        total (z/sum ctx (into-array cells))
        optimizer (z/optimize ctx)]
    (z/assert optimizer (into-array rules))
    (.maximize optimizer total)
    (.then (.check optimizer)
           (fn [status]
             (when-not (= status "sat")
               (throw (js/Error. (str "Z3 Optimize did not finish: " status))))
             (let [model (.model optimizer)
                   digits (mapv #(z/value model %) cells)
                   score (reduce + 0 digits)]
               (.then (certify ctx rules total score)
                      (fn [optimal]
                        {:status :solved
                         :answer {:digit-sum score :decimal (apply str digits)}
                         :grid (mapv vec (partition 5 digits))
                         :checks {:optimal optimal}
                         :method "Z3 Optimize with reduced modular weights, followed by an unsatisfiable strictly-better bound"})))))))

(defn solve [] (.then (z/context) optimize-grid))
