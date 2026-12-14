(ns jax.nn-random-test
  "Kiso assertions that nn outputs and PRNG keys stay caller-owned.

  Vitest is only the test host."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.nn :as nn]
            [jax.random :as random]))

(defn relu-ownership-check []
  (let [activated (nn/relu (np/array [-2 0 3]))
        ok (= "[0 0 3]" (pr-str (jax/to-clj activated)))]
    (jax/dispose activated)
    ok))

(defn random-key-check []
  (let [rng (random/key 7)
        sample (random/normal rng [4])
        ok (and (> (count (pr-str (jax/to-clj sample))) 2)
                (= 1 (.-refCount rng)))]
    (jax/dispose [rng sample])
    ok))

(def cases
  [["keeps returned arrays owned by the caller" relu-ownership-check]
   ["does not consume random keys" random-key-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
