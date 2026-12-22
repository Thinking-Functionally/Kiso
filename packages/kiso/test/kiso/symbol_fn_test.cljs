(ns kiso.symbol-fn-test
  (:require [clojure.test :refer [deftest is]]))

(deftest symbol-input-types
  (is (= "a" (namespace (symbol "a/b"))))
  (is (= "b" (name (symbol "a/b"))))
  (is (= "/" (name (symbol "/"))))
  (is (= 'a/b (symbol "a/b")))
  (is (= 'a/b (symbol :a/b)))
  (is (= 'a/b (symbol 'a/b)))
  (is (= 'user/id (symbol "user" "id")))
  (is (= 'id (symbol nil "id")))
  (is (nil? (namespace (symbol nil "id"))))
  (let [f symbol]
    (is (= ['a 'b/c] (vec (map f ["a" "b/c"]))))))
