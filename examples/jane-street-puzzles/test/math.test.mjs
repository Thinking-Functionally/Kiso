import assert from 'node:assert/strict';
import test from 'node:test';
import { cljToJs } from '@thinking-functionally/kiso/runtime';
import * as m from '../dist/puzzles/math.js';

const close = (actual, expected, tolerance = 1e-12) => {
  assert.ok(Math.abs(actual - expected) <= tolerance, `${actual} != ${expected}`);
};

test('exact combinatorics and normalized signed rational arithmetic', () => {
  assert.equal(m.choose(100, 50), 100891344545564193334812497256n);
  assert.equal(m.choose(0, 0), 1n);
  assert.equal(m.factorial(25), 15511210043330985984000000n);
  assert.deepEqual(cljToJs(m.rational(2, -4)), { numerator: -1n, denominator: 2n });
  assert.deepEqual(cljToJs(m.add_rational(m.rational(1, 6), m.rational(1, 3))),
    { numerator: 1n, denominator: 2n });
  assert.equal(m.gcd(81, 57), 3);
  for (const [n, k] of [[-1, 0], [3, 4], [3.1, 1], [3, -1]]) assert.throws(() => m.choose(n, k));
  assert.throws(() => m.rational(1, 0), /denominator/);
  assert.throws(() => m.rational(Number.MAX_SAFE_INTEGER + 1, 1), /unsafe/);
});

test('bisection reports a measurable bracket and rejects invalid roots', () => {
  const result = cljToJs(m.bisect((x) => x * x - 2, 0, 2));
  close(result.value, Math.sqrt(2));
  assert.ok(result.bracket[1] - result.bracket[0] <= 1e-12);
  assert.ok(Math.abs(result.residual) < 1e-12);
  assert.equal(cljToJs(m.bisect((x) => x, 0, 1)).value, 0);
  assert.equal(cljToJs(m.bisect((x) => x - 1, 0, 1)).value, 1);
  assert.throws(() => m.bisect((x) => x * x + 1, -1, 1), /bracketed/);
  assert.throws(() => m.bisect(() => NaN, 0, 1), /finite/);
  assert.throws(() => m.bisect((x) => x * x - 2, 0, 2, 1e-20, 1), /converge/);
  assert.throws(() => m.bisect((x) => x, 1, 0), /lo < hi/);
});

test('quadrature and bounded minimization agree with independent formulas', () => {
  close(m.simpson((x) => x ** 3, 0, 1, 100), 0.25);
  close(m.simpson(Math.sin, 0, Math.PI, 1000), 2, 2e-12);
  assert.throws(() => m.simpson(Math.sin, 0, 1, 3), /even/);
  assert.throws(() => m.simpson(() => Infinity, 0, 1, 2), /finite/);
  const result = cljToJs(m.golden_minimum((x) => (x - 0.3) ** 2, 0, 1));
  close(result.value, 0.3, 1e-10);
  assert.ok(result.bracket[1] - result.bracket[0] <= 1e-10);
  assert.throws(() => m.golden_minimum(() => NaN, 0, 1), /finite/);
});

test('probability validators never silently normalize invalid inputs', () => {
  for (const value of [-1, 1.1, NaN, Infinity, '0.5', null]) {
    assert.throws(() => m.probability(value));
  }
  assert.equal(m.probability(0), 0);
  assert.equal(m.probability(1), 1);
});
