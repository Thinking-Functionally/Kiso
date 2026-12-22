(ns stats.core
  "Public API: data, models and plots."
  (:require [stats.data :as data]
            [stats.model :as model]
            [stats.plot :as plot]))

(def dataset data/dataset)
(def read-csv data/read-csv)
(def column data/column)
(def nrow data/nrow)
(def ncol data/ncol)
(def summary data/summary)

(def lm model/lm)
(def confint model/confint)

(def scatter plot/scatter)
(def add-fit plot/add-fit)
(def render-svg plot/render-svg)
