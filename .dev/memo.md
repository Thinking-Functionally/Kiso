# Kiso Development Memo

Session handover document. Read at session start.

## Current State

- **All 25 phases + I7 + I8 complete**. ~1500 vitest + 14 Playwright E2E, types clean.
- Var coverage: 330/330 (100%). Build: kiso ~141KB, su ~17KB. npm publish dry-run verified.
- Showcase: `showcase/`. Docs: numbered guide (001-011), unified API ref.

## Current Task

DONE (D80): The unreleased AssemblyScript fork is identified as `0.1.3-dev.0`, distinct from published
`0.1.2`. Package metadata, the API/CLI version constant, and su's workspace dependency stay aligned. Before
publishing, change the version from the `-dev.0` prerelease to the intended stable release version.

## Task Queue

1. npm publish (requires npm login to @clojurewasm org)
2. GitHub Pages deploy (CI workflow in showcase)
