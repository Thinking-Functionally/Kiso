(ns jax.example.gpu-smoke
  "Browser and Node-compatible compute verification for jax-js backends.

  This namespace contains two deliberately different workloads. run-smoke is
  a correctness-first benchmark: every operation is synchronized before the
  next one starts, making failures attributable to one kernel and avoiding
  ambiguous pending execution. run-throughput submits a bounded number of
  operations and waits at the end of each window, representing HPC usage more
  realistically while preventing an unbounded GPU queue.

  Both paths warm the JIT function before measurement. The benchmark therefore
  reports steady-state execution rather than first-compilation latency. Results
  are ordinary Kiso data so the same runner can be called from Vitest or a
  browser page."
  (:require [jax.core :as jax]
            [jax.lax :as lax]
            [jax.nn :as nn]
            [jax.numpy :as np]))

(defn- backend-keyword
  "Normalizes JS/URL strings and keywords to a backend keyword."
  [backend]
  (if (keyword? backend) backend (keyword backend)))

(defn- gflops
  "Computes square-matmul GFLOP/s from 2*n^3 operations per call."
  [n iterations elapsed-ms]
  (if (pos? elapsed-ms)
    (/ (* 2 n n n iterations) (* elapsed-ms 1000000))
    0))

(defn- run-iterations
  "Runs correctness iterations with one readiness barrier per operation."
  [multiply a b remaining outputs]
  (if (zero? remaining)
    (.resolve js/Promise outputs)
    (let [output (multiply a b)]
      (-> (jax/block-until-ready output)
          (.then (fn [_]
                   (run-iterations multiply a b (dec remaining) (conj outputs output))))))))

(defn- run-window
  "Submits depth operations and synchronizes on the final FIFO member.

  Blocking only the final output avoids concurrent readiness requests against
  one pending execution graph while still allowing bounded overlap."
  [multiply a b depth]
  (let [outputs (mapv (fn [_] (multiply a b)) (range depth))]
    (-> (jax/block-until-ready (peek outputs))
        (.then (fn [_] outputs)))))

(defn- run-throughput-windows
  "Runs finite bounded windows and retains outputs for explicit disposal."
  [multiply a b depth windows outputs]
  (if (zero? windows)
    (.resolve js/Promise outputs)
    (-> (run-window multiply a b depth)
        (.then
          (fn [batch]
            (run-throughput-windows
              multiply a b depth (dec windows)
              (conj outputs batch)))))))

;; Throughput is measured only after warm-up and with queue depth capped at 16.
;; One barrier per window allows overlap without creating an unbounded queue.
;; Readback is intentionally after timing so host transfer is not counted.
(defn run-throughput [backend size depth]
  (when (or (not (integer? depth)) (< depth 1) (> depth 16))
    (throw (js/Error. "GPU queue depth must be an integer from 1 to 16")))
  (let [backend-key (backend-keyword backend)]
    (-> (jax/init backend-key)
        (.then
          (fn [_]
            (jax/set-default-device backend-key)
            (let [n size
                  windows 3
                  iterations (* depth windows)
                  a (np/ones [n n])
                  b (np/ones [n n])
                  multiply (jax/jit np/matmul)
                  warm-output (multiply a b)]
              (-> (jax/block-until-ready warm-output)
                  (.then
                    (fn [_]
                      (jax/dispose warm-output)
                      (let [start (.now js/performance)]
                        (-> (run-throughput-windows multiply a b depth windows [])
                            (.then
                              (fn [batches]
                                (let [elapsed-ms (- (.now js/performance) start)
                                      last-output (peek (peek batches))
                                      data (jax/to-clj last-output)
                                      correct (= n (nth (nth data 0) 0))
                                      device (jax/device last-output)]
                                  (.dispose multiply)
                                  (jax/dispose [a b batches])
                                  {:mode "throughput"
                                   :backend (name backend-key)
                                   :device (name device)
                                   :correct correct
                                   :queue-depth depth
                                   :windows windows
                                   :iterations iterations
                                   :matrix-bytes (* 2 n n 4)
                                   :elapsed-ms elapsed-ms
                                   :average-ms (/ elapsed-ms iterations)
                                   :throughput-gflops
                                   (gflops n iterations elapsed-ms)}))))))))))))))

;; Correctness mode favors attribution over throughput. Each matmul completes
;; before the next submission, then convolution and attention are checked on
;; the same explicitly selected device.
(defn run-smoke [backend size]
  (let [backend-key (backend-keyword backend)]
    (-> (jax/init backend-key)
        (.then
          (fn [_]
            (jax/set-default-device backend-key)
            (let [n size
                  iterations 3
                  a (np/ones [n n])
                  b (np/ones [n n])
                  multiply (jax/jit np/matmul)
                  warm-output (multiply a b)]
              (-> (jax/block-until-ready warm-output)
                  (.then
                    (fn [_]
                      (jax/dispose warm-output)
                      (let [conv-input (np/array [[[[1 2] [3 4]]]])
                            conv-kernel (np/array [[[[1 1] [1 1]]]])
                            query (np/array [[[0]]])
                            key (np/array [[[0]] [[0]]])
                            value (np/array [[[2]] [[4]]])
                            conv-output (lax/conv conv-input conv-kernel [1 1] "VALID")
                            attention-output (nn/dot-product-attention query key value)
                            start (.now js/performance)]
                        (-> (run-iterations multiply a b iterations [])
                            (.then
                              (fn [outputs]
                                (let [elapsed-ms (- (.now js/performance) start)]
                                  (-> (jax/block-until-ready conv-output)
                                      (.then (fn [_] (jax/block-until-ready attention-output)))
                                      (.then
                                        (fn [_]
                                          (let [output (nth outputs 0)
                                                data (jax/to-clj output)
                                                conv-data (jax/to-clj conv-output)
                                                attention-data (jax/to-clj attention-output)
                                                correct (= n (nth (nth data 0) 0))
                                                conv-correct (= 10 (nth (nth (nth (nth conv-data 0) 0) 0) 0))
                                                attention-correct (= 3 (nth (nth (nth attention-data 0) 0) 0))
                                                device (jax/device output)]
                                            (.dispose multiply)
                                            (jax/dispose [a b outputs conv-input conv-kernel conv-output
                                                          query key value attention-output])
                                            {:backend (name backend-key)
                                             :device (name device)
                                             :correct correct
                                             :conv-correct conv-correct
                                             :attention-correct attention-correct
                                             :matrix-bytes (* 2 n n 4)
                                             :matmul-ms elapsed-ms
                                             :average-ms (/ elapsed-ms iterations)
                                             :iterations iterations
                                             :gflops (gflops n iterations elapsed-ms)}))))))))))))))))))

;; Browser entrypoints expose plain JSON-friendly globals for Playwright and
;; developer-console inspection. URL parameters keep the page reusable without
;; baking a backend, matrix size, or queue depth into the test harness.
(defn run-browser-smoke! []
  (let [params (js/URLSearchParams. (.-search js/location))
        backend (or (.get params "backend") "webgpu")
        size (or (some-> (.get params "size") js/Number) 512)]
    (-> (run-smoke backend size)
        (.then
          (fn [report]
            (set! (.-jaxGpuSmokeResult js/globalThis) (clj->js report))
            report)))))

(defn run-throughput-browser! []
  (let [params (js/URLSearchParams. (.-search js/location))
        backend (or (.get params "backend") "webgpu")
        size (or (some-> (.get params "size") js/Number) 512)
        depth (or (some-> (.get params "depth") js/Number) 4)]
    (-> (run-throughput backend size depth)
        (.then
          (fn [report]
            (set! (.-jaxGpuThroughputResult js/globalThis) (clj->js report))
            report)))))
