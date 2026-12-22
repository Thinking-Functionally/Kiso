(ns kiso.qualified-core-test
  (:require [clojure.test :refer [deftest is]]))

(defn count [_] :mine)

(deftest qualified-core-bypasses-own-definitions
  (is (= :mine (count [1 2])))
  (is (= 2 (clojure.core/count [1 2])))
  (is (= 2 (cljs.core/count [1 2]))))

(deftest qualified-core-calls-values-and-macros
  (is (= 2 (cljs.core/inc 1)))
  (is (= 3 (clojure.core/+ 1 2)))
  (is (= [2 3] (vec (map clojure.core/inc [1 2]))))
  (is (= 1 (clojure.core/when true 1)))
  (is (= [1 2] (vec (cljs.core/for [x [1 2]] x))))
  (is (= 3 (clojure.core/-> 1 (clojure.core/+ 2))))
  (let [inc (fn [_] :local)]
    (is (= 2 (clojure.core/inc 1)))))
