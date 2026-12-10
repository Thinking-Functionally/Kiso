# Kiso Development Memo

Session handover document. Read at session start.

## Current State

- **All 25 phases + I7 + I8 complete**. ~1500 vitest + 14 Playwright E2E, types clean.
- Var coverage: 330/330 (100%). Build: kiso ~141KB, su ~17KB. npm publish dry-run verified.
- Showcase: `showcase/`. Docs: numbered guide (001-011), unified API ref.

## Current Task

DONE (D84): This fork is fully renamed to `@thinking-functionally/kiso` and
`@thinking-functionally/su` at 0.1.3. Compiler imports, su, tracked consumers, docs, and OIDC publishing use
the new scope. Tracked local consumers link workspace packages with `file:` dependencies.

## Task Queue

1. npm publish (requires npm login to @clojurewasm org)
2. GitHub Pages deploy (CI workflow in showcase)
