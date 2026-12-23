# Kiso Development Memo

Session handover document. Read at session start.

## Current State

- **All 25 phases + I7 + I8 complete**. ~1500 vitest + 14 Playwright E2E, types clean.
- Var coverage: 330/330 (100%). Build: kiso ~141KB, su ~17KB. npm publish dry-run verified.
- Showcase: `showcase/`. Docs: numbered guide (001-011), unified API ref.

## Current Task

DONE (D116): the reusable JAX wrapper is now `@thinking-functionally/jax-cljs`,
and `@thinking-functionally/stats-jax` provides the first CPU-equivalent dense
Float64 log-return backend. Existing JAX examples keep all 203 tests green.
Next: only add JAX kernels after benchmarked crossover evidence (matrix,
autodiff/optimization, batched simulation, ML/DL).

Previous (D87): Conditional-let destructuring and `for`/`doseq` macro hygiene are fixed on JS and AS. Macro
core references cannot be captured by same-named user locals, and AS lowering respects analyzed local/global
resolution. Full Kiso/su tests, typecheck, and build pass.

## Task Queue

1. npm publish (requires npm login to @clojurewasm org)
2. GitHub Pages deploy (CI workflow in showcase)
