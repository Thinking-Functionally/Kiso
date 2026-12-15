# Kiso Development Memo

Session handover document. Read at session start.

## Current State

- **All 25 phases + I7 + I8 complete**. ~1500 vitest + 14 Playwright E2E, types clean.
- Var coverage: 330/330 (100%). Build: kiso ~141KB, su ~17KB. npm publish dry-run verified.
- Showcase: `showcase/`. Docs: numbered guide (001-011), unified API ref.

## Current Task

DONE (D85): This fork uses AssemblyScript 0.28.21 (`^0.28.21` in Kiso dev/peer dependencies) and all
tracked consumer lockfiles are aligned. AS smoke coverage (290 tests), the full Kiso/su suite, typecheck,
and build all pass.

## Task Queue

1. npm publish (requires npm login to @clojurewasm org)
2. GitHub Pages deploy (CI workflow in showcase)
