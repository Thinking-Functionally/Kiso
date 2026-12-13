(ns jax.core
  "Public lifecycle, transformation, readback, and memory API for jax-js.

  Wrapped calls retain caller-owned arguments. Returned arrays belong to the
  caller and must be passed to dispose, or created inside scoped so temporary
  references are released automatically. Scopes are synchronous and must not
  cross a Promise boundary.

  init-best selects and stores the best available backend in this priority:
  WebGPU, WASM, WebGL, CPU. Repeated calls share one initialization Promise.
  init remains available when tests or deployments require an explicit backend.

  Use to-clj for synchronous WASM readback and to-clj-async for GPU readback.
  Metadata accessors do not consume references. Raw and call are intentional
  escape hatches for new jax-js APIs that are not yet wrapped."
  (:require [jax.runtime :as rt]))

(def profiler-start rt/profiler-start)
(def profiler-stop rt/profiler-stop)

(def devices rt/devices)
(def default-device rt/default-device)
(def set-default-device rt/set-default-device)
(def device-put rt/device-put)
(def item rt/item)
(def block-until-ready rt/block-until-ready)

(def raw-lax rt/raw-lax)

(def raw rt/raw)
(def init-best rt/init-best)

(def once-async rt/once-async)

(def init rt/init)
(def dispose rt/dispose)
(def retain rt/retain-tree)
(def scoped rt/scoped)
(def grad rt/grad)
(def value-and-grad rt/value-and-grad)

(def jit rt/jit)
(def jacfwd rt/jacfwd)
(def jacrev rt/jacrev)
(def hessian rt/hessian)

(def vjp rt/vjp)

(def jvp rt/jvp)

(def vmap rt/vmap)
(def shape rt/shape)
(def dtype rt/dtype)
(def ndim rt/ndim)
(def size rt/size)
(def device rt/device)
(def to-clj-async rt/to-clj-async)

(def to-clj rt/to-clj)
(def array? rt/jax-array?)
(def tree-map rt/tree-map)
(def leaves rt/leaves)
(def call rt/call-root)
(def invoke-method rt/invoke-method)
