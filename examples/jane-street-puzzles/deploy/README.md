# Miniflare AS/Wasm deployment sample

This directory is a **server-side deployment sample**, not a claim that all 78
problems now run inside one Cloudflare Worker.

## What is deployed

- `src/kernel.cljs` is compiled by Kiso's AssemblyScript backend.
- `src/worker.mjs` adds a 16 KiB body limit, JSON/content-type validation and
  stable error responses.
- The `kiso_handle` worker validates the connectivity of finite grids.
- `wit/kernel.wit` exposes a scalar checksum through the WebAssembly Component
  Model.
- `kernel.component.wasm` is produced from the Kiso core module with local ABI
  adapters. `wasm-tools strip` removes custom sections before the final
  artifacts are hashed and validated.
- `tests/miniflare.test.mjs` runs the core worker in actual `workerd` through
  Miniflare, with concurrent isolated Wasm instances.

The core Kiso worker and the component artifact are deliberately separate:
Cloudflare-compatible Kiso hosting currently uses the compiled core module,
while the component proves a WIT/canonical-ABI packaging path. The component
does not turn arbitrary Clojure values or Z3 JavaScript objects into WIT types.

## Build and test

Requirements: Node.js and `wasm-tools` on `PATH`.

```sh
npm run deploy:build
npm run deploy:test
```

All outputs go to ignored `deploy/dist/`. `manifest.json` pins source, WIT,
core-Wasm and component SHA256 digests. Rebuild failures are fatal; generated
artifacts are not accepted as source changes.

## API

### `GET /v1/health`

Returns the fixed schema:

```json
{"status":"ok","component":"jane-street-puzzles","version":"0.1.0"}
```

### `POST /v1/validate-grid`

Body:

```json
{"size":3,"grid":[1,1,0,0,1,0,0,1,1]}
```

Constraints:

- `size`: integer from 1 through 16;
- `grid`: an array of exactly `size * size` numeric cells;
- a positive cell is occupied;
- the orthogonal occupied-cell graph is checked for connectivity.

Stable client errors include `invalid-json`, `content-type-must-be-json`,
`payload-too-large`, invalid schema codes, `method-not-allowed` and
`not-found`. No raw stack traces or module internals are returned.

## Hooks 10 and long solver jobs

Hooks 10 uses npm-loaded Z3 JavaScript objects and can take around 40–50
seconds. It is intentionally **not** embedded in this first AS Worker:

```text
Public Worker
  -> auth/limits/job contract
  -> Queue or Durable Object
  -> isolated solver service
```

The next production integration must preserve a real Z3 solve. A fixture,
captured board or hard-coded answer must never satisfy the job lifecycle.
Native Z3 WASM assertion crashes are isolated in fresh processes and may be
retried up to three times during full validation; the final successful run
records `attempts` and total elapsed time. Ordinary unknowns, timeouts and
unsatisfiable models are never rewritten as successes.
Whether the long solver runs in a Worker, Queue/DO flow or a separate
Container must be decided using Cloudflare staging limits, not Miniflare
alone.

## Security boundary and IP

- The client only receives the public API schema, not the server component.
- The release component contains no source map or DWARF sections.
- WIT is a public type/capability contract, not an obfuscation mechanism.
- `kernel.wasm` and component imports are limited to local host adapters.
- Every request gets a fresh Kiso module instance through the existing host
  worker implementation.
- Production must add authentication, origin policy, rate limits, opaque job
  IDs, log redaction and an allowlist of WIT/component imports.

Cloudflare account controls for production:

1. use a dedicated staging account/project before production;
2. use MFA plus a passkey for human operators;
3. deploy from OIDC with a least-privilege, single-account token;
4. never commit API tokens, Worker state, R2 contents or Miniflare persistence;
5. separate development/staging/production secrets and bindings;
6. enable audit logs and retain deployment manifests;
7. rotate or revoke tokens after personnel/environment changes;
8. verify the signed component SHA256 and ABI version at deployment time.

## Production gate

Before production deployment, all of the following are required:

- all Miniflare tests pass in workerd;
- the complete 78-puzzle JavaScript baseline still passes;
- the long solver produces the same Hooks 10 answer through the real service;
- remote Cloudflare staging verifies actual CPU, wall-time and memory limits;
- timeout, retry, cancellation and duplicate-job behavior are tested;
- auth, rate limits, secret injection and rollback are exercised;
- no client-downloadable Wasm/source artifact exists;
- the component import/export allowlist is reviewed;
- source, WIT, artifact and deployment manifest hashes are pinned.

Wasm raises reverse-engineering cost, but it is not encryption. If the complete
binary must never be exposed, host the component server-side and distribute
only the API client.
