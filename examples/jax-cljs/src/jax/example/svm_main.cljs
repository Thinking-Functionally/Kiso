(ns jax.example.svm-main
  "Browser demo for the primal linear SVM.

  Backend selection uses jax/init-best. The dataset is linearly separable, so
  the training loop demonstrates full-batch hinge + L2 optimization without a
  hand-written gradient. Readback is performed only once after training, and
  every generated jax array is disposed before the page publishes its result."
  (:require [jax.core :as jax]
            [jax.example.svm :as svm]
            [jax.numpy :as np]))

(defn- render!
  "Updates the page with a machine-inspectable status and formatted report."
  [status value]
  (let [output (.getElementById js/document "result")]
    (set! (.-dataset.status output) status)
    (set! (.-textContent output) value)))

(defn start
  "Trains a small separable classifier and renders its final values."
  []
  (-> (jax/init-best)
      (.then
        (fn [backend]
          (let [params {:w (np/zeros [2])
                        :b (np/array 0)}
                x (np/array [[-2 -1] [-1 -2] [1 2] [2 1]])
                y (np/array [-1 -1 1 1])
                [final-params loss]
                (svm/train-linear-svm params x y 0.01 0.2 20)
                predictions (svm/predict final-params x)]
            (-> (jax/to-clj-async
                  {:backend backend
                   :loss loss
                   :weights (:w final-params)
                   :bias (:b final-params)
                   :predictions predictions})
                (.then
                  (fn [report]
                    (jax/dispose [params x y final-params loss predictions])
                    (set! (.-jaxSvmResult js/globalThis) (clj->js report))
                    (render! "passed" (js/JSON.stringify (clj->js report) nil 2))))))))
      (.catch
        (fn [error]
          (let [message (or (.-message error) (str error))]
            (set! (.-jaxSvmError js/globalThis) message)
            (render! "failed" message))))))

(render! "running" "Training linear SVM...")
(start)
