# @thinking-functionally/jax-cljs

Ownership-safe Kiso bindings for `@jax-js/jax` 0.1.30.

The package contains the reusable runtime and numerical wrappers only:

- `jax.core`: initialization, scoped ownership, transforms, readback
- `jax.numpy`: NumPy operations
- `jax.numpy.linalg`, `jax.numpy.fft`
- `jax.lax`, `jax.nn`, `jax.random`

ML examples, training loops, browser demos, and book companion code remain in
`examples/jax-cljs`.

```clojure
(ns my.stats
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(-> (jax/scoped
      #(let [x (np/array values {:dtype :float64})]
         (np/mean (np/square x))))
    jax/to-clj)
```

The package's Vite namespace root is declared in `package.json`; consumers need
`@thinking-functionally/kiso/vite`, not a per-namespace alias. jax-js arrays use
move ownership, so internal array lifetime stays behind `jax.core/scoped` and
is never exposed to stats core.
