# JEPA in Kiso ClojureScript

JEPA means **Joint-Embedding Predictive Architecture**. It is a
self-supervised learning design that predicts the *representation* of a target
view or future state instead of reconstructing raw pixels, waveforms, or tokens.

This directory contains a small, runnable action-conditioned JEPA reference
implementation. It is designed for learning and extension:

- an online encoder produces the current representation;
- an EMA target encoder produces a stable target representation;
- a posterior explains stochastic future information during training;
- a prior samples future uncertainty during planning;
- a predictor models the next representation;
- VICReg-style losses discourage representation collapse;
- a CEM planner uses the learned world model for action selection.

This is not a pretrained or production-scale reproduction of I-JEPA, V-JEPA,
V-JEPA 2, or H-JEPA. It is a complete small reference system for studying the
mechanisms behind those models.

## Why JEPA is a predictive architecture

A generative model normally answers:

```text
How do I reconstruct x_next from the current observation?
```

JEPA instead asks:

```text
How do I predict the useful representation s_next = Enc(x_next)?
```

That distinction is important. A future image can contain many unpredictable
low-level details that do not matter for a task. Predicting every pixel wastes
capacity on details such as texture, compression noise, or illumination.
Predicting a learned representation lets the model concentrate on semantic
structure, dynamics, and useful uncertainty.

The basic JEPA prediction is:

```text
s_t      = Enc_online(o_t)
s_t+1    = stop_gradient(Enc_target(o_t+1))
p_t+1    = Predictor(s_t, a_t, z_t)
loss     = D(p_t+1, s_t+1)
```

where:

- `o_t` is the current observation;
- `a_t` is an action;
- `z_t` represents future information that is not determined by `o_t` and
  `a_t`;
- `D` is an energy or distance in representation space;
- `stop_gradient` prevents the target from being optimized directly;
- `Enc_target` is updated slowly from `Enc_online` with EMA.

## JEPA is not an architecture replacement for the Transformer

JEPA and a Transformer solve different problems:

- a Transformer is a neural-network architecture;
- JEPA is a representation-learning objective and system design.

I-JEPA and V-JEPA implementations commonly use Transformer encoders. A JEPA
system can also use an MLP, CNN, recurrent network, state-space model, or graph
network.

JEPA can use fewer resources than a raw reconstruction objective because it
does not require a pixel/token decoder and can operate on masked or compressed
representations. It is not automatically cheaper than every Transformer model:
the encoder, video token count, rollout horizon, and planner still determine
the total cost.

## The model in this directory

The implementation is action-conditioned:

```text
Training:

o_t ---------> online encoder -------> s_t
a_t ---------------------------------> s_t, a_t, s_target -> posterior q(z | ...)
o_t+1 -------> EMA target encoder ----> s_target
                                         |
                              z ~ q      v
                         predictor(s_t, a_t, z) -> prediction
                                         |
                                         +-> representation loss

Planning:

s_t, a_t -> prior p(z | s_t, a_t)
z ~ p
predictor(s_t, a_t, z) -> s_t+1
repeat for the action horizon
score with CEM
```

The training posterior can see `s_target`; the planning prior cannot. Keeping
these paths separate prevents future-observation leakage.

## Files and responsibilities

| File | Responsibility |
|---|---|
| [model.cljs](./model.cljs) | MLP, predictor, deterministic parameter initialization |
| [latent.cljs](./latent.cljs) | Posterior, prior, Gaussian sampling, KL divergence |
| [losses.cljs](./losses.cljs) | Invariance, variance, and covariance losses |
| [training.cljs](./training.cljs) | EMA, Adam, gradient clipping, full training step |
| [rollout.cljs](./rollout.cljs) | Recurrent multi-step world-model rollout |
| [checkpoint.cljs](./checkpoint.cljs) | Parameter and optimizer serialization |
| [dataset.cljs](./dataset.cljs) | Synthetic stochastic dynamics and intrinsic cost |
| [planner.cljs](./planner.cljs) | CEM elite updates and world-model planning |
| [experiment.cljs](./experiment.cljs) | Multi-step experiment loop and checkpoint lifecycle |
| [jepa_main.cljs](../jepa_main.cljs) | Browser demo entry point |
| [jepa_test.cljs](../jepa_test.cljs) | Kiso-owned assertions |

## Requirements

From the `examples/jax-cljs` directory:

```bash
npm install
npm test
```

The example uses:

- Kiso ClojureScript;
- `@jax-js/jax` for tensors, autodiff, transforms, and random operations;
- Vitest only as the thin test host;
- WebGPU by default in the browser;
- the jax-js WASM backend in Node tests.

The JavaScript files in the surrounding example are interoperability boundaries.
The JEPA model, training logic, tests, and planner are written in ClojureScript.

## Tutorial: use the existing model

### Step 1: Initialize the backend

```clojure
(in-ns 'jax.example.jepa-main)

(-> (jax/init-best)
    (.then
      (fn [backend]
        (println "Selected backend:" (name backend)))))
```

`init-best` prefers WebGPU and falls back to an available backend.

For deterministic WASM tests:

```clojure
(in-ns 'jax.example.jepa-test)

(jax/init :wasm)
```

### Step 2: Define model dimensions

```clojure
(in-ns 'jax.example.jepa.experiment)

(def config
  {:observation-dim 2
   :action-dim 2
   :representation-dim 4
   :latent-dim 2
   :hidden-dim 8})
```

The dimensions are independent of the MLP implementation. A future CNN or ViT
adapter can retain most of the training and planning APIs.

### Step 3: Create a complete parameter tree

```clojure
(in-ns 'jax.example.jepa.model)

(def params (init-params config 2026))
```

The parameter tree contains:

```text
:encoder
:target
:predictor
:posterior
:prior
:cost
```

The online and target encoders start with identical values. That is required
because EMA assumes both encoders represent compatible feature spaces.

### Step 4: Create a stochastic transition batch

```clojure
(in-ns 'jax.example.jepa.dataset)

(def observations
  (np/reshape (np/array [-1 1 1 -1]) [2 2]))

(def actions
  (np/zeros [2 2]))

(def latent
  (np/array [[0.1 -0.2]
             [-0.15 0.3]]))

(def next-observations
  (transition observations actions latent))
```

The synthetic transition is:

```text
next = tanh(observation + 0.35 * action + latent)
```

The latent term makes the environment genuinely stochastic. The same state and
action can therefore lead to different outcomes, giving `z` a real purpose.

### Step 5: Run a JEPA training experiment

```clojure
(in-ns 'jax.example.jepa.experiment)

(def report
  (train config observations actions next-observations
         {:steps 50
          :seed 2026
          :learning-rate 0.001
          :ema-decay 0.99}))

(println "Loss history:" (:losses report))
```

Each training step performs:

1. online encoding of the current observation;
2. target encoding of the next observation;
3. stop-gradient on the target representation;
4. posterior inference with the target representation;
5. prior inference without the target representation;
6. Gaussian reparameterization;
7. next-representation prediction;
8. representation and anti-collapse loss;
9. posterior/prior KL regularization;
10. reverse-mode differentiation;
11. global gradient-norm clipping;
12. Adam update;
13. EMA target update.

The returned report contains:

```clojure
{:params final-parameter-tree
 :optimizer final-adam-state
 :losses [host-number ...]}
```

### Step 6: Imagine a future rollout

Planning must not call the posterior because the future observation is unknown.
Use the prior-only rollout:

```clojure
(in-ns 'jax.example.jepa.rollout)

(def imagined
  (prior-rollout
    (get-in report [:params :predictor])
    (get-in report [:params :prior])
    current-representation
    action-sequence))
```

Each predicted representation becomes the state for the next step:

```text
s'_1 = Predictor(s_0, a_0, z_0)
s'_2 = Predictor(s'_1, a_1, z_1)
s'_3 = Predictor(s'_2, a_2, z_2)
```

For stochastic planning, provide an aligned epsilon tensor. The prior
distribution is then sampled with Gaussian reparameterization.

### Step 7: Plan actions with CEM

```clojure
(in-ns 'jax.example.jepa.planner)

(def plan
  (world-plan
    (:params report)
    current-representation
    goal-representation
    (np/zeros [3 2])
    (np/full [3 2] 0.4)
    {:population 64
     :elites 8
     :iterations 5
     :seed 19
     :lower -1
     :upper 1
     :action-regularizer 0.01}))
```

The CEM loop:

1. samples a population of action sequences;
2. clips each action to the configured bounds;
3. rolls each sequence through the JEPA model;
4. computes goal-distance and action-energy costs;
5. selects the lowest-cost elites;
6. updates the action mean and standard deviation;
7. repeats.

`:mean` is the final planned action sequence.

### Step 8: Save and restore a checkpoint

```clojure
(in-ns 'jax.example.jepa.checkpoint)

(def host-checkpoint
  (save {:params (:params report)
         :optimizer (:optimizer report)}))

(def json
  (.stringify js/JSON (clj->js host-checkpoint)))

(def restored
  (load host-checkpoint))
```

`save` creates host data without live tensor references. `load` reconstructs
caller-owned jax arrays. Dispose the restored checkpoint when it is replaced.

### Step 9: Dispose owned tensors

jax-js arrays use reference-counted ownership. The wrapper's scoped operations
clean up temporary arrays, but long-lived arrays remain caller-owned.

```clojure
(jax/dispose [observations actions next-observations
              (:params report) (:optimizer report)])
```

Do not dispose inputs before the final transformed computation has completed.
Do not let a `jax/scoped` region span a Promise boundary.

## Tutorial: implement JEPA incrementally

The implementation was deliberately built one tested slice at a time. This is
also the recommended learning order.

### 1. Implement one transition

Start with a linear predictor:

```text
p = concatenate(state, action, latent) @ w + b
```

First verify that changing `action` changes the prediction. Then verify that
changing `latent` changes the prediction.

This catches two common errors:

- an action is concatenated but never connected to the output;
- `z` exists in the API but is ignored by the predictor.

### 2. Add an encoder-independent MLP

The model receives parameter data rather than owning one concrete encoder.
This enables later replacement of the MLP with a CNN or ViT.

The MLP applies:

```text
hidden_i = relu(x_i @ w_i + b_i)
output   = x_n @ w_n + b_n
```

Use the same pattern for encoders, predictors, latent heads, and cost heads.

### 3. Add the JEPA invariance loss

Predict in representation space:

```text
mean(square(prediction - target))
```

Do not add an image decoder. A reconstruction decoder changes the learning
objective and hides whether the JEPA representation itself is useful.

### 4. Add anti-collapse regularization

An EMA target can make training more stable, but EMA alone is not enough to
prove that representations do not collapse.

The reference uses:

```text
variance term: penalize feature standard deviation below gamma
covariance term: penalize off-diagonal sample covariance
```

Measure these terms on both prediction and target batches.

### 5. Add an EMA target encoder

After the online optimizer step:

```text
target <- decay * target + (1 - decay) * online
```

Apply `stop-gradient` to the target representation during the loss. EMA and
stop-gradient have separate roles:

- stop-gradient prevents a direct loss gradient into the target encoder;
- EMA creates a slowly moving target over training steps.

### 6. Add posterior and prior latent distributions

Use:

```text
q(z | s_t, a_t, s_t+1)    for training
p(z | s_t, a_t)           for planning
```

The posterior observes the target representation to explain stochastic future
details. The KL term prevents it from carrying unlimited unconstrained
information:

```text
KL(q || p)
```

The prior can be used without future observations and is therefore the
distribution that must be used for rollout and planning.

### 7. Add reparameterized sampling

For diagonal Gaussian parameters:

```text
z = mean + epsilon * exp(0.5 * log_variance)
```

Passing `epsilon` into the sampler makes the operation differentiable and
deterministic for a known PRNG key.

### 8. Add rollout

First implement teacher-fed rollout with explicit latent values. Then implement
prior rollout, where each prediction feeds the next state. Compare error by
horizon instead of relying only on one-step loss.

Multi-step rollout introduces compounding model error:

```text
error_t+1 <= prediction error plus accumulated earlier rollout error
```

This is why one-step accuracy alone is not sufficient.

### 9. Add optimizer state

Keep optimizer moments as data:

```clojure
{:first-moment parameter-shaped-tree
 :second-moment parameter-shaped-tree
 :step integer}
```

Using pytrees keeps the optimizer independent of encoder architecture. Add
global gradient clipping before Adam to prevent one submodule from dominating
the complete gradient norm.

### 10. Add CEM planning

CEM does not need differentiability through the world model. It is useful for
bounded actions and arbitrary cost functions.

Start with a deterministic low-dimensional objective. Verify:

- elites have lower cost than the rejected population;
- action bounds are respected;
- repeated seeds reproduce the action sequence;
- world-model planning never calls the posterior.

### 11. Add metrics

A JEPA experiment should report more than total loss:

- prediction loss;
- variance loss;
- covariance loss;
- latent KL;
- per-feature standard deviation;
- effective representation rank;
- one-step prediction error;
- rollout error by horizon;
- EMA target distance;
- planned action cost;
- steps per second and tensor/backend usage.

Collapse can be invisible in total loss if the encoder and target collapse
together.

### 12. Replace the MLP

After the mechanics pass tests, replace the encoder adapter:

```text
MLP -> CNN -> patch tokenizer -> small Vision Transformer
```

Keep the same contracts:

- encoder maps observation to representation;
- target encoder matches online encoder output shape;
- predictor accepts representation, action, and latent;
- prior excludes future observation input;
- all transform outputs are caller-owned.

## Example exercises

1. Increase `representation-dim` and inspect collapse metrics.
2. Set the KL weight to zero and observe posterior behavior.
3. Add deterministic and stochastic rollout from the same prior.
4. Compare one-step loss with a three-step rollout loss.
5. Replace `CEM` with a gradient planner.
6. Replace the MLP with a small convolutional encoder.
7. Add patch masking to create an image-oriented JEPA adapter.
8. Add a recurrent memory state to the prior and predictor.
9. Compare WebGPU and WASM throughput on the same experiment.
10. Add a hierarchical slow-timescale latent state.

## Backend and performance guidance

For this implementation:

1. use WebGPU for browser training when available;
2. use jax-js WASM as the portable CPU path;
3. use WASM in deterministic Node tests.

Do not compile the outer Kiso controller to AssemblyScript solely for JEPA
performance. The expensive tensor and autodiff operations belong to jax-js, and
crossing into a separate Kiso WASM runtime would add another interoperability
boundary without automatically accelerating those kernels.

An AssemblyScript implementation becomes relevant only when profiling shows a
pure numeric controller loop is the bottleneck and that loop can run without
frequent conversion between jax-js JavaScript tensor objects and WASM.

## Current scope

Included:

- action-conditioned JEPA;
- online and EMA target encoders;
- posterior/prior latent inference;
- VICReg variance and covariance regularization;
- Adam and global gradient clipping;
- checkpoint serialization;
- multi-step rollout;
- CEM-MPC;
- deterministic Kiso tests;
- a WebGPU-capable browser demonstration.

Not included:

- pretrained checkpoints;
- large image/video datasets;
- distributed or multi-GPU training;
- production robotics safety guarantees;
- exact I-JEPA/V-JEPA/H-JEPA reproduction;
- claims of parity with large-scale pretrained models.

## Tests

Run all Kiso-owned tests from `examples/jax-cljs`:

```bash
npm test
```

The single JavaScript test transport registers the suites in
[test_suites.cljs](../../test_suites.cljs). Test behavior remains in
ClojureScript.

## Browser demo

```bash
cd examples/jax-cljs
npm run dev
```

Open:

```text
http://localhost:5173/jepa.html
```

The page runs a small synthetic training experiment and a bounded CEM plan. It
displays the selected backend, loss history, final loss, and planned action
sequence.
