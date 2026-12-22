(ns kiso.macro-names-test
  (:require [clojure.test :refer [deftest is]]))

(defmacro kw-from-string [] (keyword "a/b"))
(defmacro kw-from-symbol [] (keyword 'z))
(defmacro kw-from-keyword [] (keyword :a/b))
(defmacro kw-two [] (keyword "user" "id"))
(defmacro kw-nil-ns [] (keyword nil "id"))
(defmacro kw-ns [] (namespace (keyword "a/b")))
(defmacro sym-from-string [] (list 'quote (symbol "a/b")))
(defmacro sym-from-keyword [] (list 'quote (symbol :q/r)))
(defmacro sym-two [] (list 'quote (symbol "user" "id")))

(deftest keyword-inside-macros
  (is (= :a/b (kw-from-string)))
  (is (= "a" (namespace (kw-from-string))))
  (is (= :z (kw-from-symbol)))
  (is (= :a/b (kw-from-keyword)))
  (is (= :user/id (kw-two)))
  (is (= :id (kw-nil-ns)))
  (is (= "a" (kw-ns))))

(deftest symbol-inside-macros
  (is (= "a" (namespace (sym-from-string))))
  (is (= "b" (name (sym-from-string))))
  (is (= 'q/r (sym-from-keyword)))
  (is (= 'user/id (sym-two))))
