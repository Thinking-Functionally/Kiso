import test from 'node:test';
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
import { HORIZONS } from './data.mjs';

const read = async name => JSON.parse(await readFile(new URL(`../research-results/${name}`, import.meta.url), 'utf8'));
const forecast = await read('forecast.json'), analysis = await read('analysis.json'), dataset = await read('dataset.json');

test('persisted forecast covers every horizon with consistent source provenance', () => {
  assert.equal(forecast.formatVersion, 2);
  assert.deepEqual(forecast.horizons.map(h => [h.label, h.minutes]), HORIZONS);
  assert.ok(forecast.horizons.every(h => h.status === 'ok'));
  const files = forecast.dataset.files;
  assert.equal(files.length, 605);
  assert.equal(forecast.dataset.snapshots, files.reduce((n, f) => n + f.snapshots, 0));
  assert.deepEqual(dataset.dataset.files.map(f => f.sha256), files.map(f => f.sha256));
  for (const f of files) assert.match(f.sha256, /^[0-9a-f]{64}$/);
});

test('holdout metrics conserve observations and stay inside valid ranges', () => {
  for (const h of forecast.horizons) {
    assert.ok(Date.parse(h.holdout.start) > Date.parse(forecast.dataset.start));
    for (const [name, v] of Object.entries(h.holdoutVariants)) {
      assert.equal(v.n, h.holdout.testN, name);
      assert.equal(v.confusion.flat().reduce((n, x) => n + x, 0), v.n);
      for (const key of ['accuracy', 'ece']) assert.ok(v[key] >= 0 && v[key] <= 1);
      assert.ok(v.brier >= 0 && v.brier <= 2);
      assert.ok(v.logLoss >= 0 && v.maeBps >= 0);
    }
    for (const u of Object.values(h.holdoutUncertainty)) {
      assert.ok(u.directionAccuracy.low <= u.directionAccuracy.estimate && u.directionAccuracy.estimate <= u.directionAccuracy.high);
    }
  }
});

test('analysis matches the forecast and ledger sizes', () => {
  assert.deepEqual(analysis.horizons.map(h => h.label), forecast.horizons.map(h => h.label));
  for (const [i, h] of analysis.horizons.entries()) {
    assert.equal(h.n, forecast.horizons[i].holdout.testN);
    assert.equal(h.reliabilityCombined.reduce((n, b) => n + b.n, 0), 3 * h.n);
  }
});

test('CLI refuses output paths outside the authorized example before touching data', () => {
  const result = spawnSync(process.execPath, [
    new URL('./run.mjs', import.meta.url).pathname,
    '--data', '/does-not-exist',
    '--out', new URL('../../outside-output.json', import.meta.url).pathname,
  ], { encoding: 'utf8' });
  assert.notEqual(result.status, 0);
  assert.match(result.stderr, /Outputs must be files inside examples\/figgie/);
});
