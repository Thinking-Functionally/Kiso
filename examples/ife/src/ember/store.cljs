(ns ember.store
  (:require [mvu.core :as mvu]
            [ember.story :refer [story]]
            [ife.model :as model]
            [ife.save :as save]))

(def seed0 (max 1 (js/Math.floor (* (js/Math.random) 2147483646))))

(def !listeners (atom []))

(defn subscribe! [listener]
  (swap! !listeners conj listener))

(defn- autosave! [model]
  (save/save! (:save-prefix story)
              "auto"
              {:seed (:seed model)
               :journal (:journal model)
               :tick (:tick (:state model))}))

(defn- broadcast! [events state]
  (doseq [event events
          listener @!listeners]
    (listener event state)))

(defn- effects! [next previous event _dispatch]
  (broadcast! (:pending-events next) (:state next))
  (case (first event)
    :command
    (let [normalized (.toLowerCase (.trim (second event)))]
      (when (contains? #{"save" "undo"} normalized)
        (autosave! next))
      (when (and (not (contains? #{"help" "clue" "save" "undo"} normalized))
                 (not= (:journal next) (:journal previous)))
        (autosave! next)))
    :undo (autosave! next)
    :press (autosave! next)
    :reset (autosave! next)
    nil))

(defonce store
  (mvu/create-store (model/initial-state story seed0)
                    model/update-model
                    effects!))

(defonce !game (mvu/store-model store))

(defn dispatch! [event]
  (mvu/store-dispatch store event))

(defn submit! [input]
  (dispatch! [:command input]))

(defn press! [action]
  (dispatch! [:press action]))

(defn tick! []
  (dispatch! [:tick]))

(defn restart! []
  (let [next-seed (max 1 (js/Math.floor (* (js/Math.random) 2147483646)))]
    (dispatch! [:reset next-seed])
    (dispatch! [:look])))

(defn boot! []
  (dispatch! [:hydrate (save/load (:save-prefix story) "auto")])
  (dispatch! [:look]))
