(ns daily-grace.main
  (:require [su.core :as su]
            [daily-grace.store :as store]
            [daily-grace.views :as views]))

(su/mount (js/document.getElementById "app") [::views/daily-grace-app])
(store/start!)
