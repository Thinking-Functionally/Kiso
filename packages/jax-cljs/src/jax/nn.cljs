(ns jax.nn
  "Ownership-safe neural-network primitives from jax-js.nn.

  Array inputs are retained by the shared call layer and returned activations
  are owned by the caller. dot-product-attention accepts query, key, and value
  trees plus an optional options map. Option keys are converted from kebab-case
  to camelCase, while array-valued options keep their normal reference rules."
  (:require [jax.runtime :as rt]))

(def raw rt/raw-nn)
(def call rt/call-nn)

(defn relu [x] (rt/call-nn "relu" x))
(defn sigmoid [x] (rt/call-nn "sigmoid" x))
(defn softmax [x] (rt/call-nn "softmax" x))
(defn log-softmax [x] (rt/call-nn "logSoftmax" x))
(defn gelu [x] (rt/call-nn "gelu" x))
(defn silu [x] (rt/call-nn "silu" x))
(defn softplus [x] (rt/call-nn "softplus" x))
(defn leaky-relu [x] (rt/call-nn "leakyRelu" x))
(defn elu [x] (rt/call-nn "elu" x))
(defn one-hot [x n] (rt/call-nn "oneHot" x n))
(defn logsumexp [x] (rt/call-nn "logsumexp" x))
(defn hard-sigmoid [x] (rt/call-nn "hardSigmoid" x))
(defn hard-swish [x] (rt/call-nn "hardSwish" x))
(defn mish [x] (rt/call-nn "mish" x))

(defn dot-product-attention
  ([query key value]
   (rt/call-nn "dotProductAttention" query key value))
  ([query key value options]
   (rt/call-nn "dotProductAttention" query key value options)))
