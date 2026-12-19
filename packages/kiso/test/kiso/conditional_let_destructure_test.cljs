(ns kiso.conditional-let-destructure-test
  (:require [clojure.test :refer [deftest is]]))

(deftest if-let-destructures
  (is (= [1 [2 3]] (if-let [[a & more] [1 2 3]] [a more] :none)))
  (is (= :none (if-let [[a & more] nil] [a more] :none)))
  (is (= [2 [2]] (if-let [{:keys [a] :as m} {:a 2}] [a (vec (vals m))] :none))))

(deftest when-let-destructures
  (is (= [1 [2 3]] (when-let [[a & more] [1 2 3]] [a more])))
  (is (nil? (when-let [[a & more] nil] [a more]))))

(deftest evaluates-init-once
  (let [n (atom 0)]
    (is (= [1 2] (if-let [[a b] (do (swap! n inc) [1 2])] [a b] nil)))
    (is (= 1 @n)))
  (let [n (atom 0)]
    (is (= [1 2] (when-let [[a b] (do (swap! n inc) [1 2])] [a b])))
    (is (= 1 @n)))
  (let [n (atom 0)]
    (is (= [1 2] (if-some [[a b] (do (swap! n inc) [1 2])] [a b] nil)))
    (is (= 1 @n)))
  (let [n (atom 0)]
    (is (= [1 2] (when-some [[a b] (do (swap! n inc) [1 2])] [a b])))
    (is (= 1 @n))))

(deftest if-some-destructures-non-nil
  (is (= [false nil] (if-some [[a b] [false nil]] [a b] :none)))
  (is (= :none (if-some [[a b] nil] [a b] :none))))

(deftest when-some-destructures-non-nil
  (is (= [false nil] (when-some [[a b] [false nil]] [a b])))
  (is (nil? (when-some [[a b] nil] [a b]))))
