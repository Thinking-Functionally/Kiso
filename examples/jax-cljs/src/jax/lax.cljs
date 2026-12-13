(ns jax.lax
  (:require [jax.runtime :as rt]))

(def raw rt/raw-lax)
(def call rt/call-lax)

(defn conv [lhs rhs strides padding]
  (rt/call-lax "conv" lhs rhs strides padding))

(defn conv-general-dilated
  ([lhs rhs strides padding]
   (rt/call-lax "convGeneralDilated" lhs rhs strides padding))
  ([lhs rhs strides padding options]
   (rt/call-lax "convGeneralDilated" lhs rhs strides padding options)))

(defn conv-transpose
  ([lhs rhs strides padding]
   (rt/call-lax "convTranspose" lhs rhs strides padding))
  ([lhs rhs strides padding options]
   (rt/call-lax "convTranspose" lhs rhs strides padding options)))

(defn reduce-window
  ([operand computation dimensions]
   (rt/call-lax "reduceWindow" operand computation dimensions))
  ([operand computation dimensions strides]
   (rt/call-lax "reduceWindow" operand computation dimensions strides)))

(defn dot [lhs rhs options]
  (rt/call-lax "dot" lhs rhs options))

(defn stop-gradient [x]
  (rt/call-lax "stopGradient" x))
