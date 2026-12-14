(ns jax.example.gpu-smoke-test
  "Kiso assertions for the GPU smoke workload contract and WASM correctness.

  Node cannot validate WebGPU/WebGL; the same runners are exercised on real
  browser devices by gpu.html. Checks return Promises where the runner is async.
  Vitest is only the test host."
  (:require [jax.example.gpu-smoke :as smoke]))

(defn smoke-baseline-check []
  (-> (smoke/run-smoke "wasm" 64)
      (.then
        (fn [report]
          (and (= "wasm" (:backend report))
               (= "wasm" (:device report))
               (= true (:correct report))
               (> (:matrix-bytes report) 0)
               (>= (:matmul-ms report) 0)
               (= 3 (:iterations report))
               (>= (:average-ms report) 0)
               (= true (:conv-correct report))
               (= true (:attention-correct report)))))))

(defn throughput-check []
  (-> (smoke/run-throughput "wasm" 64 4)
      (.then
        (fn [report]
          (and (= "throughput" (:mode report))
               (= 4 (:queue-depth report))
               (= 12 (:iterations report))
               (= true (:correct report))
               (> (:throughput-gflops report) 0))))))

(defn- rejects-depth? [depth]
  (try
    (smoke/run-throughput "wasm" 64 depth)
    false
    (catch js/Error e
      (some? (re-find #"queue depth" (.-message e))))))

(defn invalid-depth-check []
  (and (rejects-depth? 0)
       (rejects-depth? 17)))

(def cases
  [["runs the WASM correctness and benchmark baseline" smoke-baseline-check]
   ["measures bounded in-flight throughput separately" throughput-check]
   ["rejects invalid queue depths" invalid-depth-check]])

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
