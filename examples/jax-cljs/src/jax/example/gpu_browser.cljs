(ns jax.example.gpu-browser
  "Browser controller for the GPU benchmark page.

  The URL selects correctness or bounded-throughput mode. The controller only
  renders/publishes results; backend initialization, timing, and cleanup remain
  in gpu-smoke so the same workload can run under Vitest."
  (:require [jax.example.gpu-smoke :as smoke]))

(defn render! [status value]
  (let [output (.getElementById js/document "result")]
    (set! (.-dataset.status output) status)
    (set! (.-textContent output) value)))

(render! "running" "Running GPU smoke...")

;; A rejected backend must be visible to the caller. Unsupported devices are
;; intentionally not converted into a successful fallback in this benchmark.
(let [params (js/URLSearchParams. (.-search js/location))
      run (if (= "throughput" (.get params "mode"))
            (smoke/run-throughput-browser!)
            (smoke/run-browser-smoke!))]
  (-> run
      (.then (fn [report]
               (render! "passed" (js/JSON.stringify (clj->js report) nil 2))))
      (.catch (fn [error]
                (let [message (or (.-message error) (str error))]
                  (set! (.-jaxGpuSmokeError js/globalThis) message)
                  (render! "failed" message))))))
