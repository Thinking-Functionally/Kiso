(ns jax.example.main
  "Minimal end-to-end application using the wrapper and automatic backend policy.

  init-best selects WebGPU, WASM, WebGL, or CPU according to availability. The
  training step is jitted once at module load; this example reads only its final
  loss and parameters, then disposes every caller-owned result."
  (:require [jax.core :as jax]
            [jax.example.linreg :as linreg]
            [jax.numpy :as np]))

(defn start []
  (-> (jax/init-best)
      (.then
       (fn [backend]
         (println "jax-js backend:" (name backend))
         (let [params {:w (np/array [[0]])
                       :b (np/array [0])}
               xs (np/array [[0] [1]])
               ys (np/array [[1] [3]])
               [next-params loss] (linreg/train-step params xs ys)]
           (println "jax-js loss:" (pr-str (jax/to-clj loss)))
           (println "jax-js params:" (pr-str (jax/to-clj next-params)))
           (jax/dispose [params xs ys next-params loss]))))))

(start)
