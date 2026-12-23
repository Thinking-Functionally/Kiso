(ns jax.numpy.linalg
  "Linear-algebra operations from jax-js.numpy.linalg.

  Batched matrices and vectors are accepted as jax arrays. Caller arguments are
  retained, so decomposition and solve operations do not consume references.
  Outputs are caller-owned and must be disposed, including multi-array outputs
  such as eigh or svd. Option maps use Kiso keywords with kebab-case keys."
  (:require [jax.runtime :as rt]))

(def raw rt/raw-linalg)
(def call rt/call-linalg)

(defn cholesky
  ([a] (rt/call-linalg "cholesky" a))
  ([a options] (rt/call-linalg "cholesky" a options)))

(defn solve [a b] (rt/call-linalg "solve" a b))
(defn inv [a] (rt/call-linalg "inv" a))
(defn det [a] (rt/call-linalg "det" a))
(defn slogdet [a] (rt/call-linalg "slogdet" a))
(defn eigvalsh [a] (rt/call-linalg "eigvalsh" a))
(defn eigh [a] (rt/call-linalg "eigh" a))
(defn svd
  ([a] (rt/call-linalg "svd" a))
  ([a options] (rt/call-linalg "svd" a options)))
(defn svdvals [a] (rt/call-linalg "svdvals" a))
(defn norm [& args] (apply rt/call-linalg "norm" args))
(defn lstsq [a b] (rt/call-linalg "lstsq" a b))
