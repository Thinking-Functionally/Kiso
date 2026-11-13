import test from 'node:test';
import assert from 'node:assert/strict';
import { parseLedger, trades, backtest, directionDifference, reliability } from './analyze.mjs';
import { LEDGER_HEADER } from './forecast.mjs';

const mk = (t, y, up) => ({ t, end: t + 5 * 60_000, y, actual: y > 1 ? 2 : y < -1 ? 0 : 1,
  ...Object.fromEntries(['prior', 'price', 'lob', 'combined'].map(v => [v, { p: [1 - up - 0.1, 0.1, up], mu: 0 }])) });

test('ledger parser reads every variant column', () => {
  const row = ['1', '2', '3.5', '2', ...Array(16).fill('0.25')].join(',');
  const [r] = parseLedger(`${LEDGER_HEADER}\n${row}`);
  assert.equal(r.y, 3.5);
  assert.equal(r.combined.p[2], 0.25);
});

test('trades never overlap and sign follows probabilities', () => {
  const rows = [mk(0, 5, 0.8), mk(60_000, 5, 0.8), mk(300_000, -5, 0.1)];
  const list = trades(rows, 'combined', 0);
  assert.equal(list.length, 2);
  assert.equal(list[0].gross, 5);
  assert.equal(list[1].gross, 5);
});

test('backtest subtracts round-trip cost and flags tiny samples', () => {
  const rows = Array.from({ length: 200 }, (_, i) => mk(i * 600_000, i % 2 ? 4 : 6, 0.9));
  const b = backtest(rows, 5, 'combined', 0);
  assert.equal(b.trades, 200);
  assert.ok(Math.abs(b.grossBps.estimate - 5) < 1e-9);
  assert.ok(Math.abs(b.netByRoundTripCostBps[3].estimate - 2) < 1e-9);
  assert.ok(backtest(rows.slice(0, 5), 5, 'combined', 0).insufficient);
});

test('direction difference is zero for identical models; reliability counts all classes', () => {
  const rows = Array.from({ length: 100 }, (_, i) => mk(i * 86_400_000, i % 2 ? 5 : -5, 0.6));
  assert.equal(directionDifference(rows, 5).estimate, 0);
  assert.equal(reliability(rows).reduce((s, b) => s + b.n, 0), 300);
});
