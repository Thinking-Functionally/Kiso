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
(econ/newey-west fit 2)
(econ/newey-west fit) ; automatic floor(4 * (n/100)^(2/9))
(econ/clustered-covariance fit cluster-ids)
```

Both functions return:

```clojure
{:terms ["(Intercept)" "x" "group:b"]
 :matrix [[...]]}
```

HC0 and HC1 are currently implemented for unweighted `lm` fits. Weighted,
clustered, and prewhitened HAC covariance are separate extensions.

Newey-West uses Bartlett weights, supports an explicit non-negative lag, and
accepts no weight option. Its default lag is the common R bandwidth rule
`floor(4 * (n/100)^(2/9))`.

`clustered-covariance` applies CR1: `G/(G-1) * (N-1)/(N-k)`. Cluster IDs may
align with fitted rows or with the original dataset rows; the latter are
selected using the fitted model's `:rows`. Nil/NA IDs, one-cluster samples,
length mismatches, weighted models, and exhausted residual degrees of freedom
are errors.

Expected covariance values are checked against R 4.6.2.

## Autoregression

`ar-ols` is deliberately OLS, not maximum-likelihood `arima`:

```clojure
(ns report
  (:require [stats.econometrics.timeseries :as ets]))

(def model (ets/ar-ols observations 2))
(ets/forecast-ar model 12)
```

Lagged rows with NA are omitted, original observation indices are retained in
`:rows`, and coefficients/inference use the shared `stats` `lm` result. Use
`{:intercept false}` for a zero-mean/no-intercept regression. Forecasts are
recursive point forecasts; no innovation distribution or forecast interval is
assumed.

## ARMA approximation

```clojure
(def arma (ets/arma-ols observations 1 1))
```

`arma-ols` is a two-stage Hannan–Rissanen-style OLS approximation:

1. fit AR(p+q) to obtain preliminary innovations
2. regress the response on p response lags and q lagged innovations

It preserves original indices and reuses `stats` `lm`. It is intentionally not
maximum-likelihood `arima` and should not be presented as such. GARCH/ARIMA
likelihood estimation remains a separate optimization task.
