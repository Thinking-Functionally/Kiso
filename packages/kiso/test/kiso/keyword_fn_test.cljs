(ns kiso.keyword-fn-test
  (:require [clojure.test :refer [deftest is]]))

(deftest keyword-one-arg
  (is (= :y (keyword :y)))
  (is (= :a/b (keyword :a/b)))
  (is (= :a/b (keyword 'a/b)))
  (is (= :a/b (keyword "a/b")))
  (is (= "a" (namespace (keyword "a/b"))))
  (is (= "b" (name (keyword "a/b"))))
  (is (= "/" (name (keyword "/"))))
  (is (nil? (keyword nil))))

(deftest keyword-two-args
  (is (= :user/id (keyword "user" "id")))
  (is (= "user" (namespace (keyword "user" "id"))))
  (is (= "id" (name (keyword "user" "id"))))
  (is (= :id (keyword nil "id"))))

(deftest keyword-as-a-value
  (let [f keyword]
    (is (= :user/id (f "user" "id")))
    (is (= [:a :b/c] (vec (map f ["a" "b/c"]))))
    (is (= :n/x (apply keyword ["n" "x"])))))
