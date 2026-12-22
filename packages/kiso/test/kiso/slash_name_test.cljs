(ns kiso.slash-name-test
  (:require [clojure.test :refer [deftest is]]))

(def plain (keyword nil "km/h"))
(def split (keyword "km/h"))

(defmacro in-macro [] (keyword nil "km/h"))

(deftest nil-namespace-keeps-the-whole-name
  (is (nil? (namespace plain)))
  (is (= "km/h" (name plain)))
  (is (= ":km/h" (str plain)))
  (is (= "km/h" (name (in-macro))))
  (is (= "h" (name split))))

(deftest keywords-are-equal-by-full-name
  (is (= plain split))
  (is (= split plain))
  (is (= plain :km/h))
  (is (not= plain (keyword "m/h")))
  (is (= (hash plain) (hash split)))
  (is (= 0 (compare plain split))))

(deftest collections-find-either-form
  (is (= 1 (get {:km/h 1} plain)))
  (is (= 1 (get {plain 1} :km/h)))
  (is (= 1 (plain {:km/h 1})))
  (is (contains? #{:km/h} plain))
  (is (= 1 (count (assoc {plain 1} :km/h 2))))
  (is (= 1 (get (zipmap (map keyword ["a" "b" "c" "d" "e" "f" "g" "h" "i" "km/h"]) (repeat 1)) plain)))
  (is (= 1 (count (conj (sorted-set plain) :km/h)))))

(deftest symbols-behave-the-same-way
  (is (nil? (namespace (symbol nil "a/b"))))
  (is (= "a/b" (name (symbol nil "a/b"))))
  (is (= 'a/b (symbol nil "a/b")))
  (is (= (hash 'a/b) (hash (symbol nil "a/b"))))
  (is (= 1 (get {'a/b 1} (symbol nil "a/b")))))
