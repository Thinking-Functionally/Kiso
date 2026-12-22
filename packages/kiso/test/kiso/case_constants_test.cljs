(ns kiso.case-constants-test
  (:require [clojure.test :refer [deftest is]]))

(deftest case-constants-are-not-evaluated
  (is (= :yes (case (symbol "x") x :yes :no)))
  (is (= :no (case (symbol "y") x :yes :no)))
  (is (= :yes (case (symbol "b") (a b) :yes :no)))
  (is (= :yes (case (symbol nil "a/b") a/b :yes :no))))

(deftest case-matches-by-value
  (is (= :yes (case (keyword nil "km/h") :km/h :yes :no)))
  (is (= :yes (case (keyword "km/h") :km/h :yes :no)))
  (is (= :yes (case (vec [1 2]) [1 2] :yes :no)))
  (is (= :yes (case (str "a" "b") "ab" :yes :no)))
  (is (= :yes (case (+ 1 1) 2 :yes :no))))
