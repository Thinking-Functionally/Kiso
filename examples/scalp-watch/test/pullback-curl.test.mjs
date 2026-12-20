import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { after, test } from 'node:test';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { compile } from '@thinking-functionally/kiso/compiler';
import { readHistoricalDatasets } from '../scripts/backtest-pullback-curl.mjs';

const directory = await mkdtemp(fileURLToPath(new URL('../.pullback-curl-test-', import.meta.url)));
const source = await readFile(new URL('../src/pullback_curl.cljs', import.meta.url), 'utf8');
await writeFile(
  join(directory, 'pullback-curl.mjs'),
  compile(source, { filename: 'scalp-watch/pullback_curl.cljs' }).code,
);
const pullbackCurl = await import(`${pathToFileURL(join(directory, 'pullback-curl.mjs')).href}?${Date.now()}`);
after(async () => rm(directory, { recursive: true, force: true }));

function detectPullbackCurlSignal(bars, index, options) {
  return JSON.parse(pullbackCurl.detect_json(JSON.stringify({ bars, index, options })));
}

function simulatePullbackCurlTrade(bars, signal, options) {
  return JSON.parse(pullbackCurl.simulate_json(JSON.stringify({ bars, signal, options })));
}

function backtestPullbackCurl(input) {
  return JSON.parse(pullbackCurl.backtest_json(JSON.stringify(input)));
}

test('pullback curl requires a directional impulse, base, trigger and conservative fill', () => {
  const bars = [];
  for (let index = 0; index < 14; index += 1) {
    bars.push({
      minute: 570 + index,
      open: 100 + (index * 0.02),
      high: 100.2 + (index * 0.02),
      low: 99.9 + (index * 0.02),
      close: 100.1 + (index * 0.02),
      volume: 100,
    });
  }

  bars.splice(5, 5, ...[
    { minute: 575, open: 100.1, high: 101, low: 100, close: 100.9, volume: 120 },
    { minute: 576, open: 100.9, high: 101.5, low: 100.8, close: 101.4, volume: 130 },
    { minute: 577, open: 101.4, high: 102, low: 101.3, close: 101.9, volume: 140 },
    { minute: 578, open: 101.9, high: 102.4, low: 101.8, close: 102.3, volume: 150 },
    { minute: 579, open: 102.3, high: 102.8, low: 102.2, close: 102.7, volume: 160 },
  ]);
  bars[10] = { minute: 580, open: 102.7, high: 103, low: 101.7, close: 102, volume: 100 };
  bars[11] = { minute: 581, open: 102, high: 102.3, low: 101.75, close: 102.1, volume: 100 };
  bars[12] = { minute: 582, open: 102.1, high: 102.4, low: 101.8, close: 102.2, volume: 100 };
  bars[13] = {
    minute: 583,
    open: 102.2,
    high: 103.1,
    low: 102.1,
    close: 103.05,
    volume: 250,
  };

  const signal = detectPullbackCurlSignal(bars, 13, {
    impulsePct: 1,
    pullbackPct: 0.2,
    volumeMultiple: 1.5,
    candleStrength: 0.7,
  });

  assert.equal(signal.side, 'long');
  assert.equal(signal.signalMinute, 583);
  assert.equal(signal.entryMinute, 584);
  assert.equal(signal.stop, 101.7);
});

test('pullback curl fills next open and resolves stop before target', () => {
  const trade = simulatePullbackCurlTrade(
    [
      { minute: 600, open: 100, high: 102, low: 98.5, close: 101, volume: 100 },
    ],
    {
      side: 'long',
      direction: 1,
      entryMinute: 600,
      entryIndex: 0,
      stop: 99,
      symbol: 'AAPL.US',
      day: '2026-12-18',
    },
    { targetR: 1, maxBars: 5, costBps: 2 },
  );

  assert.equal(trade.entry, 100);
  assert.equal(trade.target, 101);
  assert.equal(trade.reason, 'stop');
  assert.equal(trade.exitMinute, 600);
  assert.ok(Math.abs(trade.netR + 1.04) < 1e-9);
});

test('short pullback curl requires lower highs, not lower lows', () => {
  const bars = [];
  for (let index = 0; index < 14; index += 1) {
    bars.push({
      minute: 570 + index,
      open: 105,
      high: 105.2,
      low: 104.8,
      close: 105,
      volume: 100,
    });
  }
  bars.splice(5, 5, ...[
    { minute: 575, open: 105, high: 105.1, low: 103.9, close: 104, volume: 120 },
    { minute: 576, open: 104, high: 104.1, low: 102.9, close: 103, volume: 130 },
    { minute: 577, open: 103, high: 103.1, low: 101.9, close: 102, volume: 140 },
    { minute: 578, open: 102, high: 102.1, low: 100.9, close: 101, volume: 150 },
    { minute: 579, open: 101, high: 101.1, low: 100, close: 100.2, volume: 160 },
  ]);
  bars[10] = { minute: 580, open: 100.2, high: 101.2, low: 99, close: 100, volume: 100 };
  bars[11] = { minute: 581, open: 100, high: 101, low: 99.2, close: 99.8, volume: 100 };
  bars[12] = { minute: 582, open: 99.8, high: 100.8, low: 99.4, close: 99.6, volume: 100 };
  bars[13] = {
    minute: 583, open: 99.6, high: 100, low: 98.7, close: 98.8, volume: 250,
  };

  const signal = detectPullbackCurlSignal(bars, 13, {
    impulsePct: 1,
    pullbackPct: 0.2,
    volumeMultiple: 1.5,
    candleStrength: 0.7,
  });

  assert.equal(signal.side, 'short');
  assert.equal(signal.stop, 101.2);

  bars[10] = { minute: 580, open: 100.2, high: 100.8, low: 99.4, close: 100, volume: 100 };
  bars[11] = { minute: 581, open: 100, high: 101, low: 99.2, close: 99.8, volume: 100 };
  bars[12] = { minute: 582, open: 99.8, high: 101.2, low: 99, close: 99.6, volume: 100 };
  assert.equal(detectPullbackCurlSignal(bars, 13, {
    impulsePct: 1,
    pullbackPct: 0.2,
    volumeMultiple: 1.5,
    candleStrength: 0.7,
  }), null);
});

test('pullback curl research reports cost, side and walk-forward summaries', () => {
  const bars = [];
  for (let index = 0; index < 15; index += 1) {
    bars.push({
      minute: 570 + index,
      open: 100 + (index * 0.02),
      high: 100.2 + (index * 0.02),
      low: 99.9 + (index * 0.02),
      close: 100.1 + (index * 0.02),
      volume: 100,
    });
  }
  bars.splice(5, 5, ...[
    { minute: 575, open: 100.1, high: 101, low: 100, close: 100.9, volume: 120 },
    { minute: 576, open: 100.9, high: 101.5, low: 100.8, close: 101.4, volume: 130 },
    { minute: 577, open: 101.4, high: 102, low: 101.3, close: 101.9, volume: 140 },
    { minute: 578, open: 101.9, high: 102.4, low: 101.8, close: 102.3, volume: 150 },
    { minute: 579, open: 102.3, high: 102.8, low: 102.2, close: 102.7, volume: 160 },
  ]);
  bars[10] = { minute: 580, open: 102.7, high: 103, low: 101.7, close: 102, volume: 100 };
  bars[11] = { minute: 581, open: 102, high: 102.3, low: 101.75, close: 102.1, volume: 100 };
  bars[12] = { minute: 582, open: 102.1, high: 102.4, low: 101.8, close: 102.2, volume: 100 };
  bars[13] = {
    minute: 583, open: 102.2, high: 103.1, low: 102.1, close: 103.05, volume: 250,
  };
  bars[14] = {
    minute: 584, open: 103.1, high: 104.6, low: 103, close: 104.5, volume: 300,
  };

  const result = backtestPullbackCurl({
    datasets: [{ symbol: 'AAPL.US', day: '2026-12-18', bars }],
    options: {
      strategy: { impulsePct: 1, pullbackPct: 0.2 },
      targetRs: [1],
      maxBars: [5],
      costBps: [0, 2],
    },
  });

  assert.equal(result.sessions, 1);
  assert.equal(result.variants.length, 2);
  assert.equal(result.variants[0].gross.trades, 1);
  assert.ok(result.variants[0].bySide.long);
  assert.equal(result.variants[0].walkForward.validation.days, 0);
});

test('pullback curl runner reads only regular-session datasets', async () => {
  const dbRoot = await mkdtemp(fileURLToPath(new URL('../.pullback-db-test-', import.meta.url)));
  const { DatabaseSync } = await import('node:sqlite');
  const db = new DatabaseSync(join(dbRoot, 'history.sqlite'));
  db.exec(`CREATE TABLE market_bars (
    symbol TEXT, source TEXT, day TEXT, minute INTEGER, time TEXT,
    open REAL, high REAL, low REAL, close REAL, volume REAL,
    minute_role TEXT, PRIMARY KEY(symbol, source, day, minute)
  )`);
  const insert = db.prepare('INSERT INTO market_bars VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)');
  for (const minute of [569, 570, 959, 960]) {
    insert.run('AAPL.US', 'hyperliquid', '2026-12-18', minute, `2026-12-18T${minute}`,
      100, 101, 99, 100, 10,
      minute < 570 ? 'pre' : minute >= 960 ? 'post' : 'regular');
  }
  db.close();

  const datasets = readHistoricalDatasets(join(dbRoot, 'history.sqlite'), 1);
  assert.equal(datasets.length, 1);
  assert.deepEqual(datasets[0].bars.map((bar) => bar.minute), [570, 959]);
  await rm(dbRoot, { recursive: true, force: true });
});
