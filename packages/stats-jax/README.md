# @thinking-functionally/stats-jax

Optional JAX backends for Kiso stats. This package owns jax-js array creation,
reference lifetime, device execution, and synchronous WASM readback. Core
stats packages remain synchronous and JAX-free.

## Financial returns

```clojure
(ns report
  (:require [stats.jax.returns :as jstats]))

(jstats/init :wasm) ; await its Promise
(jstats/log-returns prices)
```

`log-returns` returns ordinary Clojure data and matches the Float64 CPU
implementation within JAX numerical tolerance. It is dense-only: resolve NA
with the CPU/domain package before converting to JAX arrays. Invalid input is
an error, not a silent CPU fallback.

## Backend selection

Benchmarking `@jax-js/jax` 0.1.30 on Node/WASM showed that scalar log returns
are slower than the native JS loop even at one million observations:

```text
1,000,000 points: CPU ~3.1 ms
JAX operation ~12.0 ms plus ~3.1 ms readback
```

Use CPU for scalar/streaming operations. Add JAX implementations where device
compute dominates transfer and dispatch: matrix kernels, batched simulation,
autodiff/optimization, Monte Carlo, and neural models. Each operation needs a
CPU/JAX equivalence test and measured crossover threshold.

An initial covariance matrix benchmark showed the crossover depends on shape:

```text
100 × 8:    CPU ~0.6 ms, JAX ~6.4 ms
1000 × 32:  CPU ~13.4 ms, JAX ~6.7 ms
10000 × 64: CPU ~45.8 ms, JAX ~98.6 ms
```

These are Node/WASM measurements, not a universal backend rule. Rebenchmark on
WebGPU and for production shapes before selecting JAX automatically.
