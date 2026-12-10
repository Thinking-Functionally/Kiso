# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/),
and this project adheres to [Semantic Versioning](https://semver.org/).

## [0.1.3] - 2026-12-10

### Added

- AssemblyScript backend with CLI, Node/serverless workers, host APIs, and differential JS/AS test coverage
- Wasm FFI through `defwasm`, including scalar, typed-array, EDN, error, and memory-management support
- su hiccup rendering of lazy sequences, Kiso lists, and nested sequences
- `add-watch` / `remove-watch` support on both JavaScript and AssemblyScript backends
- Custom hierarchies, `type`, and extended runtime parity for the AssemblyScript backend

### Fixed

- Published 0.1.2 only applied the first key/value pair in multi-pair `assoc` calls
- Duplicate `_` function parameters generated invalid ESM JavaScript
- `vector` and `keyword` were missing from runtime imports when used as first-class values
- `clj_to_js` now converts lazy sequences recursively
- String sequences and several JavaScript/AssemblyScript semantic divergences

### Changed

- Packages and repository references moved from the closed `@clojurewasm/*` project to `@thinking-functionally/kiso` and `@thinking-functionally/su`
- Local releases of the feature branch are explicitly versioned; package metadata and the API/CLI version stay in sync
- Benchmark generated output directories are ignored and no longer tracked

## [0.1.1] - 2026-03-04

### Fixed

- **defc**: `:atom` prop annotation ignored when options map has `:style` but no `:props` key — Props Channeling was broken for `[{:keys [x]} :atom]` syntax with `{:style [...]}` option
- npm package READMEs now included (were missing in 0.1.0)
- CI: E2E tests for examples now install dependencies from npm registry

## [0.1.0] - 2026-03-04

Initial public release.

### @thinking-functionally/kiso

- ClojureScript-to-JavaScript compiler with reader, analyzer, and codegen
- 330 ClojureScript vars/functions supported (100% of target coverage)
- Persistent data structures: vector, hash-map, sorted-map, hash-set, sorted-set, list
- Transient collections, lazy sequences, protocols, multimethods
- Vite plugin with HMR and source maps
- CLI: `npx kiso compile src/ --out-dir dist/`
- Unified `CompileError` with phase (read/analyze/codegen) and source location
- Tree-shakeable runtime (~134 KB full, ~20-40 KB typical)

### @thinking-functionally/su

- `defc` — define Custom Elements with Shadow DOM
- `defstyle` — scoped CSS with Garden-like DSL
- Fine-grained reactivity: atoms, `effect`, `computed`
- Context API: `provide` / `use-context` (crosses Shadow DOM)
- Props Channeling: pass atoms directly to child components
- Lifecycle: `on-mount`, `on-unmount`
- HMR support via `hot-replace`
- DevTools: `enable-trace` for atom state logging
- ~17 KB package size

[0.1.3]: https://github.com/Thinking-Functionally/Kiso/releases/tag/v0.1.3
[0.1.1]: https://github.com/Thinking-Functionally/Kiso/releases/tag/v0.1.1
[0.1.0]: https://github.com/Thinking-Functionally/Kiso/releases/tag/v0.1.0
