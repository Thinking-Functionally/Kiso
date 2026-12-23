# Kiso Development Memo

Session handover document. Read at session start.

## Current State

- **All 25 phases + I7 + I8 complete**. ~1500 vitest + 14 Playwright E2E, types clean.
- Var coverage: 330/330 (100%). Build: kiso ~141KB, su ~17KB. npm publish dry-run verified.
- Showcase: `showcase/`. Docs: numbered guide (001-011), unified API ref.

## Current Task

DONE (D114): `stats-econometrics` provides R-checked HC0/HC1, Newey-West, and
one-way CR1 clustered covariance.
Next: design the first financial-econometrics module around returns/factors and
the covariance primitives, after agreeing its package scope.

Previous (D87): Conditional-let destructuring and `for`/`doseq` macro hygiene are fixed on JS and AS. Macro
core references cannot be captured by same-named user locals, and AS lowering respects analyzed local/global
resolution. Full Kiso/su tests, typecheck, and build pass.

## Task Queue

1. npm publish (requires npm login to @clojurewasm org)
2. GitHub Pages deploy (CI workflow in showcase)
