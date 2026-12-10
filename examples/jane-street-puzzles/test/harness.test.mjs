import assert from 'node:assert/strict';
import test from 'node:test';
import { readdir, readFile, writeFile, unlink } from 'node:fs/promises';
import { join } from 'node:path';
import { compile } from '@thinking-functionally/kiso/compiler';
import { root, implementationDigest } from '../scripts/build.mjs';
import { inventory, referenceSnapshot } from '../scripts/inventory.mjs';
import { isTransientSolverCrash, runModule } from '../scripts/runner.mjs';

test('inventory distinguishes 78 puzzles, two empty placeholders and one tool', async () => {
  const entries = await inventory();
  assert.equal(entries.length, 81);
  assert.equal(entries.filter((entry) => entry.kind === 'puzzle').length, 78);
  assert.equal(entries.filter((entry) => entry.kind === 'empty-placeholder').length, 2);
  assert.equal(entries.filter((entry) => entry.kind === 'tool').length, 1);
  for (const entry of entries) {
    assert.match(entry.sha256, /^[a-f0-9]{64}$/);
    if (entry.kind !== 'empty-placeholder') {
      assert.equal(entry.coverage, 'module-present', `${entry.id} must have a real ClojureScript port.`);
      assert.ok(entry.module.endsWith('.cljs'));
    }
  }
  assert.ok((await readdir(join(root, 'src/puzzles'))).every((name) => name.endsWith('.cljs')));
});

test('all frozen reference files are unchanged, including dictionaries and puzzle input data', async () => {
  const baseline = JSON.parse(await readFile(join(root, 'docs/reference-manifest.json'), 'utf8'));
  assert.equal(Object.keys(baseline).length, 93);
  assert.deepEqual(await referenceSnapshot(), baseline);
});

test('execution evidence digest includes transcribed data as well as ClojureScript', async () => {
  const path = join(root, 'data/harness_digest_fixture.json');
  const before = await implementationDigest();
  let created = false;
  try {
    await writeFile(path, '{"input":1}\n', { flag: 'wx' });
    created = true;
    const first = await implementationDigest();
    assert.notEqual(first, before);
    await writeFile(path, '{"input":2}\n');
    assert.notEqual(await implementationDigest(), first);
  } finally {
    if (created) await unlink(path);
  }
  assert.equal(await implementationDigest(), before);
});

test('worker reports module errors, invalid result shapes and hard timeouts explicitly', async () => {
  const path = join(root, 'dist/puzzles/harness_fixture.js');
  try {
    const missing = await runModule('missing_puzzle_fixture', 3000);
    assert.equal(missing.status, 'error');
    assert.match(missing.error, /Cannot find module/);
    await writeFile(path, compile('(defn solve [] {:answer 1})').code);
    const invalid = await runModule('harness_fixture', 3000);
    assert.equal(invalid.status, 'error');
    assert.match(invalid.error, /explicit status/);
    await writeFile(path, compile('(defn solve [] (loop [] (recur)))').code);
    const timeout = await runModule('harness_fixture', 150);
    assert.equal(timeout.status, 'timeout');
    assert.match(timeout.error, /150 ms/);
  } finally {
    await unlink(path);
  }
});

test('only known native solver crashes are recoverable', () => {
  assert.equal(isTransientSolverCrash({
    status: 'error',
    diagnostics: 'Aborted(Runtime error: The application has corrupted its heap memory area)',
  }), true);
  assert.equal(isTransientSolverCrash({
    status: 'unknown',
    error: 'Solver returned unknown: Sort mismatch at argument #1 supplied sort is null',
  }), true);
  assert.equal(isTransientSolverCrash({
    status: 'unknown',
    error: 'Solver returned unknown: unreachable',
  }), true);
  assert.equal(isTransientSolverCrash({
    status: 'error',
    diagnostics: 'RuntimeError: memory access out of bounds',
  }), true);
  assert.equal(isTransientSolverCrash({
    status: 'unknown',
    diagnostics: 'ASSERTION VIOLATION\nUNEXPECTED CODE WAS REACHED',
  }), true);
  assert.equal(isTransientSolverCrash({
    status: 'error',
    diagnostics: 'ASSERTION VIOLATION\nUNEXPECTED CODE WAS REACHED',
  }), true);
  assert.equal(isTransientSolverCrash({ status: 'error', diagnostics: 'TypeError: x is undefined' }), false);
  assert.equal(isTransientSolverCrash({ status: 'timeout', diagnostics: 'corrupted its heap memory' }), false);
  assert.equal(isTransientSolverCrash({ status: 'unknown', diagnostics: 'no reason given' }), false);
});

test('core.async batch scheduler is bounded, failure-tolerant and order-stable', async () => {
  const { runBounded } = await import('../scripts/batch.mjs');
  const active = { value: 0, maximum: 0 };
  const input = [
    { id: 'slow', delay: 35 },
    { id: 'failure', delay: 5, fail: true },
    { id: 'medium', delay: 20 },
    { id: 'fast', delay: 1 },
  ];
  const completed = [];
  const started = [];
  const results = await runBounded(input, 2, async (entry) => {
    active.value++;
    active.maximum = Math.max(active.maximum, active.value);
    try {
      await new Promise((resolve) => setTimeout(resolve, entry.delay));
      if (entry.fail) throw new Error('expected');
      return { id: entry.id, status: 'solved' };
    } finally {
      active.value--;
    }
  }, (result) => completed.push(result), (entry) => started.push(entry.id));
  assert.deepEqual(results.map((result) => result.status), ['solved', 'error', 'solved', 'solved']);
  assert.deepEqual(results.map((result) => result.id ?? null), ['slow', null, 'medium', 'fast']);
  assert.match(results[1].error, /expected/);
  assert.equal(active.maximum, 2);
  assert.equal(completed.length, 4);
  assert.deepEqual(new Set(started), new Set(input.map((entry) => entry.id)));
  assert.notDeepEqual(completed.map((result) => result.status), results.map((result) => result.status));
});
