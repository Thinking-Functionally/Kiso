import assert from 'node:assert/strict';
import test from 'node:test';
import { cljToJs, get, keyword } from '@thinking-functionally/kiso/runtime';
import { runModule } from '../scripts/runner.mjs';
import * as digits from '../dist/puzzles/y2014m01.js';
import * as hooks from '../dist/puzzles/y2014m02.js';
import * as circle from '../dist/puzzles/y2020m06.js';
import * as candy from '../dist/puzzles/y2020m10.js';
import * as figurine from '../dist/puzzles/y2021m01.js';
import * as tug from '../dist/puzzles/y2021m08.js';
import * as swim from '../dist/puzzles/y2021m10.js';

const close = (actual, expected, tolerance = 1e-12) =>
  assert.ok(Math.abs(actual - expected) <= tolerance, `${actual} != ${expected}`);
const sum = (values) => values.reduce((a, b) => a + b, 0);
const transpose = (grid) => grid[0].map((_, j) => grid.map((row) => row[j]));
const factorial = (n) => {
  let result = 1n;
  for (let i = 2; i <= n; i++) result *= BigInt(i);
  return result;
};
const choose = (n, k) => factorial(n) / factorial(k) / factorial(n - k);

test('all seven metadata records have the exact reference stem', () => {
  for (const [module, id] of [
    [digits, '2014-01-sum-of-squares'], [hooks, '2014-02-hooks'],
    [circle, '2020-06-circle-time'], [candy, '2020-10-candy-collectors'],
    [figurine, '2021-01-figurine-figuring'], [tug, '2021-08-robot-tug-of-war'],
    [swim, '2021-10-robot-swimming-trials'],
  ]) {
    const info = cljToJs(module.info);
    assert.equal(info.id, id);
    assert.ok(info.category && info.description);
    assert.equal(typeof module.solve, 'function');
  }
});

test('2014-01 really optimizes and certifies the optimum within the normal worker budget', { timeout: 40000 }, async () => {
  const result = await runModule('y2014m01', 35000);
  assert.equal(result.status, 'solved', JSON.stringify(result));
  assert.equal(result.checks.optimal, true);
  assert.equal(result.answer['digit-sum'], 205);
  assert.match(result.answer.decimal, /^\d{25}$/);
  assert.equal(result.grid.length, 5);
  for (const row of result.grid) {
    assert.equal(row.length, 5);
    assert.ok(row.every((x) => Number.isInteger(x) && x >= 0 && x <= 9));
  }
  assert.equal(sum(result.grid.flat()), result.answer['digit-sum']);
  assert.equal(result.grid.flat().join(''), result.answer.decimal);
  result.grid.forEach((row, i) => assert.equal(Number(row.join('')) % (i + 1), 0));
  transpose(result.grid).forEach((col, j) => assert.equal(Number(col.join('')) % (j + 6), 0));
  assert.match(result.method, /Z3 Optimize/);
});

test('2014-02 independently checks every fixed-hook and sum constraint', { timeout: 12000 }, async () => {
  const result = await runModule('y2014m02', 10000);
  assert.equal(result.status, 'solved', JSON.stringify(result));
  assert.equal(result.answer, 158);
  const grid = result.grid;
  assert.equal(grid.length, 9);
  assert.deepEqual(grid.map(sum), cljToJs(hooks.row_sums));
  assert.deepEqual(transpose(grid).map(sum), cljToJs(hooks.column_sums));
  const counts = Array(10).fill(0);
  let shaded = 0;
  grid.forEach((row, i) => {
    assert.equal(row.length, 9);
    row.forEach((x, j) => {
      const k = Math.max(i, j) + 1;
      assert.ok(x === 0 || x === k);
      if (x !== 0) counts[k]++;
      if ((i + j) % 2 === 0) shaded += x;
    });
  });
  assert.deepEqual(counts.slice(1), [1, 2, 3, 4, 5, 6, 7, 8, 9]);
  assert.equal(shaded, result.answer);
});

test('2020-06 satisfies all original geometric and self-similar area equations', () => {
  const result = cljToJs(circle.solve());
  assert.equal(result.status, 'approximate');
  close(result.answer, 0.7834638278093472);
  const { x, y, z } = result.geometry;
  assert.ok(x > 0 && x < 1 && y > 0 && z > 0);
  close(3 * (y + z), 1);
  close((2 * x) ** 2, x ** 2 + 9 * z ** 2);
  close((1 + x) ** 2, (1 + 3 * y) ** 2 + x ** 2);
  close(result.answer, 2 / 3 + x ** 2 * result.answer);
  let partialArea = 0;
  for (let level = 0; level < 30; level++) partialArea += (2 / 3) * x ** (2 * level);
  close(result.answer, partialArea);
  for (const [key, residual] of Object.entries(result.checks)) {
    if (key !== 'positive') close(residual, 0);
  }
});

// Independent unencoded-vector oracle, with multinomial weights for labeled candies.
function candyCoefficient() {
  const allocations = [];
  for (let a = 0; a <= 5; a++) for (let b = 0; b <= 5; b++)
    for (let c = 0; c <= 5; c++) for (let d = 0; d <= 5; d++) {
      const e = 5 - a - b - c - d;
      if (e >= 0) allocations.push([a, b, c, d, e]);
    }
  let states = new Map([['0,0,0,0,0', 1n]]);
  for (let winner = 0; winner < 5; winner++) {
    const terms = allocations.filter((v) => v.every((x, j) => j === winner || v[winner] > x));
    assert.equal(terms.length, 19);
    const next = new Map();
    for (const [key, count] of states) for (const term of terms) {
      const counts = key.split(',').map((x, j) => Number(x) + term[j]);
      if (counts.some((x) => x > 5)) continue;
      const weight = 120n / term.reduce((v, x) => v * factorial(x), 1n);
      const nextKey = counts.join(',');
      next.set(nextKey, (next.get(nextKey) ?? 0n) + count * weight);
    }
    states = next;
  }
  return states.get('5,5,5,5,5');
}

test('2020-10 uses exact bounded-vector multinomial coefficient multiplication', () => {
  assert.equal(cljToJs(candy.allocations()).length, 126);
  for (let winner = 0; winner < 5; winner++) {
    for (const [counts, key, weight] of cljToJs(candy.terms(winner))) {
      assert.equal(sum(counts), 5);
      assert.ok(counts.every((x, j) => j === winner || counts[winner] > x));
      assert.deepEqual(cljToJs(candy.decode(key)), counts);
      assert.equal(weight, 120n / counts.reduce((v, x) => v * factorial(x), 1n));
    }
  }
  const raw = candy.solve();
  const answer = get(raw, keyword('answer'));
  assert.equal(get(answer, keyword('numerator')), 318281087n);
  assert.equal(get(answer, keyword('denominator')), 8016470462n);
  const result = cljToJs(raw);
  assert.equal(result.status, 'solved');
  assert.equal(result.coefficient, candyCoefficient());
  assert.equal(result.coefficient, 206246144376n);
  assert.equal(result.favorable, 120n * result.coefficient);
  assert.equal(result.total, factorial(25) / factorial(5) ** 5n);
  assert.equal(result.favorable * result.answer.denominator, result.total * result.answer.numerator);
  close(result.approximation, 318281087 / 8016470462, 1e-16);
});

function gcd(a, b) {
  while (b !== 0n) [a, b] = [b, a % b];
  return a;
}

test('2021-01 keeps every polynomial coefficient exact and agrees with the tail-sum expectation', () => {
  const table = Array.from({ length: 13 }, (_, i) => cljToJs(figurine.coefficients(i)));
  assert.deepEqual(table[0], [1n]);
  assert.equal(table[1].length, 12);
  assert.equal(table[1][11], factorial(12));
  for (let j = 0; j < 78; j++) assert.equal(table[12][j], choose(77, j));
  let numerator = 0n;
  let denominator = 1n;
  // E[N] = sum_i P(N>i); X, the singleton's position minus one, is uniform.
  for (let j = 0; j < 78; j++) {
    const total = choose(77, j);
    let tailCount = 0n;
    for (let cap = 0; cap < 12; cap++) tailCount += total - (table[cap][j] ?? 0n);
    numerator = numerator * total + tailCount * denominator;
    denominator *= total;
    const divisor = gcd(numerator, denominator);
    numerator /= divisor;
    denominator /= divisor;
  }
  const expected = Number(numerator) / Number(78n * denominator);
  const result = cljToJs(figurine.solve());
  assert.equal(result.status, 'approximate');
  assert.deepEqual(result.checks, { 'full-polynomial': true, 'constant-terms': true });
  close(result.answer, expected, 2e-13);
  close(result.answer, 6.859787373340946, 2e-13);
});

test('2021-08 fairness also solves the original integral equation away from the fair root', () => {
  const result = cljToJs(tug.solve());
  assert.equal(result.status, 'approximate');
  close(result.answer, -0.2850001217863375);
  close(result['win-probability'], 0.5);
  for (const residual of result.checks['integral-residuals']) close(residual, 0, 2e-12);
  close(tug.win_probability(0.5), 1);
  for (const x of [-0.5, result.answer, 0, 0.25]) {
    const n = 10000;
    const h = (0.5 - x) / n;
    let integral = 0;
    for (let i = 0; i <= n; i++) {
      integral += (i === 0 || i === n ? 0.5 : 1) * tug.win_probability(-x - i * h) * h;
    }
    close(tug.win_probability(x), 1 - integral, 1e-9);
    const derivative = (tug.win_probability(x + 1e-5) - tug.win_probability(x - 1e-5)) / 2e-5;
    close(derivative, tug.win_probability(-x), 1e-10);
  }
});

test('2021-10 occupancy DP matches exact inclusion-exclusion and the first strict crossing', () => {
  const result = cljToJs(swim.solve());
  assert.equal(result.status, 'solved');
  assert.equal(result.answer, 8);
  assert.equal(result.checks['first-crossing'], true);
  for (let n = 1; n <= 8; n++) {
    const robots = BigInt(3 * n - 1);
    const denominator = BigInt(n) ** robots;
    let numerator = 0n;
    for (let empty = 1; empty <= n; empty++) {
      const term = choose(n, empty) * BigInt(n - empty) ** robots;
      numerator += empty % 2 === 1 ? term : -term;
    }
    close(swim.win_probability(n), Number(numerator) / Number(denominator), 1e-14);
    close(result.probabilities[n - 1], swim.win_probability(n), 1e-14);
    assert.equal(3n * numerator > denominator, n === 8);
  }
  close(result.probability, 0.334578325799579, 1e-14);
  for (const bad of [0, -1, 1.5, Infinity, NaN]) assert.throws(() => swim.win_probability(bad));
});
