(ns jax.contract-test
  "Kiso assertions for the upstream @jax-js/jax export contract."
  (:require [jax.bridge :as bridge]))

(defn- required-exports-check []
  (let [module bridge/raw]
    (and (fn? (aget module "init"))
         (some? (aget module "numpy"))
         (fn? (aget module "grad"))
         (fn? (aget module "jit"))
         (fn? (aget module "vmap")))))

(def cases
  [["exposes the wrapper minimum surface" required-exports-check]])

(defn titles []
  (to-array (mapv first cases)))

(defn run-check [i]
  (true? ((second (nth cases i)))))
