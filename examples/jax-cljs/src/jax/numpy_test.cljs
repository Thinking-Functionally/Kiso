(ns jax.numpy-test
  "Kiso assertions for the public jax.numpy/jax.core contract: conversion,
  metadata, device lifecycle, backend selection, and the once-async primitive.

  Vitest is only the test host. A check may return a Promise of its result."
  (:require [clojure.string :as str]
            [jax.core :as jax]
            [jax.numpy :as np]))

(defn wrapped-operations-check []
  (let [x (np/array [1 2 3])
        y (np/add x x x)
        ok (and (= 18 (.item (np/sum y)))
                (identical? np/raw (.-numpy jax/raw)))]
    (jax/dispose [x y])
    ok))

(defn clojure-conversion-check []
  (let [x (np/array [[1 2] [3 4]])
        ok (= "[[1 2] [3 4]]" (pr-str (jax/to-clj x)))]
    (jax/dispose x)
    ok))

(defn dtype-constant-check []
  (let [x (np/array [1 2] {:dtype :int32})
        ok (identical? (.-dtype x) (.-int32 np/raw))]
    (jax/dispose x)
    ok))

(defn metadata-readback-check []
  (let [x (np/array [[1 2] [3 4]])]
    (-> (jax/to-clj-async x)
        (.then
          (fn [values]
            (-> (jax/block-until-ready x)
                (.then
                  (fn [ready]
                    (let [ok (and (= "[2 2]" (pr-str (jax/shape x)))
                                  (= "float32" (jax/dtype x))
                                  (= 4 (jax/size x))
                                  (= "[[1 2] [3 4]]" (pr-str values))
                                  (identical? ready x)
                                  (= 1 (.-refCount x)))]
                      (jax/dispose x)
                      ok)))))))))

(defn device-selection-check []
  (let [x (np/array [4])]
    (-> (jax/device-put x "wasm")
        (.then
          (fn [moved]
            (let [ok (and (str/includes? (pr-str (jax/devices)) ":wasm")
                          (= :wasm (jax/default-device))
                          (= 4 (jax/item x))
                          (identical? moved x)
                          (= 2 (.-refCount x)))]
              (jax/dispose [x moved])
              ok))))))

(defn best-backend-check []
  (let [first-init (jax/init-best)
        repeated-init (jax/init-best)]
    (-> first-init
        (.then
          (fn [selected]
            (and (identical? first-init repeated-init)
                 (some #{"webgpu" "wasm" "webgl" "cpu"} [(name selected)])
                 (= selected (jax/default-device))
                 true))))))

(defn once-async-check []
  (let [calls (atom 0)
        initialize (jax/once-async
                     (fn []
                       (swap! calls inc)
                       (.resolve js/Promise "ready")))
        first-call (initialize)
        second-call (initialize)]
    (-> first-call
        (.then (fn [value]
                 (and (identical? first-call second-call)
                      (= "ready" value)
                      (= 1 @calls)))))))

(def cases
  [["supports wrapped operations while retaining raw access" wrapped-operations-check]
   ["converts wrapped results to Clojure data" clojure-conversion-check]
   ["converts keyword dtypes to jax-js dtype constants" dtype-constant-check]
   ["exposes non-consuming metadata and async readback" metadata-readback-check]
   ["supports device selection and scalar readback without consuming inputs" device-selection-check]
   ["selects the best available backend with a safe default priority" best-backend-check]
   ["runs an async singleton only once and shares its promise" once-async-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i; returns true/false or a Promise of it."
  [i]
  (let [result ((second (nth cases i)))]
    (if (instance? js/Promise result)
      (.then result true?)
      (true? result))))
