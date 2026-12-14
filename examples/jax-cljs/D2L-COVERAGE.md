# D2L Mathematics Reference Coverage

Reference: <https://d2l.ai/chapter_mathematics-for-deep-learning/>

## Ordering contract

Entries are ordered exactly by the reference hierarchy:

1. chapter number, ascending
2. section number, ascending
3. subsection number, ascending

Functions with the same section follow the order in which the reference
introduces the computational idea. File locations are included so navigation
is deterministic rather than dependent on the order of a large chapter file.

Status meanings:

- `implemented`: a runnable Kiso/jax-js example and test cover the stated computational idea
- `partial`: the exact idea is demonstrated, but a larger reference system or proof is outside this example
- `not implemented`: no runnable implementation exists yet

This manifest maps implementation to the reference. It does not claim that
running an example reproduces D2L prose, proofs, figures, or every exercise.

### 21 Linear Algebra

| Section | Reference topic | Source file / function(s) | Status |
|---|---|---|---|
| 21.1.1 | Vector geometry | `linear_algebra.cljs`: `vector-geometry` | implemented |
| 21.1.1.2 | Projection onto a line | `linear_algebra.cljs`: `projection` | implemented |
| 21.1.1.3 | Cauchy-Schwarz and angle | `linear_algebra.cljs`: `cauchy-margin`, `angle` | implemented |
| 21.1.2 | Subspaces and least squares | `linear_algebra.cljs`: `projection-onto-subspace`, `least-squares` | implemented |
| 21.1.3 | High-dimensional cosine / hyperplanes | `linear_algebra.cljs`: `random-cosine-magnitude`, `hyperplane-distance` | implemented |
| 21.2.1.2 | Composition | `linear_algebra.cljs`: `compose-maps` | implemented |
| 21.2.1.3 | Orthogonal maps | `linear_algebra.cljs`: `orthogonality-residual` | implemented |
| 21.2.2 | Invertibility | `linear_algebra.cljs`: `inverse-roundtrip` | implemented |
| 21.2.3 | Determinants / volume scaling | `linear_algebra.cljs`: `volume-factor` | implemented |
| 21.3.1.1 | Eigenpairs | `linear_algebra.cljs`: `eigenpair-residual` | implemented |
| 21.3.1.2 | Characteristic polynomial | `linear_algebra.cljs`: `eigenvalues-2x2` | implemented, 2x2 exact |
| 21.3.1.3 | Powers and diagonalization | `linear_algebra.cljs`: `markov-power` | implemented |
| 21.4.1.1 | Gershgorin discs | `linear_algebra.cljs`: `gershgorin-radii` | implemented, radii |
| 21.4.1.2 | Power iteration | `linear_algebra.cljs`: `power-iteration` | implemented |
| 21.4.2.3 | Transient growth | `linear_algebra.cljs`: `matrix-power-vector` | implemented |
| 21.4.2.4 | Pseudospectra/resolvent | `linear_algebra.cljs`: `pseudoresolvent-norm` | implemented |
| 21.4.2.5 | Jacobian products | `linear_algebra.cljs`: `jacobian-product-norm` | implemented |
| 21.5.1 | SVD and norms | `linear_algebra.cljs`: `svd-diagnostics` | implemented |
| 21.5.2 | Eckart-Young low rank | `linear_algebra.cljs`: `low-rank` | implemented |
| 21.5.3 | Pseudoinverse | `linear_algebra.cljs`: `pseudoinverse` | implemented |
| 21.5 advanced | Spectral normalization / full model integration | — | not implemented |

## 22 Calculus and Automatic Differentiation

| Section | Reference topic | Source file / function(s) | Status |
|---|---|---|---|
| 22.1.1.1 | Difference quotient | `calculus.cljs`: `finite-difference` | implemented |
| 22.1.2.4 | Softplus/sigmoid/logit derivatives | `calculus.cljs`: `softplus`, `softplus-derivatives` | implemented |
| 22.1.5 | Newton's method | `calculus.cljs`: `newton-scalar` | implemented |
| 22.2.1.2 | Gradient | `calculus.cljs`: `gradient-quadratic`, `logsumexp-gradient` | implemented |
| 22.2.1.3 | Directional derivative | `calculus.cljs`: `directional-derivative` | implemented |
| 22.2.3 | Hessian | `calculus.cljs`: `hessian-quadratic` | implemented |
| 22.2.3.2 | Second-order Taylor | `calculus.cljs`: `taylor2` | implemented |
| 22.3.1 | Chain rule as path sum | `calculus.cljs`: `graph-output` | implemented |
| 22.3.2.2 | Backward pass / adjoints | `calculus.cljs`: `graph-gradient`, `graph-output-and-gradient` | implemented |
| 22.4.1.1 | Jacobian | `calculus.cljs`: `jacobian-rotation` | implemented |
| 22.4.2.2 | Network Jacobian chain | `calculus.cljs`: `relu-network-output`, `relu-network-gradient` | implemented |
| 22.4.3 | Matrix VJP | `calculus.cljs`: `matrix-product-vjp` | implemented |
| 22.5.1.1 | Dual numbers | `calculus.cljs`: `dual-*` | implemented |
| 22.5.1.3 | Forward mode / JVP | `calculus.cljs`: `directional-derivative` | implemented |
| 22.6.1.1 | Riemann sums | `calculus.cljs`: `left-riemann-sum` | implemented |
| 22.6.2.3 | Gaussian integral | `calculus.cljs`: `normal-integral` | implemented |
| 22.7.2.2 | Leibniz moving-boundary rule | `calculus.cljs`: `leibniz-uniform-derivative` | implemented |
| 22.7.3.1 | Score-function estimator | `calculus.cljs`: `score-function-estimate` | implemented |
| 22.7.3.2 | Pathwise estimator | `calculus.cljs`: `pathwise-estimate` | implemented |

## 23 Optimization

| Section | Source file / function(s) | Status |
|---|---|---|
| 23.1 | `optimization.cljs`: `safe-step-bound`, `gradient-descent-step`, `momentum-step` | implemented |
| 23.2 | `optimization.cljs`: `newton-step`, `bfgs-inverse-update` | implemented |
| 23.3 | `optimization.cljs`: `convexity-gap` | implemented |
| 23.4 | `optimization.cljs`: `fixed-step-noise-floor` | implemented |
| 23.5 | `optimization.cljs`: `adam-step` | implemented |
| 23.6 | `optimization.cljs`: `project-nonnegative`, `kkt-residual` | implemented |
| 23.7 | `optimization.cljs`: `quadratic-lagrangian-residual` | implemented |
| 23.8 | `optimization.cljs`: `condition-number-diag` | implemented |
| 23.9 advanced | interior-point/operator splitting | not implemented |

## 24 Probability and Statistical Learning

| Section | Reference topic | Source file / function(s) | Status |
|---|---|---|---|
| 24.1.1.1 | From Bins to a Density | `probability.cljs`: `bin-probability-to-density` | implemented |
| 24.3 | Named distributions | `probability.cljs`: `gaussian-log-pdf`, `bernoulli-log-pmf` | implemented |
| 24.4 | Exponential family | `probability.cljs`: Beta/Gaussian likelihood patterns | partial |
| 24.5 | Statistics and confidence intervals | `probability.cljs`: `sample-moments`, `standard-error`, `confidence-interval` | implemented |
| 24.6 | Maximum likelihood / Fisher | `probability.cljs`: `gaussian-mle`, `gaussian-log-likelihood`, `bernoulli-fisher-information` | implemented |
| 24.7 | ELBO / EM | `probability.cljs`: `toy-elbo`, `mixture-em-step` | implemented |
| 24.8 | Bayesian computation / MCMC | `probability.cljs`: `metropolis-normal-step`, `bernoulli-posterior-mean` | implemented; general MCMC/VI not implemented |
| 24.9 | Concentration | `probability.cljs`: `hoeffding-tail-bound` | implemented |
| 24.10 | Uniform convergence / broad generalization bounds | — | not implemented |
| 24.11.2.1 | Maximum Likelihood and Smoothing | `probability.cljs`: `fit-bernoulli-nb` | implemented |
| 24.11.2.2 | Scores in Log Space | `probability.cljs`: `bernoulli-nb-log-scores` | implemented |
| 24.11.2.3 | Linear Decision Boundaries | `probability.cljs`: `bernoulli-nb-weights` | implemented |

## 25 Information Theory and Divergences

| Section | Source file / function(s) | Status |
|---|---|---|
| 25.1 | `information.cljs`: `entropy`, `cross-entropy`, `kl-divergence` | implemented |
| 25.2 | `information.cljs`: `perplexity` | implemented |
| 25.3 | `information.cljs`: `total-variation`, `jensen-shannon` | implemented |
| 25.4 | `information.cljs`: `wasserstein-1d` | implemented, 1D empirical case |
| 25.5 | `information.cljs`: `score-matching-1d` | implemented |
| 25.6 | `information.cljs`: `mutual-information`, `fano-bound` | implemented |
| 25.7 | `information.cljs`: `infonce-loss` | implemented |
| 25.4 advanced | High-dimensional transport solver | — | not implemented |

## 26 Dynamics, Flows, and Diffusion

| Section | Source file / function(s) | Status |
|---|---|---|
| 26.1 | `dynamics.cljs`: `solve-ivp`, `exponential-decay`, `rotation-field` | implemented |
| 26.2 | `dynamics.cljs`: `euler-step`, `rk4-step`, `stability-multiplier`, `integrate` | implemented |
| 26.3 | `dynamics.cljs`: `neural-ode-one-step-rate-gradient` | partial: one fixed RK4 step |
| 26.3.2 | `dynamics.cljs`: `linear-adjoint-rate-gradient` | implemented, exact linear special case only |
| 26.4 | `dynamics.cljs`: `euler-maruyama-step`, `ou-exact-step` | implemented |
| 26.5 | `dynamics.cljs`: `ou-variance-evolution`, `gaussian-score` | implemented |
| 26.7.2 | `dynamics.cljs`: `flow-matching-loss` | implemented, straight-transport identity |
| 26.6 / 26.7 full | Trained score/diffusion/flow systems | — | not implemented |
| 26.7.3 | General optimal transport | — | not implemented |

## Remaining concrete gaps

The manifest intentionally exposes missing work. The largest exact reference
gaps are:

- 24.10 uniform convergence / post-selection generalization experiments
- 24.11.3–24.11.4 full calibration/bootstrap/reliability workflow
- 25.4 high-dimensional transport and 25.5 unnormalized model training
- 26.3.2 general continuous-adjoint solver
- 26.6–26.7 trained score/diffusion/flow systems

These are not marked implemented by reducing them to a toy formula.
