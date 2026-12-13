(ns jax.example.mathematics.linear-algebra-main
  "Browser chapter 21 demonstration for D2L Mathematics for Deep Learning."
  (:require [jax.core :as jax]
            [jax.example.mathematics.linear-algebra :as la]
            [jax.numpy :as np]))

(defn- render! [status value]
  (let [output (.getElementById js/document "result")]
    (set! (.-dataset.status output) status)
    (set! (.-textContent output) value)))

(defn run []
  (-> (jax/init-best)
      (.then
        (fn [backend]
          (let [v (np/array [1 3])
                w (np/array [2 1])
                design (np/array [[1 0] [1 1] [1 2]])
                target (np/array [1 2 2])
                matrix (np/array [[2 1] [1 2]])
                start (np/array [1 0])
                diagonal (np/array [[3 0] [0 2]])
                projection (la/projection v w)
                fit (la/least-squares design target)
                power (la/power-iteration matrix start 24)
                rank-one (la/low-rank diagonal 1)
                angle-value (la/angle v w)
                report {:backend backend
                        :angle angle-value
                        :projection (:vector projection)
                        :least-squares (:coefficients fit)
                        :dominant-eigenvalue (:eigenvalue power)
                        :rank-one (:matrix rank-one)
                        :rank-one-error (:relative-error rank-one)}]
            (-> (jax/to-clj-async report)
                (.then
                  (fn [plain]
                    (jax/dispose [v w design target matrix start diagonal
                                  projection fit power rank-one angle-value])
                    (set! (.-jaxLinearAlgebraResult js/globalThis)
                          (clj->js plain))
                    (render! "passed" (js/JSON.stringify (clj->js plain) nil 2))))))))
      (.catch
        (fn [error]
          (let [message (or (.-message error) (str error))]
            (set! (.-jaxLinearAlgebraError js/globalThis) message)
            (render! "failed" message))))))

(render! "running" "Running D2L linear algebra experiments...")
(run)
