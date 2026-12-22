(ns kiso.list-identity-test
  (:require [clojure.test :refer [deftest is]]
            [clojure.walk :as walk]))

(defprotocol Kind (kind [x]))
(extend-type list Kind (kind [_] :list))
(extend-type default Kind (kind [_] :other))

(deftest real-lists
  (is (list? '(1 2)))
  (is (list? ()))
  (is (list? (list 1)))
  (is (list? (apply list [1 2])))
  (is (list? (conj '(1) 0)))
  (is (list? (conj nil 1)))
  (is (list? (into '() [1 2])))
  (is (list? (rest '(1 2))))
  (is (list? (next '(1 2))))
  (is (list? (rest (rest '(1 2 3)))))
  (is (list? (conj (rest '(1 2)) 0)))
  (is (list? (pop '(1 2))))
  (is (list? (pop (rest '(1 2 3)))))
  (is (list? (empty '(1 2))))
  (is (list? (reverse '(1 2))))
  (is (list? (cons 1 nil)))
  (is (list? (cons 1 '(2))))
  (is (list? (conj (cons 1 nil) 0)))
  (is (list? (rest (list 1))))
  (is (list? (walk/postwalk identity '(1 2))))
  (is (list? (with-meta '(1) {:a 1}))))

(deftest other-seqs-are-not-lists
  (is (not (list? (reverse [1 2]))))
  (is (not (list? (seq [1 2]))))
  (is (not (list? (rest [1 2]))))
  (is (not (list? (next [1 2]))))
  (is (not (list? (map inc [1]))))
  (is (not (list? (range 3))))
  (is (not (list? (sort [2 1]))))
  (is (not (list? (keys {:a 1}))))
  (is (not (list? ((fn [& xs] xs) 1 2))))
  (is (not (list? [1]))))

(deftest seq-predicate
  (is (seq? '(1)))
  (is (seq? (cons 1 nil)))
  (is (seq? (seq [1])))
  (is (seq? (map inc [1])))
  (is (seq? (range 3)))
  (is (not (seq? [1])))
  (is (not (seq? nil)))
  (is (not (seq? "a"))))

(deftest non-lists-behave-as-before
  (is (= '(1 2) (cons 1 '(2))))
  (is (= "(1 2)" (pr-str (cons 1 '(2)))))
  (is (= "(2 1)" (pr-str (sort > [1 2]))))
  (is (= 0 (first (conj (cons 1 nil) 0))))
  (is (= 3 (peek (rest '(2 3))))))

(deftest extend-type-list-matches-list?
  (is (= [:list :list :list] (mapv kind ['(1) (next '(1 2)) (conj '() 1)])))
  (is (= [:list :other :other] (mapv kind [(cons 1 nil) (seq [1]) (range 3)]))))

(deftest lists-from-the-reader
  (is (list? (read-string "(1 2)")))
  (is (list? (first (read-string "((1) 2)"))))
  (is (not (list? (read-string "[1]")))))

(deftest every-empty-list-is-the-empty-list
  (is (list? (range 0)))
  (is (list? (sort [])))
  (is (= :list (kind (range 0)))))

(deftest eager-seqs-are-still-counted
  (is (counted? (range 3)))
  (is (counted? (sort [2 1])))
  (is (counted? '(1)))
  (is (counted? (rest '(1 2))))
  (is (counted? [1]))
  (is (not (counted? (map inc [1])))))
