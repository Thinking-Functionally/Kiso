import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  MINUTE_MS,
  archivePath,
  closedCandleStart,
  normalizeCandle,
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
