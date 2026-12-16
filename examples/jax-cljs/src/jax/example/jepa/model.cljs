(ns jax.example.jepa.model
  "Encoder-independent JEPA modules and deterministic parameter factories."
  (:require [jax.core :as jax]
            [jax.nn :as nn]
            [jax.numpy :as np]
            [jax.random :as random]))

(defn- dense [params inputs]
  (np/add (np/matmul inputs (:w params)) (:b params)))

(defn mlp
  "Evaluates a dense MLP parameter pytree over a batched feature array.

  Every hidden layer applies `x @ w + b` followed by ReLU; the final layer is
  linear so callers can use the same helper for representations, Gaussian
  parameters, and scalar cost heads. `params` has shape {:layers [{:w ...
  :b ...} ...]}. Intermediates are owned by an internal scope, while the final
  array is transferred to the caller and must eventually be disposed."
  [params inputs]
  (jax/scoped
    (fn []
      (loop [x inputs
             remaining (:layers params)]
        (let [output (dense (first remaining) x)
              tail (rest remaining)]
          (if (empty? tail)
            output
            (recur (nn/relu output) tail)))))))

(defn predict-next
  "Predicts a next representation from state, action, and optional latent.

  The three inputs are concatenated along the feature axis. Params may be a
  single {:w :b} layer for compact examples or an {:layers [...]} MLP for the
  full model. The optional latent arity is intentionally distinct: planning
  and training then use the same stochastic transition contract. Temporary
  concatenation and hidden tensors are disposed before returning the owned
  prediction."
  ([params state action]
   (predict-next params state action nil))
  ([params state action latent]
   (jax/scoped
     (fn []
       (let [inputs (if (nil? latent)
                      (np/concatenate [state action] 1)
                      (np/concatenate [state action latent] 1))]
         (if (contains? params :layers)
           (mlp params inputs)
           (np/add (np/matmul inputs (:w params)) (:b params))))))))

(defn init-mlp
  "Initializes a dense MLP for a deterministic seed and layer-size vector.

  `sizes` contains input, hidden, and output widths. Weights use He normal
  initialization and biases start at zero. Every layer receives a distinct
  deterministic key derived from `seed`, making test and experiment restarts
  reproducible without a mutable global PRNG. Returned tensors are caller-owned."
  [seed sizes]
  (jax/scoped
    (fn []
      (loop [index 0
             layers []]
        (if (= (inc index) (count sizes))
          {:layers layers}
          (let [input-dim (nth sizes index)
                output-dim (nth sizes (inc index))
                scale (js/Math.sqrt (/ 2.0 input-dim))
                weights (np/multiply
                          (random/normal (random/key (+ seed index))
                                         [input-dim output-dim])
                          scale)]
            (recur (inc index)
                   (conj layers {:w weights :b (np/zeros [output-dim])}))))))))

(defn- init-gaussian [seed input-dim hidden-dim latent-dim]
  {:mean (init-mlp seed [input-dim hidden-dim latent-dim])
   :logvar (init-mlp (+ seed 101) [input-dim hidden-dim latent-dim])})

(defn init-params
  "Creates the complete action-conditioned JEPA parameter pytree.

  The encoder and target encoder use the same seed so their initial weights
  match exactly. The predictor consumes encoded state, action, and latent
  variables. Posterior and prior networks produce diagonal Gaussian mean and
  log-variance heads, and the cost head maps a representation to one scalar.
  A later implementation may replace each MLP with a CNN or ViT while retaining
  this parameter and function contract."
  [config seed]
  (let [{:keys [observation-dim action-dim representation-dim latent-dim hidden-dim]}
        config
        encoder (init-mlp seed [observation-dim hidden-dim representation-dim])]
    {:encoder encoder
     :target (init-mlp seed [observation-dim hidden-dim representation-dim])
     :predictor (init-mlp (+ seed 11)
                          [(+ representation-dim action-dim latent-dim)
                           hidden-dim representation-dim])
     :posterior (init-gaussian (+ seed 31)
                               (+ representation-dim action-dim representation-dim)
                               hidden-dim latent-dim)
     :prior (init-gaussian (+ seed 47)
                           (+ representation-dim action-dim)
                           hidden-dim latent-dim)
     :cost (init-mlp (+ seed 59) [representation-dim hidden-dim 1])}))
