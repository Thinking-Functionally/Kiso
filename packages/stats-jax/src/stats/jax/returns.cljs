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

(defn- validate-matrix [observations]
  (let [n (count observations)
        p (if (zero? n) 0 (count (first observations)))]
    (when (< n 2)
      (throw (ex-info "covariance matrix requires at least two observations" {})))
    (when (zero? p)
      (throw (ex-info "covariance matrix requires at least one column" {})))
    (doseq [row observations]
      (when (not= (count row) p)
        (throw (ex-info "all covariance rows must have the same length" {})))
      (doseq [value row]
        (when (or (nil? value)
                  (not (and (number? value) (js/Number.isFinite value))))
          (throw (ex-info "covariance matrix requires finite dense values" {})))))))

(defn covariance-matrix
  "JAX/WASM Float64 sample covariance matrix for n observations by p columns."
  [observations]
  (validate-matrix observations)
  (jax/scoped
    (fn []
      (let [x (np/array observations {:dtype :float64})
            centered (np/subtract x (np/mean x [0]))
            product (np/matmul (np/transpose centered) centered)]
        (jax/to-clj
          (np/divide product (- (count observations) 1)))))))
