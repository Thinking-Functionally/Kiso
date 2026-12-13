(ns jax.example.linreg
  "Small jax-js program showing transform composition and ownership-free user code.

  predict and loss are ordinary Kiso functions over arrays. value-and-grad
  handles the reverse-mode boundary. jit lowers the complete training step into
  one compiled callable. tree-map applies the same gradient update to the model
  map without exposing JavaScript pytrees or reference-count operations."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn predict [{:keys [w b]} x]
  (np/add (np/matmul x w) b))

(defn loss [params x y]
  (np/mean (np/square (np/subtract (predict params x) y))))

(def loss-and-grad
  "Value/gradient transform reused by every invocation of train-step."
  (jax/value-and-grad loss))

(def train-step
  "Jitted one-step gradient update with a 0.1 learning rate.

  The transformed callable is responsible for retaining its inputs. Results
  remain caller-owned and must be disposed by the training loop."
  (jax/jit
    (fn [params x y]
      (let [[value grads] (loss-and-grad params x y)
            next-params (jax/tree-map
                          (fn [p g] (np/subtract p (np/multiply g 0.1)))
                          params
                          grads)]
        [next-params value]))))
