import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { build } from 'esbuild';
import { Miniflare } from 'miniflare';
import { buildDeployment } from '../scripts/build-component.mjs';
import { root } from '../../scripts/build.mjs';

let miniflare;

test.before(async () => {
  await buildDeployment();
  const workerPath = join(root, 'deploy/src/worker.mjs');
  const bundled = await build({
    entryPoints: [workerPath],
    bundle: true,
    external: ['*.wasm'],
    format: 'esm',
    write: false,
    platform: 'neutral',
    target: 'es2022',
  });
  const wasm = await readFile(join(root, 'deploy/dist/kernel.wasm'));
  miniflare = new Miniflare({
    modules: [
      { type: 'ESModule', path: 'worker.mjs', contents: bundled.outputFiles[0].text },
      { type: 'CompiledWasm', path: 'kernel.wasm', contents: wasm },
    ],
    compatibilityDate: '2025-01-01',
  });
  await miniflare.ready;
});

test.after(async () => {
  await miniflare?.dispose();
});

test('Miniflare runs the Kiso AS worker in the Cloudflare runtime', async () => {
  const response = await miniflare.dispatchFetch('http://jane-street.test/v1/health');
  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), {
    status: 'ok',
    component: 'jane-street-puzzles',
    version: '0.1.0',
  });
});

test('Miniflare executes real ClojureScript connectivity validation in Wasm', async () => {
  const connected = await miniflare.dispatchFetch('http://jane-street.test/v1/validate-grid', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ size: 3, grid: [1, 1, 0, 0, 1, 0, 0, 1, 1] }),
  });
  assert.equal(connected.status, 200);
  assert.deepEqual(await connected.json(), {
    version: '0.1.0',
    size: 3,
    connected: true,
  });
  const disconnected = await miniflare.dispatchFetch('http://jane-street.test/v1/validate-grid', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ size: 3, grid: [1, 0, 0, 0, 0, 0, 0, 0, 1] }),
  });
  assert.equal(disconnected.status, 200);
  assert.equal((await disconnected.json()).connected, false);
});

test('Worker rejects invalid methods, payload sizes and unknown routes', async () => {
  const wrongMethod = await miniflare.dispatchFetch('http://jane-street.test/v1/validate-grid');
  assert.equal(wrongMethod.status, 405);
  assert.deepEqual(await wrongMethod.json(), { code: 'method-not-allowed' });
  const wrongLength = await miniflare.dispatchFetch('http://jane-street.test/v1/validate-grid', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ size: 3, grid: [1] }),
  });
  assert.equal(wrongLength.status, 400);
  assert.deepEqual(await wrongLength.json(), { code: 'grid-length-mismatch' });
  const wrongType = await miniflare.dispatchFetch('http://jane-street.test/v1/validate-grid', {
    method: 'POST',
    body: JSON.stringify({ size: 1, grid: [1] }),
  });
  assert.equal(wrongType.status, 415);
  assert.deepEqual(await wrongType.json(), { code: 'content-type-must-be-json' });
  const malformed = await miniflare.dispatchFetch('http://jane-street.test/v1/validate-grid', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: '{"size":1,',
  });
  assert.equal(malformed.status, 400);
  assert.deepEqual(await malformed.json(), { code: 'invalid-json' });
  const oversized = await miniflare.dispatchFetch('http://jane-street.test/v1/validate-grid', {
    method: 'POST',
    body: '{"pad":"' + 'x'.repeat(16385) + '"}',
  });
  assert.equal(oversized.status, 413);
  assert.deepEqual(await oversized.json(), { code: 'payload-too-large' });
  const missing = await miniflare.dispatchFetch('http://jane-street.test/unknown');
  assert.equal(missing.status, 404);
});

test('concurrent requests use isolated Kiso Wasm instances', async () => {
  const responses = await Promise.all(Array.from({ length: 12 }, (_, index) =>
    miniflare.dispatchFetch('http://jane-street.test/v1/validate-grid', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ size: 2, grid: index % 2 ? [1, 0, 0, 1] : [1, 1, 1, 1] }),
    })));
  const bodies = await Promise.all(responses.map((response) => response.json()));
  assert.deepEqual(bodies.map((body) => body.connected),
    Array.from({ length: 12 }, (_, index) => index % 2 === 0));
});

test('build writes pinned source, WIT, core and component hashes', async () => {
  const manifest = JSON.parse(await readFile(join(root, 'deploy/dist/manifest.json'), 'utf8'));
  assert.equal(manifest.componentModel, true);
  assert.equal(manifest.stripped, true);
  for (const key of ['sourceSha256', 'witSha256', 'coreWasmSha256', 'componentSha256']) {
    assert.match(manifest[key], /^[a-f0-9]{64}$/);
  }
  assert.ok(manifest.componentBytes > 0);
  const component = await readFile(join(root, 'deploy/dist/kernel.component.wasm'));
  assert.deepEqual([...component.subarray(0, 8)], [0, 97, 115, 109, 13, 0, 1, 0]);
});
