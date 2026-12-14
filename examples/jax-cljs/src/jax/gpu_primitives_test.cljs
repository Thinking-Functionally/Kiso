(ns jax.gpu-primitives-test
  "Kiso assertions for GPU-oriented primitives on the deterministic WASM
  baseline. Browser backend placement and throughput are tested by gpu.html.

  Vitest is only the test host."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.lax :as lax]
            [jax.nn :as nn]
            [jax.numpy.linalg :as linalg]
            [jax.numpy.fft :as fft]))

(defn- shows? [expected x] (= expected (pr-str (jax/to-clj x))))

(defn convolution-check []
  (let [input (np/array [[[[1 2] [3 4]]]])
        kernel (np/array [[[[1 1] [1 1]]]])
        output (lax/conv input kernel [1 1] "VALID")
        ok (and (shows? "[[[[10]]]]" output)
                (= 1 (.-refCount input))
                (= 1 (.-refCount kernel)))]
    (jax/dispose [input kernel output])
    ok))

(defn attention-check []
  (let [query (np/array [[[0]]])
        k (np/array [[[0]] [[0]]])
        value (np/array [[[2]] [[4]]])
        output (nn/dot-product-attention query k value)
        ok (and (shows? "[[[3]]]" output)
                (= 1 (.-refCount query))
                (= 1 (.-refCount k))
                (= 1 (.-refCount value)))]
    (jax/dispose [query k value output])
    ok))

(defn linalg-check []
  (let [matrix (np/array [[4 6] [6 25]])
        rhs (np/array [14 37])
        factor (linalg/cholesky matrix)
        solution (linalg/solve matrix rhs)
        ok (and (shows? "[[2 0] [3 4]]" factor)
                (shows? "[2 1]" solution)
                (some? linalg/raw)
                (= 1 (.-refCount matrix))
                (= 1 (.-refCount rhs)))]
    (jax/dispose [matrix rhs factor solution])
    ok))

(defn rfft-check []
  (let [input (np/array [1 2 3 4])
        spectrum (fft/rfft input)
        data (jax/to-clj spectrum)
        imag (get data :imag)
        ok (and (= "[10 -2 -2]" (pr-str (get data :real)))
                (= "0" (pr-str (nth imag 0)))
                (= "2" (pr-str (nth imag 1)))
                (< (abs (nth imag 2)) 1e-6)
                (= 1 (.-refCount input)))]
    (jax/dispose [input spectrum])
    ok))

(def cases
  [["runs an ownership-safe NCHW convolution" convolution-check]
   ["runs scaled dot-product attention with retained operands" attention-check]
   ["solves systems and computes Cholesky factors without consuming inputs" linalg-check]
   ["returns ownership-safe real FFT component trees" rfft-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
