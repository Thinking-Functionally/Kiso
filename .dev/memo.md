# Kiso Development Memo

Session handover document. Read at session start.

## Current State

- **All 25 phases + I7 + I8 complete**. ~1500 vitest + 14 Playwright E2E, types clean.
- Var coverage: 330/330 (100%). Build: kiso ~141KB, su ~17KB. npm publish dry-run verified.
- Showcase: `showcase/`. Docs: numbered guide (001-011), unified API ref.

## Current Task

DONE (D119): shared `stats.panel` provides sorted entity/time groups, balance and
duplicate checks, within demeaning, and first differences in original row order.
Next: implement generic AR(p) regression on the shared time-series/formula layer.

Previous (D87): Conditional-let destructuring and `for`/`doseq` macro hygiene are fixed on JS and AS. Macro
core references cannot be captured by same-named user locals, and AS lowering respects analyzed local/global
resolution. Full Kiso/su tests, typecheck, and build pass.

## Task Queue

1. npm publish (requires npm login to @clojurewasm org)
2. GitHub Pages deploy (CI workflow in showcase)
