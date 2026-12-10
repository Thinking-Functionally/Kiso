# Kiso Development Memo

Session handover document. Read at session start.

## Current State

- **All 25 phases + I7 + I8 complete**. ~1500 vitest + 14 Playwright E2E, types clean.
- Var coverage: 330/330 (100%). Build: kiso ~141KB, su ~17KB. npm publish dry-run verified.
- Showcase: `showcase/`. Docs: numbered guide (001-011), unified API ref.

## Current Task

DONE (D82): Kiso and su 0.1.3 release metadata and `.github/workflows/publish.yml` are ready. GitHub
Actions publishes `v*` tags through npm OIDC; both npm packages must first trust this exact workflow.

## Task Queue

1. npm publish (requires npm login to @clojurewasm org)
2. GitHub Pages deploy (CI workflow in showcase)
