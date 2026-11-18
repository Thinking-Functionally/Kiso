(ns puzzles.y2024m09 (:require [puzzles.recent-helpers :as h]))

(def info {:id "2024-09-fences-2" :category "given-solution" :description "Product of colored areas from the reference's hand-solved fence diagram."})

(def given-areas {:red 2 :orange 14 :yellow 19 :green 19 :blue 20 :purple 2})

(defn area-product [areas] (h/product (vals areas)))

(defn solve []
  {:status :given-solution :answer (area-product given-areas) :areas given-areas :method :given-manual-areas :checks {:positive (every? pos? (vals given-areas))} :optimal false})
