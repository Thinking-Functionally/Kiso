(ns stats.jax.returns
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(def init jax/init)

(defn- validate-dense [values]
  (doseq [value values]
    (when (nil? value)
      (throw (ex-info "JAX log-returns requires dense values; handle NA in stats CPU first" {})))
    (when-not (and (number? value) (js/Number.isFinite value) (pos? value))
      (throw (ex-info "JAX log-returns requires finite positive prices" {})))))

(defn log-returns
  "JAX/WASM Float64 log returns. The caller must initialize a backend first.
  Array ownership and cleanup remain inside this function."
  [values]
  (validate-dense values)
  (jax/scoped
    (fn []
      (let [prices (np/array values {:dtype :float64})
            logged (np/log prices)]
        (jax/to-clj (np/call "diff" logged))))))
