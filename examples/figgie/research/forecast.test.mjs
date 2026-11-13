import test from 'node:test';
import assert from 'node:assert/strict';
import { MINUTE } from './data.mjs';
import { fitSoftmax, labelSamples, blockBootstrap, forecastHorizon, LEDGER_HEADER } from './forecast.mjs';

function synthetic(n, signal) {
  let state = 7;
  const rand = () => { state = (Math.imul(state, 1664525) + 1013904223) >>> 0; return state / 2 ** 32 - 0.5; };
  const t0 = Date.UTC(2026, 0, 1);
  return Array.from({ length: n }, (_, i) => {
    const x = rand();
    return { t: t0 + i * 5 * MINUTE, end: t0 + (i + 1) * 5 * MINUTE - 1, continuous: true,
      y: (signal ? 20 * x : 0) + 5 * rand(), price: [rand(), rand(), rand(), rand()], lob: [x, rand(), rand(), rand(), rand(), rand(), rand(), rand(), rand(), rand()] };
  });
}

test('softmax learns a real signal and returns normalized probabilities', () => {
  const train = labelSamples(synthetic(3000, true), 4);
  const model = fitSoftmax(train, 'lob', 0.01);
  const p = model.predict({ lob: [0.5, 0, 0, 0, 0, 0, 0, 0, 0, 0] });
  assert.ok(Math.abs(p[0] + p[1] + p[2] - 1) < 1e-9);
  assert.ok(p[2] > p[0]);
});

test('block bootstrap is deterministic and brackets the mean', () => {
  const values = Array.from({ length: 100 }, (_, i) => i % 2), blocks = Array.from({ length: 10 }, (_, b) => Array.from({ length: 10 }, (_, i) => b * 10 + i));
  const a = blockBootstrap(values, blocks), b = blockBootstrap(values, blocks);
  assert.deepEqual(a, b);
  assert.ok(a.low <= a.estimate && a.estimate <= a.high);
});

test('holdout is untouched by training and ledger covers every holdout decision', () => {
  const samples = synthetic(4000, true), lines = [];
  const start = samples[0].t, end = samples.at(-1).t + 1;
  const result = forecastHorizon(samples, '5m', 5, start, end, { onLedger: l => lines.push(l) });
  assert.equal(result.status, 'ok');
  assert.equal(lines.length, result.holdout.testN);
  assert.ok(Date.parse(result.holdout.start) > samples[0].t);
  assert.equal(lines[0].split(',').length, LEDGER_HEADER.split(',').length);
  assert.ok(Math.abs(result.holdoutUncertainty.lob.directionAccuracy.estimate - result.holdoutVariants.lob.directionAccuracy) < 1e-12);
  assert.ok(result.holdoutVariants.lob.logLoss < result.holdoutVariants.prior.logLoss);
});
