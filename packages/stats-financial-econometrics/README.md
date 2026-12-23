# @thinking-functionally/stats-financial-econometrics

Financial econometrics primitives for ordered price/return vectors. Expected
values are checked against equivalent base R formulas.

## Compute backends

The default implementation uses ordinary Float64 arrays and is the semantic
reference. JAX acceleration belongs in a separate `@thinking-functionally/stats-jax`
module: it must implement the same API and pass equivalence tests, but remains
optional because it requires explicit array/device ownership.

This package remains synchronous and contains no JAX/GPU dependency.

## Returns

```clojure
(ns report
  (:require [stats.finance.returns :as r]))

(r/simple-returns prices)
(r/log-returns prices)
(r/cumulative-returns returns)
(r/drawdown wealth-index)
(r/annualized returns 252) ; [mean, sample-volatility]
```

`nil` denotes NA and propagates at the affected observation. Non-finite inputs,
zero denominators, negative/zero log-return prices, and invalid period counts
are errors.

## Rolling and covariance

```clojure
(r/rolling-mean values 20) ; delegated to stats.timeseries
(r/rolling-sd returns 20)  ; delegated to stats.timeseries
(r/covariance x y)
(r/correlation x y)
(r/covariance-matrix observation-rows)
```

Rolling moments use full trailing windows and omit NA inside each window.
Covariance/correlation use pairwise-complete observations and sample variance.
`covariance-matrix` is dense, finite, n-observations-by-p-variables data with
sample covariance.

## Volatility

```clojure
(ns report
  (:require [stats.finance.volatility :as vol]))

(vol/realized-volatility returns)
(vol/realized-volatility returns 252)
(vol/ewma-variance returns 0.94)
(vol/ewma-volatility returns 0.94)
```

Realized volatility is `sqrt(sum(r^2))`, with optional annualization by
`sqrt(periods)`. EWMA follows RiskMetrics:
`v[t] = lambda*v[t-1] + (1-lambda)*r[t]^2`, seeded by the first non-NA
return's squared value. Nil positions stay nil; the next non-NA return
continues the previous variance state.

## JAX acceleration contract

The first optional `stats-jax` implementation should cover these operations in
the same order:

1. `simple-returns`, `log-returns`, `cumulative-returns`
2. `rolling-mean`, `rolling-sd`
3. matrix covariance/correlation

Accelerated equivalents must pass CPU/JAX equivalence tests at documented
tolerances for float64 WASM data. They should fall back to CPU below the
measured transfer/dispatch break-even, and must never change NA or validation
semantics. JAX's reference lifecycle remains inside `stats-jax`.
