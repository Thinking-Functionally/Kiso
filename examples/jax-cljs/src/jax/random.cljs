(ns jax.random
  (:refer-clojure :exclude [key])
  (:require [jax.runtime :as rt]))

(def raw rt/raw-random)
(def call rt/call-random)

(defn key [seed] (rt/call-random "key" seed))
(defn split [k] (rt/call-random "split" k))
(defn normal
  ([k shape] (rt/call-random "normal" k shape))
  ([k shape options] (rt/call-random "normal" k shape options)))
(defn uniform
  ([k shape] (rt/call-random "uniform" k shape))
  ([k shape options] (rt/call-random "uniform" k shape options)))
(defn bernoulli
  ([k shape] (rt/call-random "bernoulli" k shape))
  ([k shape options] (rt/call-random "bernoulli" k shape options)))
(defn randint [k shape min-val max-val]
  (rt/call-random "randint" k shape min-val max-val))
(defn choice [k values options]
  (rt/call-random "choice" k values options))
