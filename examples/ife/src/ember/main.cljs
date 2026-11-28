(ns ember.main
  (:require [su.core :as su]
            [ife.audio :as audio]
            [ife.scene :as scene]
            [ember.store :as store]
            [ember.story :refer [story]]
            [ember.theme :refer [theme]]
            [ember.ui :as ui]
            [ife.validate :as validate]))

(doseq [problem (validate/problems story)]
  (js/console.warn "[story]" problem))

(store/subscribe! (audio/observer story))

(defn start-scene! []
  (let [container (js/document.getElementById "app")
        host (.-firstElementChild container)
        root (when host (.-shadowRoot host))
        canvas (when root (.querySelector root "#scene"))]
    (if canvas
      (scene/start! canvas story store/!game theme)
      (js/requestAnimationFrame start-scene!))))

(let [container (js/document.getElementById "app")]
  (su/mount container [::ui/ember-app])
  (js/requestAnimationFrame start-scene!))

(store/boot!)
(js/setInterval store/tick! 1000)
