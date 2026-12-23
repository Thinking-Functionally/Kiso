(ns stats.core
  "Public API: data, models, plots and distributions."
  (:require [stats.data :as data]
            [stats.dist :as dist]
            [stats.formula :as formula]
            [stats.linalg :as linalg]
            [stats.model :as model]
            [stats.panel :as panel]
            [stats.plot :as plot]
            [stats.timeseries :as timeseries]))

(def dataset data/dataset)
(def read-csv data/read-csv)
(def column data/column)
(def nrow data/nrow)
(def ncol data/ncol)
(def summary data/summary)

(def parse-formula formula/parse-formula)
(def model-matrix formula/model-matrix)
(def least-squares linalg/least-squares)
(def weighted-least-squares linalg/weighted-least-squares)

(def lm model/lm)
(def confint model/confint)
(def coef model/coef)
(def fitted model/fitted)
(def fitted-values model/fitted-values)
(def residuals model/residuals)
(def vcov model/vcov)
(def predict model/predict)

(def panel-order panel/panel-order)
(def panel-groups panel/panel-groups)
(def balanced-panel? panel/balanced-panel?)
(def within panel/within)
(def first-difference panel/first-difference)

(def lag timeseries/lag)
(def lead timeseries/lead)
(def difference timeseries/difference)
(def autocovariance timeseries/autocovariance)
(def acf timeseries/acf)
(def rolling-mean timeseries/rolling-mean)
(def rolling-sd timeseries/rolling-sd)

(def scatter plot/scatter)
(def add-fit plot/add-fit)
(def render-svg plot/render-svg)

(def normal dist/normal)
(def uniform dist/uniform)
(def exponential dist/exponential)
(def gamma dist/gamma)
(def chi-squared dist/chi-squared)
(def beta dist/beta)
(def student-t dist/student-t)
(def f-dist dist/f-dist)
(def binomial dist/binomial)
(def poisson dist/poisson)

(def pdf dist/pdf)
(def log-pdf dist/log-pdf)
(def cdf dist/cdf)
(def quantile dist/quantile)
(def support dist/support)
(def mean dist/mean)
(def variance dist/variance)

(def rng dist/rng)
(def sample dist/sample)
