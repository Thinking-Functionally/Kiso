(ns kiso.extend-builtin-test
  (:require [clojure.test :refer [deftest is]]))

(defprotocol Kind (kind [x]) (twice [x]))

(extend-type number Kind (kind [_] :number) (twice [n] (* 2 n)))
(extend-type string Kind (kind [_] :string) (twice [s] (str s s)))
(extend-type boolean Kind (kind [_] :boolean) (twice [b] b))
(extend-type Keyword Kind (kind [_] :keyword) (twice [k] k))
(extend-type function Kind (kind [_] :function) (twice [f] f))
(extend-type vector Kind (kind [_] :vector) (twice [v] (into v v)))
(extend-type map Kind (kind [_] :map) (twice [m] m))
(extend-type set Kind (kind [_] :set) (twice [s] s))
(extend-type default Kind (kind [_] :other) (twice [x] x))

(defprotocol Only (only [x]))
(extend-protocol Only
  number (only [_] :n)
  nil (only [_] :nil))

(defrecord R [a])
(deftype Own [] Kind (kind [_] :own) (twice [this] this))

(deftest dispatch-on-builtin-types
  (is (= [:number :string :boolean :keyword :function :vector :map :set]
         (mapv kind [1 "a" true :k inc [1] {:a 1} #{1}])))
  (is (= 4 (twice 2)))
  (is (= "abab" (twice "ab")))
  (is (= [1 1] (twice [1]))))

(deftest default-and-precedence
  (is (= :other (kind nil)))
  (is (= :other (kind (->R 1))))
  (is (= :own (kind (Own.))))
  (is (= :n (only 1)))
  (is (= :nil (only nil))))

(deftest satisfies-and-implements
  (is (satisfies? Only 1))
  (is (satisfies? Only nil))
  (is (not (satisfies? Only "s")))
  (is (satisfies? Kind (->R 1)))
  (is (not (implements? Kind 1)))
  (is (implements? Kind (Own.))))
