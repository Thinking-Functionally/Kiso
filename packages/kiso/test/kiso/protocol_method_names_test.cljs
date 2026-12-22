(ns kiso.protocol-method-names-test
  (:require [clojure.test :refer [deftest is]]))

(defprotocol Shape
  (side-count [this])
  (flat? [this])
  (grow! [this]))

(deftype Line []
  Shape
  (side-count [_] 1)
  (flat? [_] true)
  (grow! [_] :grown))

(defrecord Square [w]
  Shape
  (side-count [_] 4)
  (flat? [_] false)
  (grow! [_] w))

(defprotocol Tag (tag-name [this]))
(extend-type String Tag (tag-name [_] :string))

(deftest hyphenated-and-punctuated-method-names
  (is (= [1 true :grown] [(side-count (Line.)) (flat? (Line.)) (grow! (Line.))]))
  (is (= [4 false 2] [(side-count (->Square 2)) (flat? (->Square 2)) (grow! (->Square 2))]))
  (is (= :string (tag-name "a")))
  (is (= 3 (side-count (reify Shape (side-count [_] 3) (flat? [_] true) (grow! [_] nil))))))
