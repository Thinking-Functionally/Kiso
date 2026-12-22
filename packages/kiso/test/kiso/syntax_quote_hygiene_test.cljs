(ns kiso.syntax-quote-hygiene-test
  (:require [clojure.test :refer [deftest is]]
            [clojure.string :as s]))

(def base 100)
(defn helper [x] [:helped x])

(defmacro to-str [x] `(str ~x))
(defmacro call-helper [x] `(helper ~x))
(defmacro add-base [x] `(+ base ~x))
(defmacro with-gensym [x] `(let [v# ~x] (when v# (inc v#))))
(defmacro nested [x] `(to-str (call-helper ~x)))
(defmacro anaphoric [x] `(let [~'it ~x] ~'it))
(defmacro quoted [] `(quote a))
(defmacro sym-ns [] (namespace (first `(abc))))
(defmacro make-fn [n] `(fn [~n] (count [~n ~n])))
(defmacro def-it [n v] `(def ~n ~v))

(def-it defined-by-macro 5)

(defn core-param [str] (to-str str))
(defn core-let [] (let [str :local helper :local base 1 + -] [(to-str 1) (call-helper 2) (add-base 3)]))
(defn own-param [helper base] (vector (call-helper helper) (add-base base)))
(deftype Box [helper] )
(defprotocol Poke (poke [this]))
(deftype Field [helper base] Poke (poke [_] [(call-helper helper) (add-base base)]))

(deftest templates-are-not-captured-by-locals
  (is (= "a" (core-param "a")))
  (is (= ["1" [:helped 2] 103] (core-let)))
  (is (= [[:helped 1] 102] (own-param 1 2)))
  (is (= [[:helped 3] 104] (poke (Field. 3 4)))))

(deftest templates-keep-working
  (is (= 2 (with-gensym 1)))
  (is (= "[:helped 1]" (nested 1)))
  (is (= 7 (anaphoric 7)))
  (is (= 'a (quoted)))
  (is (nil? (sym-ns)))
  (is (= 2 ((make-fn y) 1)))
  (is (= 5 defined-by-macro)))

(defmacro check-throws-qualified [x] `(is (thrown? :default ~x)))

(deftest assertions-work-inside-templates
  (check-throws-qualified (throw (ex-info "boom" {}))))
