(ns jax.example.jepa.checkpoint
  "Lossless host-data serialization for JEPA parameter and optimizer pytrees."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn- encode-tree [tree]
  (cond
    (jax/array? tree)
    {:type "jax-array"
     :shape (jax/shape tree)
     :values (jax/to-clj tree)}

    (map? tree)
    (reduce-kv (fn [result key value]
                 (assoc result key (encode-tree value)))
               {}
               tree)

    (vector? tree)
    (mapv encode-tree tree)

    :else tree))

(defn save
  "Serializes a checkpoint pytree into maps, vectors, and primitive host values.

  jax arrays become tagged records containing shape and readback values, avoiding
  ambiguity with model layer vectors. The result can be encoded as JSON/EDN and
  contains no live tensor references or mutable runtime handles."
  [state]
  (encode-tree state))

(defn- decode-tree [tree]
  (cond
    (and (map? tree) (= "jax-array" (:type tree)))
    (np/reshape (np/array (:values tree)) (:shape tree))

    (map? tree)
    (reduce-kv (fn [result key value]
                 (assoc result key (decode-tree value)))
               {}
               tree)

    (vector? tree)
    (mapv decode-tree tree)

    :else tree))

(defn load
  "Reconstructs caller-owned jax arrays from a host checkpoint pytree.

  The map/vector structure is preserved while tagged array records are restored
  with their original shapes. The caller owns all reconstructed tensors and must
  dispose the returned checkpoint when replacing it."
  [state]
  (decode-tree state))
