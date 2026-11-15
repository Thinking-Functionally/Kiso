(ns daily-grace.store
  (:require [mvu.core :as mvu]
            [daily-grace.model :as model]
            [daily-grace.effects :as effects]))

(defonce store
  (mvu/create-store (model/initial-state (effects/load-saved))
                    model/update-model
                    effects/run-effects!))

(defonce state (mvu/store-model store))

(defn emit [event] (mvu/store-dispatch store event))

(defn start! [] (effects/init! emit))
