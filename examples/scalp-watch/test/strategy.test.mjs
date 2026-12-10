import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { test } from 'node:test';
import { compile } from '@thinking-functionally/kiso/compiler';

async function loadStrategy() {
  const directory = await mkdtemp(fileURLToPath(new URL('../.strategy-test-', import.meta.url)));
  const source = await readFile(new URL('../src/strategy.cljs', import.meta.url), 'utf8');
  await writeFile(join(directory, 'strategy.mjs'), compile(source, { filename: 'scalp-watch/strategy.cljs' }).code);
  try {
    return await import(`${pathToFileURL(join(directory, 'strategy.mjs')).href}?${Date.now()}`);
  } finally {
    setTimeout(() => rm(directory, { recursive: true, force: true }), 0);
  }
}

const strategy = await loadStrategy();

test('post-market bars never change the session close', () => {
  const session = bars().map((bar, index) => ({ ...bar, minute: 570 + index }));
  session.unshift({ ...session[0], minute: 569, close: 1, high: 1, low: 1 });
  session.push({ ...session.at(-1), minute: 990, close: 999, high: 999, low: 999 });
  const result = JSON.parse(strategy.analyze_json(JSON.stringify({
    symbol: 'AAPL.US',
    bars: session,
    options: { symbol: 'AAPL.US', 'market-open': 570 },
  })));
  assert.equal(result.latest.minute, session.at(-2).minute);
  assert.notEqual(result.latest.close, 999);
  assert.notEqual(result.range.orl, 1);
});

test('stop multiplier scales fixed risk before computing target R', () => {
  const session = bars().map((bar, index) => ({ ...bar, minute: 570 + index }));
  const base = JSON.parse(strategy.analyze_json(JSON.stringify({
    bars: session,
    options: { symbol: 'AAPL.US', 'stop-r': 1, 'target-r': 2 },
  }))).signals[0];
  const wider = JSON.parse(strategy.analyze_json(JSON.stringify({
    bars: session,
    options: { symbol: 'AAPL.US', 'stop-r': 1.25, 'target-r': 2.5 },
  }))).signals[0];
  assert.ok(Math.abs(wider.risk - (base.risk * 1.25)) < 1e-9);
  assert.ok(wider.target > base.target);
});

test('live provisional close is open until the trading day ends', () => {
  const state = (position, datasetDay, marketDay, marketMinute) =>
    JSON.parse(strategy.position_state_json(JSON.stringify({
      position, 'dataset-day': datasetDay, 'market-day': marketDay, 'market-minute': marketMinute,
    })));
  assert.equal(state({ reason: 'close' }, '2026-11-23', '2026-11-23', 945), 'open');
  assert.equal(state({ reason: 'close' }, '2026-11-23', '2026-11-23', 960), 'close');
  assert.equal(state({ reason: 'close' }, '2026-11-20', '2026-11-23', 945), 'close');
  assert.equal(state({ reason: 'target' }, '2026-11-23', '2026-11-23', 945), 'target');
});

function bars({ closeAfter = 106, volume = 400 } = {}) {
  const out = [];
  for (let i = 0; i < 17; i += 1) {
    const minute = 540 + i;
    const close = i < 15 ? 100 + (i % 3) : closeAfter;
    out.push({
      time: `2026-01-05T${String(9 + Math.floor(minute / 60)).padStart(2, '0')}:${String(minute % 60).padStart(2, '0')}:00`,
      minute,
      open: close,
      high: close + 1,
      low: close - 1,
      close,
      volume: i < 15 ? 100 : volume,
    });
  }
  return out;
}

test('detects a volume-confirmed long breakout after a complete opening range', () => {
  const result = JSON.parse(strategy.analyze_json(JSON.stringify({
    options: { symbol: 'DEMO', market_open: 540, 'open-mins': 15, 'vol-factor': 1.5, 'target-r': 2 },
    bars: bars(),
  })));
  assert.equal(result.ok, true);
  assert.equal(result.signals.length, 1);
  assert.equal(result.signals[0].side, 'long');
  assert.equal(result.signals[0].orh, 103);
  assert.equal(result.signals[0].orl, 99);
});

test('does not signal from an incomplete opening range', () => {
  const result = JSON.parse(strategy.analyze_json(JSON.stringify({ bars: bars().slice(0, 14), options: { symbol: 'DEMO' } })));
  assert.deepEqual(result.signals, []);
  assert.equal(result.range, null);
});

test('conservatively counts stop first when one bar touches both exits', () => {
  const input = bars({ closeAfter: 106, volume: 500 });
  input.push({ time: '2026-01-05T09:17:00', minute: 557, open: 106, high: 120, low: 90, close: 106, volume: 50 });
  const result = JSON.parse(strategy.analyze_json(JSON.stringify({ options: { symbol: 'DEMO' }, bars: input })));
  assert.equal(result.positions[0].reason, 'stop');
  assert.equal(result.positions[0].r, -1);
});

test('rejects malformed OHLCV instead of returning a plausible result', () => {
  const input = bars();
  input[3].low = 500;
  const result = JSON.parse(strategy.analyze_json(JSON.stringify({ bars: input })));
  assert.deepEqual(result, { ok: false, error: 'invalid-bar-data' });
});

test('backtest reports aggregate R and closes all open positions', () => {
  const result = JSON.parse(strategy.backtest_json(JSON.stringify({
    options: { symbol: 'DEMO' },
    days: [{ symbol: 'DEMO', bars: bars() }],
  })));
  assert.equal(result.ok, true);
  assert.equal(result.days, 1);
  assert.equal(result.signals, 1);
  assert.equal(result.positions[0].reason, 'close');
});

function parseReference(name) {
  const fs = requireReferenceFs();
  return fs.readFileSync(new URL(`../docs/reference/OpenBell/data/${name}.csv`, import.meta.url), 'utf8')
    .replace(/^\uFEFF/, '')
    .trim()
    .split(/\r?\n/)
    .slice(1)
    .map((line) => {
      const [time, open, high, low, close, volume] = line.split(',');
      const clock = time.slice(11, 16);
      return {
        time: clock,
        minute: Number(clock.slice(0, 2)) * 60 + Number(clock.slice(3, 5)),
        open: Number(open),
        high: Number(high),
        low: Number(low),
        close: Number(close),
        volume: Number(volume),
      };
    });
}

function requireReferenceFs() {
  return globalThis.__referenceFs ??= (() => {
    const id = 'node:fs';
    return { readFileSync: process.getBuiltinModule(id).readFileSync };
  })();
}

test('reference fixtures reproduce OpenBell sample long and short signals', () => {
  const long = JSON.parse(strategy.analyze_json(JSON.stringify({
    bars: parseReference('2330.TW'),
    options: { symbol: '2330.TW', 'vol-factor': 1.5 },
  })));
  const short = JSON.parse(strategy.analyze_json(JSON.stringify({
    bars: parseReference('2317.TW'),
    options: { symbol: '2317.TW', 'vol-factor': 1.5 },
  })));
  assert.deepEqual(
    long.signals.map((signal) => [signal.side, signal.time, Number(signal.price.toFixed(2))]),
    [['long', '09:30', 102.14]],
  );
  assert.deepEqual(short.signals.map((signal) => [signal.side, signal.time]), [['short', '09:30']]);
});

test('US symbols use a 09:30 opening range', () => {
  const usBars = bars().map((bar, index) => ({
    ...bar,
    minute: 570 + index,
    time: `${String(Math.floor((570 + index) / 60)).padStart(2, '0')}:${String((570 + index) % 60).padStart(2, '0')}`,
  }));
  const result = JSON.parse(strategy.analyze_json(JSON.stringify({
    bars: usBars,
    options: { symbol: 'AAPL.US', 'vol-factor': 1.5 },
  })));
  assert.equal(result.range['window-end'], 585);
  assert.equal(result.signals[0].side, 'long');
});
