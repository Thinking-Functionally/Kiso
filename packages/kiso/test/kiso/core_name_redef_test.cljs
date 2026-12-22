(ns kiso.core-name-redef-test
  (:require [clojure.test :refer [deftest is]]))

(def vector 10)
(def keyword 20)
(def vec 30)
(def list 40)
(def first 50)
(defn hash-set [x] [:mine x])
(defn count [_] :mine)

(defn first-of [v] (nth v 0))

(deftest own-definitions-win
  (is (= 10 vector))
  (is (= 20 keyword))
  (is (= 40 list))
  (is (= 50 first))
  (is (= :mine (count [1])))
  (is (= :mine (first-of (hash-set 1)))))

(deftest literals-and-macros-still-use-core
  (is (= :a :a))
  (is (= #{1 2} #{2 1}))
  (is (= {:a 1} {:a 1}))
  (is (= [1 2] (for [x [1 2]] x)))
  (is (= [] (for [x []] x)))
  (is (= '() ()))
  (is (= 1 (when-first [x [1]] x)))
  (is (= [1 2] (let [[a b] [1 2]] [a b]))))

(defn add [a b] [:mine a b])
(def eq 60)

(deftest operators-are-not-claimed-by-munged-names
  (is (= 3 (+ 1 2)))
  (is (= 60 eq))
  (is (= :mine (nth (add 1 2) 0))))
