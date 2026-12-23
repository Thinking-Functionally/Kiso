(ns jax.lax
  "Ownership-safe low-level GPU-oriented jax-js.lax primitives.

  lhs/rhs shapes, strides, dilation, feature groups, and padding follow the
  jax-js API. Kiso vectors are converted to JS arrays and option-map keys to
  camelCase. conv uses JAX NCHW input and OIHW kernel ordering. These operations
  are suitable inside jit/grad callbacks; all array inputs remain reusable and
  every returned array belongs to the caller."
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
