(ns kiso.filterv-test
  (:require [clojure.test :refer [deftest is]]))

(deftest filterv-returns-a-vector
  (is (= [1 3] (filterv odd? [1 2 3])))
  (is (vector? (filterv odd? '(1 2 3))))
  (is (= [] (filterv odd? nil)))
  (is (vector? (filterv odd? nil))))

(deftest filterv-as-a-value
  (let [f filterv]
    (is (= [2] (f even? [1 2 3])))))
