import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { test } from 'node:test';
import { compile } from '@thinking-functionally/kiso/compiler';

async function loadModule(name) {
  const directory = await mkdtemp(fileURLToPath(new URL('../.monitor-test-', import.meta.url)));
  const source = await readFile(new URL(`../src/${name}.cljs`, import.meta.url), 'utf8');
  const file = join(directory, `${name}.mjs`);
  await writeFile(file, compile(source, { filename: `scalp-watch/${name}.cljs` }).code);
  try {
    return await import(`${pathToFileURL(file).href}?${Date.now()}`);
  } finally {
    setTimeout(() => rm(directory, { recursive: true, force: true }), 0);
  }
}

const monitor = await loadModule('monitor');
const position = {
  time: '09:31',
  price: 102.14,
  reason: 'close',
  r: 0.2,
  pct: 0.2,
  signal: { symbol: '2330.TW', side: 'long', minute: 570, price: 102.14 },
};

function transition(overrides = {}) {
  return JSON.parse(monitor.transition_json(JSON.stringify({
    state: {},
    day: '2026-11-19',
    analyses: [{ positions: [position] }],
    channels: ['ntfy', 'telegram'],
    'now-minute': 571,
    'max-signal-age': 5,
    ...overrides,
  })));
}

test('new monitor signals target every configured channel', () => {
  const result = transition();
  assert.equal(result.notifications[0].channels.join(','), 'ntfy,telegram');
  assert.equal(result.state.attempts['2330.TW/long/570'], 1);
});

test('stale signals are marked sent without notification', () => {
  const result = transition({ 'now-minute': 590 });
  assert.equal(result.notifications.length, 0);
  assert.equal(result.state.sent['2330.TW/long/570'], true);
  assert.equal(result['ignored-stale'], 1);
});

test('failed channels alone are retried and third failure is abandoned', () => {
  let state = transition().state;
  state = JSON.parse(monitor.apply_results_json(JSON.stringify({
    state,
    results: [{ key: '2330.TW/long/570', failed: ['telegram'] }],
  })));
  let retry = transition({ state, 'now-minute': 572 });
  assert.deepEqual(retry.notifications[0].channels, ['telegram']);
  retry = transition({ state: retry.state, 'now-minute': 573 });
  retry = transition({ state: retry.state, 'now-minute': 574 });
  assert.equal(retry.notifications.length, 0);
  assert.equal(retry.state.sent['2330.TW/long/570'], true);
  assert.equal(retry['ignored-abandoned'], 1);
});

test('day changes reset sent, attempts and pending state', () => {
  const old = transition().state;
  old.sent.old = true;
  const result = transition({ state: old, day: '2026-11-20' });
  assert.equal(result.state.day, '2026-11-20');
  assert.equal(result.state.sent.old, undefined);
});

test('market lifecycle matches pre-open, no-data, and close behavior', () => {
  const phase = (input) => JSON.parse(monitor.market_phase_json(JSON.stringify({
    'market-open': 540,
    'market-close': 810,
    weekend: false,
    got: true,
    'now-minute': 540,
    ...input,
  }))).phase;
  assert.equal(phase({ 'now-minute': 538 }), 'waiting-open');
  assert.equal(phase({ 'now-minute': 539 }), 'pre-open');
  assert.equal(phase({ 'now-minute': 570, got: false }), 'no-data');
  assert.equal(phase({ 'now-minute': 815 }), 'closed');
  assert.equal(phase({ weekend: true, 'now-minute': 600 }), 'closed');
});
