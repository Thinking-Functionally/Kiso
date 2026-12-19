(ns kiso.seq-macro-hygiene-test
  (:require [clojure.test :refer [deftest is]]))

(deftest for-ignores-shadowed-core-names
  (let [next 99
        first 88
        seq 77]
    (is (= [100 101 102] (vec (for [i (range 3)] (+ i 100))))))
  (is (= [2 3 4] (let [next 5] (vec (for [i [1 2 3]] (inc i))))))
  (is (= [[0 1] [1 2]]
         (let [first :shadowed next :shadowed seq :shadowed]
           (vec (for [[i x] (map-indexed vector [1 2])] [i x]))))))

(deftest doseq-ignores-shadowed-core-names
  (let [next (fn [_] (throw (js/Error. "shadowed next")))
        first (fn [_] (throw (js/Error. "shadowed first")))
        seq (fn [_] (throw (js/Error. "shadowed seq")))
        seen (atom [])]
    (doseq [x [1 2 3]] (swap! seen conj x))
    (is (= [1 2 3] @seen))))
