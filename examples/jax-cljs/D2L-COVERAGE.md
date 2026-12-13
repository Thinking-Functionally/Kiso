# D2L Mathematics Reference Coverage

Reference: <https://d2l.ai/chapter_mathematics-for-deep-learning/>

Status meanings:

- `implemented`: a runnable Kiso/jax-js example and test cover the stated computational idea
- `partial`: the exact idea is demonstrated, but a larger reference system or proof is outside this example
- `not implemented`: no runnable implementation exists yet

This manifest maps implementation to the reference. It does not claim that
running an example reproduces D2L prose, proofs, figures, or every exercise.

## 21 Linear Algebra

| Section | Reference topic | Function(s) | Status |
|---|---|---|---|
| 21.1.1 | Vector geometry | `vector-geometry`, `projection`, `angle` | implemented |
| 21.1.1.2 | Projection onto a line | `projection` | implemented |
| 21.1.1.3 | Cauchy-Schwarz and angle | `cauchy-margin`, `angle` | implemented |
| 21.1.2 | Subspaces and least squares | `projection-onto-subspace`, `least-squares` | implemented |
| 21.1.3 | High-dimensional cosine / hyperplanes | `random-cosine-magnitude`, `hyperplane-distance` | implemented |
| 21.2.1.2 | Composition | `compose-maps` | implemented |
| 21.2.1.3 | Orthogonal maps | `orthogonality-residual` | implemented |
| 21.2.2 | Invertibility | `inverse-roundtrip` | implemented |
| 21.2.3 | Determinants / volume scaling | `volume-factor` | implemented |
| 21.3.1.1 | Eigenpairs | `eigenpair-residual` | implemented |
| 21.3.1.2 | Characteristic polynomial | `eigenvalues-2x2` | implemented, 2x2 exact |
| 21.3.1.3 | Powers and diagonalization | `markov-power` | implemented |
| 21.4.1.1 | Gershgorin discs | `gershgorin-radii` | implemented, radii |
| 21.4.1.2 | Power iteration | `power-iteration` | implemented |
| 21.4.2.3 | Transient growth | `matrix-power-vector` | implemented |
| 21.4.2.4 | Pseudospectra/resolvent | `pseudoresolvent-norm` | implemented |
| 21.4.2.5 | Jacobian products | `jacobian-product-norm` | implemented |
| 21.5.1 | SVD and norms | `svd-diagnostics` | implemented |
| 21.5.2 | Eckart-Young low rank | `low-rank` | implemented |
| 21.5.3 | Pseudoinverse | `pseudoinverse` | implemented |
| 21.5 advanced | Spectral normalization / full model integration | — | not implemented |

## 22 Calculus and Automatic Differentiation

| Section | Reference topic | Function(s) | Status |
|---|---|---|---|
| 22.1.1.1 | Difference quotient | `finite-difference` | implemented |
| 22.1.2.4 | Softplus/sigmoid/logit derivatives | `softplus`, `softplus-derivatives` | implemented |
| 22.1.5 | Newton's method | `newton-scalar` | implemented |
| 22.2.1.2 | Gradient | `gradient-quadratic`, `logsumexp-gradient` | implemented |
| 22.2.1.3 | Directional derivative | `directional-derivative` | implemented |
| 22.2.3 | Hessian | `hessian-quadratic` | implemented |
| 22.2.3.2 | Second-order Taylor | `taylor2` | implemented |
| 22.3.1 | Chain rule as path sum | `graph-output` | implemented |
| 22.3.2.2 | Backward pass / adjoints | `graph-gradient`, `graph-output-and-gradient` | implemented |
| 22.4.1.1 | Jacobian | `jacobian-rotation` | implemented |
| 22.4.2.2 | Network Jacobian chain | `relu-network-output`, `relu-network-gradient` | implemented |
| 22.4.3 | Matrix VJP | `matrix-product-vjp` | implemented |
| 22.5.1.1 | Dual numbers | `dual-*` | implemented |
| 22.5.1.3 | Forward mode / JVP | jax `jax/jvp` examples | implemented |
| 22.6.1.1 | Riemann sums | `left-riemann-sum` | implemented |
| 22.6.2.3 | Gaussian integral | `normal-integral` | implemented |
| 22.7.2.2 | Leibniz moving-boundary rule | `leibniz-uniform-derivative` | implemented |
| 22.7.3.1 | Score-function estimator | `score-function-estimate` | implemented |
| 22.7.3.2 | Pathwise estimator | `pathwise-estimate` | implemented |

## 23 Optimization

| Section | Function(s) | Status |
|---|---|---|
| 23.1 | `safe-step-bound`, `gradient-descent-step`, `momentum-step` | implemented |
| 23.2 | `newton-step`, `bfgs-inverse-update` | implemented |
| 23.3 | `convexity-gap` | implemented |
| 23.4 | `fixed-step-noise-floor` | implemented |
| 23.5 | `adam-step` | implemented |
| 23.6 | `project-nonnegative`, `kkt-residual` | implemented |
| 23.7 | `quadratic-lagrangian-residual` | implemented |
| 23.8 | `condition-number-diag` | implemented |
| 23.9 advanced | interior-point/operator splitting | not implemented |

## 24 Probability and Statistical Learning

| Section | Function(s) | Status |
|---|---|---|
| 24.1.1.1 | `bin-probability-to-density` | implemented |
| 24.3 | `gaussian-log-pdf`, `bernoulli-log-pmf` | implemented |
| 24.4 | Beta posterior / exponential-family likelihood patterns | partial |
| 24.5 | `sample-moments`, `standard-error`, `confidence-interval` | implemented |
| 24.6 | `gaussian-mle`, `gaussian-log-likelihood`, `bernoulli-fisher-information` | implemented |
| 24.7 | `toy-elbo`, `mixture-em-step` | implemented |
| 24.8 | `metropolis-normal-step`, `bernoulli-posterior-mean` | implemented; general MCMC/VI not implemented |
| 24.9 | `hoeffding-tail-bound` | implemented |
| 24.10 | uniform convergence / broad generalization-bound experiments | not implemented |
| 24.11.2.1 | `fit-bernoulli-nb` counting, MLE, Laplace smoothing | implemented |
| 24.11.2.2 | `bernoulli-nb-log-scores` | implemented |
| 24.11.2.3 | `bernoulli-nb-weights` affine boundary | implemented |

## 25 Information Theory and Divergences

| Section | Function(s) | Status |
|---|---|---|
| 25.1 | `entropy`, `cross-entropy`, `kl-divergence` | implemented |
| 25.2 | `perplexity` | implemented |
| 25.3 | `total-variation`, `jensen-shannon` | implemented |
| 25.4 | `wasserstein-1d` | implemented, 1D empirical case |
| 25.5 | `score-matching-1d` | implemented |
| 25.6 | `mutual-information`, `fano-bound` | implemented |
| 25.7 | `infonce-loss` | implemented |
| 25.4 advanced | high-dimensional transport solver | not implemented |

## 26 Dynamics, Flows, and Diffusion

| Section | Function(s) | Status |
|---|---|---|
| 26.1 | `solve-ivp`, `exponential-decay`, `rotation-field` | implemented |
| 26.2 | `euler-step`, `rk4-step`, `stability-multiplier`, `integrate` | implemented |
| 26.3 | `neural-ode-one-step-rate-gradient` | partial: one fixed RK4 step |
| 26.3.2 | `linear-adjoint-rate-gradient` | implemented, exact linear special case only |
| 26.4 | `euler-maruyama-step`, `ou-exact-step` | implemented |
| 26.5 | `ou-variance-evolution`, `gaussian-score` | implemented |
| 26.7.2 | `flow-matching-loss` | implemented, straight-transport identity |
| 26.6 / 26.7 full | trained score/diffusion/flow systems | not implemented |
| 26.7.3 | general optimal transport | not implemented |

## Remaining concrete gaps

The manifest intentionally exposes missing work. The largest exact reference
gaps are:

- 24.10 uniform convergence / post-selection generalization experiments
- 24.11.3–24.11.4 full calibration/bootstrap/reliability workflow
- 25.4 high-dimensional transport and 25.5 unnormalized model training
- 26.3.2 general continuous-adjoint solver
- 26.6–26.7 trained score/diffusion/flow systems

These are not marked implemented by reducing them to a toy formula.
