# @thinking-functionally/stats-econometrics

Econometric models for `@thinking-functionally/stats`. Domain algorithms
consume the fitted model data contract and do not modify the core package.

## Heteroskedasticity-robust covariance

```clojure
(ns report
  (:require [stats.core :as stats]
            [stats.econometrics.covariance :as econ]))

(def fit (stats/lm data "y ~ x + group"))

(econ/hc0 fit)
(econ/hc1 fit)   ; R sandwich finite-sample correction
```

Both functions return:

```clojure
{:terms ["(Intercept)" "x" "group:b"]
 :matrix [[...]]}
```

HC0 and HC1 are currently implemented for unweighted `lm` fits. Weighted,
clustered, and HAC covariance are separate extensions.

Expected covariance values are checked against R 4.6.2.
