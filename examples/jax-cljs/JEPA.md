# Action-Conditioned JEPA Reference

This example is a complete small, runnable JEPA learning and planning system
written in Kiso. It is intended for studying the architecture, not for claiming
pretrained V-JEPA/I-JEPA parity.

## Architecture

```text
observation_t ──> online encoder ──> s_t ─┐
action_t ──────────────────────────────────┼─> p(z | s_t, a)
                                          ├─> z -> predictor -> predicted s_(t+1)
observation_(t+1) -> EMA target -> target s_(t+1) --^
                         stop-gradient
```

During training, `q(z | s_t, a_t, target_s_(t+1))` observes the next
representation and is regularized toward the prior. During planning, only the
prior can be used; the planner therefore has no future-observation leakage.

The loss combines:

- invariance: prediction error in representation space;
- variance and covariance regularization to detect collapse;
- KL regularization between posterior and prior;
- EMA target encoding with stop-gradient.

## Modules

- `model.cljs`: dense modules, predictor, deterministic parameter initialization;
- `latent.cljs`: posterior, prior, reparameterization, Gaussian KL;
- `losses.cljs`: invariance and VICReg anti-collapse components;
- `training.cljs`: EMA, integrated loss, Adam state, one-step update;
- `checkpoint.cljs`: lossless host-data serialization and restore;
- `rollout.cljs`: multi-step posterior/prior imagination;
- `dataset.cljs`: bounded stochastic dynamics and intrinsic cost;
- `planner.cljs`: bounded CEM and JEPA world-model scoring;
- `experiment.cljs`: checkpoint lifecycle and finite loss-history collection;
- `jepa_main.cljs`: browser training and CEM demonstration.

Training applies global gradient-norm clipping before Adam, and checkpoints
contain both parameter and optimizer moment pytrees.

Every public model function has an English docstring describing its input
contract, formula or purpose, and tensor ownership where relevant.

## Extension points

The parameter APIs deliberately do not depend on the MLP implementation:

- replace `:encoder` and `:target` with CNN or Vision Transformer adapters;
- replace Gaussian latent heads with categorical or mixture distributions;
- use teacher forcing, scheduled sampling, or uncertainty ensembles in rollout;
- replace CEM with gradient planning or a learned actor;
- add image masking for I-JEPA or temporal tokens for V-JEPA;
- add hierarchical latent state for multiple time scales;
- train the supplied cost head against environment rewards or constraints.

## Performance and WASM

The Kiso control code remains JavaScript because the `jax-js` wrapper uses
JavaScript tensor objects, automatic differentiation, random keys, transforms,
and ownership scopes. Compiling the outer controller to Kiso AssemblyScript is
not expected to accelerate JEPA and would add another interoperability boundary.

The tensor backend should be selected at runtime:

1. WebGPU when available;
2. jax-js WASM for portable CPU correctness/performance;
3. WebGL or CPU as further fallbacks.

The demo uses `init-best` and displays the selected backend. Unit tests
explicitly use the WASM backend. A future benchmark should compare identical
training and planning workloads on WebGPU, WASM, and WebGL using steps per
second, peak tensor count, and end-to-end planning latency.

## Scope and limitations

This reference includes training, latent inference, EMA, anti-collapse
regularization, multi-step rollout, CEM-MPC, tests, and a browser demonstration.
It does not provide:

- pretrained V-JEPA/I-JEPA weights;
- large video or image datasets;
- distributed or multi-GPU training;
- production robotics guarantees;
- exact reproduction of a particular Meta model configuration.

## Run

```bash
cd examples/jax-cljs
npm test
npm run dev
```

Open `/jepa.html`. The page runs 12 small training steps and a bounded CEM plan.
