import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { test } from 'node:test';
import {
  MINUTE_MS,
  archivePath,
  closedCandleStart,
  normalizeCandle,
  normalizeMicrostructure,
  selectPilotMarkets,
} from '../scripts/collector-core.mjs';

test('collector selects only top-volume markets in deterministic order', () => {
  const rows = [
    { symbol: 'LOW', dayNotionalVolume: 10 },
    { symbol: 'HIGH', dayNotionalVolume: 100 },
    { symbol: 'INVALID', dayNotionalVolume: Number.NaN },
    { symbol: 'MID', dayNotionalVolume: 50 },
  ];
  assert.deepEqual(selectPilotMarkets(rows, 2).map((row) => row.symbol), ['HIGH', 'MID']);
  assert.deepEqual(
    selectPilotMarkets([
      ...rows,
      { symbol: 'PINNED', providerSymbol: 'xyz:XYZ100', dayNotionalVolume: 1 },
    ], 2, ['xyz:XYZ100']).map((row) => row.symbol),
    ['HIGH', 'MID', 'PINNED'],
  );
  assert.equal(selectPilotMarkets([
    ...rows,
    ...['xyz:JP225', 'xyz:NIFTY', 'xyz:DXY', 'xyz:H100', 'xyz:IBOV'].map((providerSymbol) => ({
      symbol: providerSymbol.slice(4),
      providerSymbol,
      dayNotionalVolume: 1,
    })),
  ], 1, ['xyz:JP225', 'xyz:NIFTY', 'xyz:DXY', 'xyz:H100', 'xyz:IBOV']).length, 6);
});

test('collector canonicalizes pinned index microstructure snapshots', () => {
  const snapshot = normalizeMicrostructure(
    'XYZ100.US',
    'xyz:XYZ100',
    1_765_000_060_000,
    { markPx: '100', oraclePx: '99.9', midPx: '100', funding: '0.001', openInterest: '20' },
    { levels: [[{ px: '99.99', sz: '3' }], [{ px: '100.01', sz: '1' }]] },
  );
  assert.ok(Math.abs(snapshot.spread - 0.02) < 1e-9);
  assert.ok(Math.abs(snapshot.depthNotional - 399.98) < 1e-9);
  assert.ok(Math.abs(snapshot.microPrice - 100.005) < 1e-9);
  assert.ok(snapshot.microOffsetBps > 0);
});

test('collector invokes microstructure collection from top-level cycle scope', async () => {
  const source = await readFile(new URL('../scripts/collector.mjs', import.meta.url), 'utf8');
  assert.match(source, /async function collectMicrostructure\(markets\)/);
  const functionStart = source.indexOf('async function collectMicrostructure(markets)');
  const nextFunction = source.indexOf('async function archiveCompletedHours()', functionStart);
  assert.ok(functionStart >= 0 && nextFunction > functionStart);
  assert.match(source.slice(functionStart, nextFunction), /upsertMicrostructure/);
  assert.match(source, /await collectCandles\(markets\);\s+await collectMicrostructure\(markets\);/);
});

test('collector requests the last completed minute', () => {
  const now = 1_765_000_123_456;
  const start = closedCandleStart(now);
  assert.equal(start, Math.floor(now / MINUTE_MS) * MINUTE_MS - MINUTE_MS);
  assert.ok(start < now);
});

test('collector canonicalizes provider candle fields and archive names', () => {
  const candle = normalizeCandle('AAPL.US', 'xyz:AAPL', {
    t: 1_765_000_060_000,
    o: '100',
    h: '101',
    l: '99',
    c: '100.5',
    v: '5',
    n: '3',
  });
  assert.equal(candle.close, 100.5);
  assert.equal(candle.tradeCount, 3);
  assert.match(archivePath(candle.timestamp), /^\d{4}-\d{2}-\d{2}\/\d{2}\.jsonl\.gz$/);
});
