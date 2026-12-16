# jax-cljs

A thin Kiso wrapper for `@jax-js/jax` 0.1.30. The wrapper keeps direct access to
the raw modules while handling the repetitive parts of jax-js interop:

- reference retention for wrapped calls
- synchronous ownership scopes
- Kiso maps/vectors as pytrees
- Clojure functions passed to transforms
- synchronous and asynchronous readback
- common NumPy, NN, and random operations
- convolution, attention, FFT, and linear algebra wrappers
- kebab-case options and keyword dtypes/devices

The wrapper implementation is in `src/jax/` and is written in Kiso
ClojureScript. `src/jax/bridge.js` only re-exports the npm package because Kiso
does not currently compile string module specs in `:require`.

## Machine-learning examples

### Action-conditioned JEPA

The Kiso JEPA reference provides a runnable representation-learning and
planning path: online/EMA encoders, posterior and prior latent inference,
VICReg anti-collapse losses, multi-step rollout, Adam checkpoints, and CEM-MPC.
Open `jepa.html` for a small WebGPU/WASM demonstration.

See [`JEPA.md`](./JEPA.md) for the architecture, source map, extension points,
performance guidance, and scope limitations.

### D2L Mathematics for Deep Learning

The mathematics examples follow the reference chapter order in
<https://d2l.ai/chapter_mathematics-for-deep-learning/> rather than
inventing a separate curriculum:

1. Linear algebra: `linear-algebra.html`
2. Calculus and autodiff
3. Optimization
4. Probability and statistics
5. Information theory
6. Dynamics, flows, and diffusion

Chapter 21 currently implements D2L Sections 21.1–21.5 through projection and
angles, normal-equation least squares, power iteration, Gershgorin row bounds,
and SVD low-rank approximation. Where jax-js does not expose a general
non-symmetric eigensolver, the runnable example uses D2L's matrix-vector power
iteration rather than fabricating an eigen API.

Current computational coverage:

| D2L chapter | Implemented runnable material |
|---|---|
| 21 Linear Algebra | 21.1 geometry/Cauchy/projection/subspaces/least squares/hyperplanes; 21.2 maps/composition/inverse/determinant; 21.3 eigenpair/Markov powers; 21.4 power iteration/Gershgorin/transient growth/pseudospectra; 21.5 SVD/Eckart-Young/pseudoinverse/norms/conditioning |
| 22 Calculus | Finite/central differences, softplus derivatives, multivariable LSE gradient, chain graph/backprop, matrix ReLU VJP, JVP/Jacobian/Hessian/Taylor, Riemann/Gaussian integration, score-function/pathwise gradients, scalar Newton |
| 23 Optimization | Smoothness/step ceiling, narrow-bowl conditioning, gradient descent, momentum, Newton, Adam, convexity, stochastic noise floor, KKT/projection/Lagrangian residual |
| 24 Probability | Densities, joint distributions and Jacobians, exponential family and GLM gradients, conjugate priors, hypothesis tests, bootstrap, MLE/Fisher, ELBO/EM, MCMC, Hoeffding, uniform-convergence and Rademacher bounds, double descent, Bernoulli Naive Bayes with calibration |
| 25 Information Theory | Entropy, cross-entropy, KL, perplexity, total variation, Jensen-Shannon, MMD and kernels, Wasserstein and Sinkhorn, Stein/Fisher scores and KSD, mutual information, InfoNCE, Fano |
| 26 Dynamics | IVP solver, Euler/RK4, Euler-Maruyama, OU, continuous adjoint vs unrolled gradient, Hutchinson trace, implicit/denoising score matching, rectified flow, Gaussian optimal transport |

The page and tests intentionally do not claim to implement every derivation in
the full appendix as prose or figures. Advanced systems that require separate
training infrastructure—such as a general
high-dimensional optimal-transport solver, MCMC/VI posterior engines, and an
end-to-end diffusion/score model—are documented as future work rather than
represented by simplified substitutes. The experiments above cover their
underlying computational building blocks without pretending the full production
systems already exist.

For the section-by-section audit, see
[`D2L-COVERAGE.md`](./D2L-COVERAGE.md). Each entry maps a D2L section number to
the runnable source function and distinguishes implemented, partial, and
missing work.

### Primal linear SVM

The linear SVM follows the hinge-loss + L2 derivation:

```clojure
(def loss-and-grad (jax/value-and-grad svm/loss))

(def [params loss]
  (svm/train-linear-svm
    {:w (np/zeros [2]) :b (np/array 0)}
    x y
    0.01 0.2 20))
```

The implementation JIT-compiles `value-and-grad`, treats `lambda` and the
learning rate as traced jax values, regularizes `w` but not the intercept, and
disposes generated training history while retaining only the current
params/loss. Open `svm.html` for a browser demonstration using automatic
backend selection.

The kernel path implements the constrained dense C-SVM dual:

```text
maximize  1^T alpha - 1/2 (alpha*y)^T K (alpha*y)
subject   0 <= alpha <= C
          y^T alpha = 0
```

`train-dual-svm` uses JIT-compiled projected-gradient ascent. A fixed
48-iteration bisection projects each candidate onto the box/equality feasible
set, then `dual-intercept` computes the bias from numerically free support
vectors. `extract-support-vectors` produces the deployment arrays.

RBF helper functions compute the Gram matrix and kernel
decision/prediction:

```clojure
(svm/rbf-gram a b gamma)
(svm/train-dual-svm initial-alpha gram y c learning-rate epochs)
(svm/dual-intercept gram trained-alpha y c)
(svm/extract-support-vectors x y trained-alpha 1e-4)
(svm/kernel-decision x support-vectors alpha-y intercept gamma)
(svm/kernel-predict x support-vectors alpha-y intercept gamma)
```

This is a full dense binary C-SVM formulation with linear/RBF kernels. It uses
projected gradient rather than LIBSVM's SMO solver, does not provide dual-gap
certificates or sparse shrinking, and does not bundle multiclass OVO/OVR policy.
Those production optimizer features should not be confused with the model
constraints or inference implementation already covered here.

## Automatic backend selection

Use `init-best` when the application should select the fastest supported
backend:

```clojure
(-> (jax/init-best)
    (.then
      (fn [backend]
        (println "selected backend:" backend))))
```

The default priority is:

```text
WebGPU → WASM → WebGL → CPU
```

Initialization is an async singleton. Concurrent and later calls to
`init-best` share the same Promise and do not repeatedly initialize jax-js.

An explicit priority can still be supplied:

```clojure
(jax/init-best [:webgl :wasm])
```

Use `init` only when the backend must be fixed, for example in correctness
tests:

```clojure
(jax/init :wasm)
```

## Run

```bash
npm install
npm test
npm run dev
npm run build
```

All test names and assertions live in Kiso `*_test.cljs` files. The test
directory intentionally contains one generic JavaScript entry point,
`test/kiso.test.js`, because Vitest requires a `.test.js` host; that file owns
no Kiso-specific assertions.

The browser GPU smoke is available after `npm run dev`:

```text
http://127.0.0.1:5173/gpu.html?backend=webgpu&size=512
http://127.0.0.1:5173/gpu.html?backend=webgl&size=512
http://127.0.0.1:5173/gpu.html?backend=wasm&size=512
```

For bounded in-flight throughput, add a queue depth:

```text
http://127.0.0.1:5173/gpu.html?backend=webgpu&size=512&mode=throughput&depth=4
```

The default correctness smoke verifies the requested device with:

- a warm JIT-compiled matrix multiplication benchmark
- an NCHW convolution
- scaled dot-product attention
- correct output values
- steady-state duration and GFLOP/s

An unsupported backend is reported as a failure. It is not silently replaced
with another backend.

## Basic use

```clojure
(ns app.main
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn train []
  (-> (jax/init :wasm)
      (.then
       (fn [_]
         (let [result (jax/scoped
                        (fn []
                          (let [x (np/array [1 2 3])]
                            (np/add (np/square x) 1))))]
           (println (jax/to-clj result))
           (jax/dispose result))))))
```

## Ownership

Wrapped calls retain every caller-owned jax array argument. Their result is
owned by the caller. Use `dispose` explicitly, or `scoped` for temporary
computation:

```clojure
(jax/scoped
  (fn []
    (-> (np/array [1 2 3])
        np/square
        np/sum)))
```

Only arrays contained in the returned tree survive the scope. Scopes are
synchronous; do not span a Promise boundary. Await `to-clj-async`,
`device-put`, or other async operations after leaving the scope.

Transformed functions returned by `jit`, `vmap`, `vjp`, `jacfwd`, and related
APIs expose `dispose` when the raw jax-js function does.

## Raw escape hatches

The wrapper is intentionally thin. Direct module objects are exported as
`jax.core/raw`, `jax.numpy/raw`, `jax.nn/raw`, and `jax.random/raw`.

Generic calls are also available:

```clojure
(jax/call "someNewTransform" f)
(np/call "kron" a b)
(jax/invoke-method x "astype" :float32)
```

GPU-oriented namespaces:

```clojure
(:require [jax.lax :as lax]
          [jax.nn :as nn]
          [jax.numpy.fft :as fft]
          [jax.numpy.linalg :as linalg])

(lax/conv input kernel [1 1] "VALID")
(nn/dot-product-attention query key value {:is-causal true})
(fft/rfft signal)
(linalg/solve matrix rhs)
```

## Kiso-specific differences

This example stays entirely within `examples/jax-cljs`, so it does not extend
Kiso's compiler or runtime. Consequently:

- use `(jax/to-clj x)` instead of CLJS `@x`
- use `(jax/shape x)` instead of `(:shape x)`
- use `(jax/scoped (fn [] ...))` instead of a `with-scope` macro
- define transformed functions with `def` rather than a cross-file `defjit`
- use `np/add`, `np/subtract`, `np/multiply`, and `np/divide`; their names are
  variadic and avoid the Kiso operator-name collision between `add` and `+`

The verified jax-js contract is pinned to 0.1.30. New APIs remain available
through the raw module exports and generic call helpers.

## GPU performance notes

Use WebGPU as the primary backend for transformer, CNN, and large linear
algebra workloads. WebGL is a compatibility fallback and WASM is the
deterministic CPU baseline.

For meaningful measurements:

- warm the JIT function once before timing
- wait for readiness before reading the timer
- avoid readback between GPU operations
- retain parameters on the target device
- measure multiple executions
- dispose old outputs and transformed functions

The benchmark page reports the selected runtime's actual device. Its default
mode uses sequential barriers for deterministic correctness and isolated
operation latency. Throughput mode submits a bounded window of operations and
synchronizes only when that window is full. Queue depth is constrained to 1–16
to prevent unbounded memory growth and GPU queue accumulation.

Performance depends on browser, adapter, driver, GPU, matrix size, queue depth,
and first-compilation cache state. The page separates warm-up from
steady-state execution.
