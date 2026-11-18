(ns puzzles.exact)

(defn big [value]
  (when (and (number? value) (not (js/Number.isSafeInteger value)))
    (throw (js/RangeError. "Cannot convert an unsafe Number to an exact integer")))
  (js/BigInt value))

;; Native BigInt primitive interop avoids Kiso's Number-seeded reducers;
;; mathematical algorithms remain in ClojureScript.
(defn add [a b] (js* "(a + b)"))
(defn sub [a b] (js* "(a - b)"))
(defn mul [a b] (js* "(a * b)"))
(defn div [a b] (js* "(a / b)"))
(defn rem [a b] (js* "(a % b)"))
(defn neg [a] (js* "(-a)"))

(defn decimal [value] (.toString value))
