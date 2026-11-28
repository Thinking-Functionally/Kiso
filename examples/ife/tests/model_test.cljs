(ns ife-test.model
  (:require [ember.story :refer [story]]
            [ember.store :as store]
            [ife.engine :as engine]
            [ife.model :as model]))

(defn run []
  (let [initial (model/initial-state story 42)
        commanded (model/update-model initial [:command "生火"])
        action (first (:actions story))
        pressed (model/update-model initial [:press action])
        notes (:notes commanded)
        checks {:fire (= 2 (:fire (:state commanded)))
                :press-fire (= 2 (:fire (:state pressed)))
                :journals (= [1 1] [(count (:journal commanded)) (count (:journal pressed))])
                :intro (= (:intro story) (:notes initial))
                :result-noted (some #(= % "火著咗。暖意慢慢爬返上嚟。") notes)
                :no-room-header (not-any? #(.startsWith % "【") notes)
                :room-renamed (= "火光小屋"
                                 (engine/room-name story (:state commanded) :dark-room))
                :buttons (every? (fn [a] (some? (:button a))) (:actions story))}
        failed (keep (fn [[k ok]] (when-not ok k)) checks)]
    (if (empty? failed)
      "ok"
      (str "failed: " (pr-str failed)))))

(defn run-store []
  (store/press! (first (:actions story)))
  (let [game @store/!game]
    (if (and (= 2 (:fire (:state game)))
             (= 1 (count (:journal game))))
      "ok"
      (str "fire=" (:fire (:state game))
           " journal=" (count (:journal game))))))
