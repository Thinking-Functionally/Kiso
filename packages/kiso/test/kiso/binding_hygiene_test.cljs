(ns kiso.binding-hygiene-test
  (:require [clojure.test :refer [deftest is]]
            [clojure.string :as str]))

(def ifn 70)
(def table {:a 2})

(defn literal-params [vector keyword truthy] (if truthy [vector :k] :no))
(defn map-params [hash-map] {:v hash-map})
(defn for-param [seq] (vec (for [x seq] x)))
(defn doseq-params [seq first next]
  (let [seen (atom [])]
    (doseq [x seq] (swap! seen conj [x first next]))
    @seen))
(defn destructure-params [get nth {:keys [a]} [b]] [get nth a b])
(defn rest-params [vector & more] [vector (clojure.core/count more)])
(defprotocol Peek (peek-fields [this]))
(deftype Holder [vector keyword]
  Peek
  (peek-fields [_] [vector keyword :x]))

(deftest params-do-not-shadow-the-runtime
  (is (= [1 :k] (literal-params 1 2 true)))
  (is (= :no (literal-params 1 2 false)))
  (is (= {:v 5} (map-params 5)))
  (is (= [1 2] (for-param [1 2])))
  (is (= [[1 :f :n]] (doseq-params [1] :f :n)))
  (is (= [:g :n 1 2] (destructure-params :g :n {:a 1} [2])))
  (is (= [1 2] (rest-params 1 2 3))))

(deftest locals-and-fields-do-not-shadow-the-runtime
  (is (= [1] ((fn [truthy] (if truthy [truthy] nil)) 1)))
  (is (= [3 :x] (letfn [(vector [n] n)] [(vector 3) :x])))
  (is (= [2] (loop [keyword 0] (if (< keyword 2) (recur (inc keyword)) [keyword]))))
  (is (= [1 2 :x] (peek-fields (Holder. 1 2)))))

(deftest own-ifn-does-not-collide
  (is (= 70 ifn))
  (is (= 2 (table :a))))

(defn trim-param [str] (str/trim str))

(deftest params-do-not-shadow-namespace-aliases
  (is (= "a" (trim-param " a "))))
