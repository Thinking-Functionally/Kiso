(ns jax.example.gpu-browser
  (:require [jax.example.gpu-smoke :as smoke]))

(defn render! [status value]
  (let [output (.getElementById js/document "result")]
    (set! (.-dataset.status output) status)
    (set! (.-textContent output) value)))

(render! "running" "Running GPU smoke...")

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
