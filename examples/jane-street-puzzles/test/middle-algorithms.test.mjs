import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile, writeFile } from 'node:fs/promises';
import { compile } from '@thinking-functionally/kiso/compiler';
import { cljToJs, vector } from '@thinking-functionally/kiso/runtime';
import { runModule } from '../scripts/runner.mjs';

const names = ['y2022m11', 'y2023m05', 'y2023m09', 'y2023m10', 'y2023m11'];
for (const name of names) {
  const source = await readFile(new URL(`../src/puzzles/${name}.cljs`, import.meta.url), 'utf8');
  const { code } = compile(source, { filename: `puzzles/${name}.cljs`, target: 'js' });
  await writeFile(new URL(`../dist/puzzles/${name}.js`, import.meta.url), code);
}
const modules = Object.fromEntries(await Promise.all(names.map(async name =>
  [name, await import(`../dist/puzzles/${name}.js`)])));
const results = {};
for (const name of names) {
  const budget = name === 'y2022m11' ? 75000 : 5000;
  const result = await runModule(name, budget);
  console.log(`${name}: ${result.status}; ${result.elapsedMs}ms / ${budget}ms; answer=${
    name === 'y2023m11' ? `${result.answer?.length} moves` : result.answer}${
    name === 'y2022m11' ? `; nodes=${result.checks?.nodes}; exhaustive=${result.checks?.exhaustive}` : ''}`);
  assert.ok(['solved', 'given-solution', 'approximate'].includes(result.status), JSON.stringify(result));
  results[name] = result;
}

const close = (a, b, eps = 1e-8) => assert.ok(Math.abs(a - b) <= eps, `${a} != ${b}`);
const cross = (a, b, c) => (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
function clippedArea(subject, clip) {
  let output = subject;
  for (let i = 0; i < clip.length && output.length; i++) {
    const a = clip[i], b = clip[(i + 1) % clip.length], input = output;
    output = [];
    for (let j = 0; j < input.length; j++) {
      const p = input[j], q = input[(j + 1) % input.length];
      const cp = cross(a, b, p), cq = cross(a, b, q);
      if (cp >= 0) output.push(p);
      if ((cp >= 0) !== (cq >= 0)) {
        const t = cp / (cp - cq);
        output.push([p[0] + t * (q[0] - p[0]), p[1] + t * (q[1] - p[1])]);
      }
    }
  }
  return Math.abs(output.reduce((sum, p, i) => {
    const q = output[(i + 1) % output.length];
    return sum + p[0] * q[1] - p[1] * q[0];
  }, 0)) / 2;
}
function segmentDistance(p, a, b) {
  const x = b[0] - a[0], y = b[1] - a[1];
  const t = Math.max(0, Math.min(1, ((p[0] - a[0]) * x + (p[1] - a[1]) * y) / (x * x + y * y)));
  return Math.hypot(p[0] - a[0] - t * x, p[1] - a[1] - t * y);
}
function independentDistance(a, b) {
  return Math.min(...a.flatMap(p => b.map((q, i) => segmentDistance(p, q, b[(i + 1) % 5]))),
    ...b.flatMap(p => a.map((q, i) => segmentDistance(p, q, a[(i + 1) % 5]))));
}

test('Pent Up Frustration: real DFS, regular geometry, independent collision and distance checks', () => {
  const p = modules.y2022m11, result = results.y2022m11;
  assert.equal(result.status, 'approximate');
  assert.ok(result.checks.nodes > 1000);
  assert.ok(result.answer > 0 && result.answer < 0.139, `gap ${result.answer}`);
  assert.ok(result.grid.length <= 17 && result.grid.length > 3);
  for (const pent of result.grid) {
    for (let i = 0; i < 5; i++) {
      close(Math.hypot(pent[i][0] - pent[(i + 1) % 5][0], pent[i][1] - pent[(i + 1) % 5][1]), 1);
      close(cross(pent[i], pent[(i + 1) % 5], pent[(i + 2) % 5]), Math.sin(2 * Math.PI / 5));
    }
  }
  for (let i = 0; i < result.grid.length; i++) {
    for (let j = i + 1; j < result.grid.length; j++) {
      assert.ok(clippedArea(result.grid[i], result.grid[j]) < 1e-8, `interior overlap ${i}, ${j}`);
      if (j >= i + 3) assert.ok(independentDistance(result.grid[i], result.grid[j]) > 1e-9);
    }
  }
  close(result.answer, independentDistance(result.grid[0], result.grid.at(-1)));
  const base = p.pentagon(0, [0, 0], [1, 0]), attached = p.attach(base, 0);
  assert.equal(p.intersects_p(base, attached), true, 'shared edge counts as intersection');
  assert.equal(p.polygon_distance(base, attached), 0);
  const far = base.map(([x, y]) => [x + 10, y]);
  assert.equal(p.intersects_p(base, far), false);
  close(p.polygon_distance(base, far), independentDistance(base, far));
  assert.equal(cljToJs(p.search(6, 1000)).exhaustive, true);
});

test('Game Night: all four computed extraction stages', () => {
  const result = results.y2023m05, p = modules.y2023m05;
  assert.equal(result.answer, 'SIEVE');
  assert.deepEqual(result.checks, {
    'selection-clue': 'SCRABBLESUMODD@', 'odd-score-clue': 'LONGERTHANFIVE@', 'length-clue': 'MIDDLELETTEROF@',
  });
  assert.equal(p.scrabble_score('QUIZ'), 22);
  assert.equal(p.decode_row(vector(true, false, false, false, false)), 'P');
  assert.equal(p.middle_letter('QUEEN'), 'E');
});

function factorExponents(n) {
  const exponents = [];
  for (const p of [2, 3, 5, 7, 11, 13]) {
    let e = 0;
    while (n % p === 0) { n /= p; e++; }
    exponents.push(e);
  }
  return exponents;
}
function bruteCount(n) {
  const target = BigInt(n) ** BigInt(n);
  let count = 0;
  for (let b = 1; b <= n * Math.ceil(Math.log2(n)); b++) {
    let lo = 2n, hi = target;
    while (lo <= hi) {
      const a = (lo + hi) / 2n, value = a ** BigInt(b);
      if (value === target) { count += b % 2 === 0 ? 2 : 1; break; }
      if (value < target) lo = a + 1n; else hi = a - 1n;
    }
  }
  return count;
}
test('Getting from A to B: exact BigInt answer, exhaustive minimum and brute-force small cases', () => {
  const result = results.y2023m09, p = modules.y2023m09;
  assert.equal(result.answer, '26273633422851562500');
  assert.equal(BigInt(result.answer), 2n ** 2n * 3n ** 16n * 5n ** 16n);
  assert.deepEqual(result.checks['prime-exponents'], [2, 16, 16]);
  assert.equal(result.checks.representations, 7 * 17 * 17);
  for (let n = 2; n <= 12; n++) {
    // Include every prime through 13: zero exponents do not affect the gcd.
    const es = factorExponents(n);
    let g = 0;
    const gcd = (a, b) => b ? gcd(b, a % b) : a;
    for (const e of es) g = gcd(g, e);
    let divisorCount = 0;
    for (let b = 1; b <= n * g; b++) if ((n * g) % b === 0) divisorCount += b % 2 === 0 ? 2 : 1;
    assert.equal(bruteCount(n), divisorCount);
    assert.equal(p.representation_count(vector(2, 3, 5, 7, 11, 13), vector(...es)), divisorCount);
  }
  for (const [target, n] of [[2, 3], [3, 2], [6, 6], [7, 4], [9, 9]]) {
    assert.equal(cljToJs(p.smallest(target)).n, BigInt(n));
  }
  assert.throws(() => p.representation_count(vector(0)), /infinitely many/);
});

test('A Weird Tour: sequential transpositions, indexing and all supplied-word checks', () => {
  const result = results.y2023m10, p = modules.y2023m10;
  assert.equal(result.answer, 'permutation');
  assert.equal(result.checks['extracted-clue'], 'groupelement');
  assert.equal(result.checks['all-orders-match'], true);
  assert.equal(result.checks['all-word-counts-match'], true);
  const orders = result.checks['vowel-orders'];
  assert.equal(new Set(orders).size, 11);
  assert.equal(orders[0], 'aeiou');
  assert.equal(orders[10], 'uoiea');
  for (let i = 1; i < orders.length; i++) {
    assert.equal([...orders[i]].filter((c, j) => c !== orders[i - 1][j]).length, 2);
  }
  assert.equal(p.extract('gregarious', vector(1, 6, 8)), 'gro');
  assert.equal(p.vowel_order(result.answer), orders[4]);
});

const gcdBig = (a, b) => b === 0n ? (a < 0n ? -a : a) : gcdBig(b, a % b);
function rational(n, d = 1n) {
  const g = gcdBig(n, d), sign = d < 0n ? -1n : 1n;
  return [sign * n / g, sign * d / g];
}
const add = ([a, b], [c, d]) => rational(a * d + c * b, b * d);
const equal = ([a, b], [c, d]) => a * d === c * b;
const index = name => (8 - Number(name[1])) * 8 + name.charCodeAt(0) - 97;
test('Knight Moves 5: independent exact rational simulation of every supplied move', () => {
  const result = results.y2023m11, p = modules.y2023m11;
  const heights = cljToJs(p.initial_heights).flat().map(x => rational(BigInt(x)));
  const visits = Array(64).fill(0); visits[56] = 1;
  let position = 56, total = 0;
  for (const [dt, name] of result.answer) {
    const old = heights[position], opposite = 63 - position;
    const rates = heights.map((z, i) => (equal(z, old) ? -1 : 0) + (i === opposite ? 1 : 0));
    const n = rates.filter(x => x === -1).length;
    for (let i = 0; i < 64; i++) heights[i] = add(heights[i], rational(BigInt(dt * rates[i]), BigInt(n)));
    const destination = index(name);
    const dz = add(heights[destination], [-heights[position][0], heights[position][1]]);
    const z = Number(dz[0] < 0n ? -dz[0] : dz[0]) / Number(dz[1]);
    assert.deepEqual([Math.abs((destination >> 3) - (position >> 3)), Math.abs(destination % 8 - position % 8), z].sort(), [0, 1, 2]);
    assert.ok(++visits[destination] <= 3);
    position = destination; total += dt;
  }
  assert.equal(total, 185);
  assert.equal(position, 7);
  assert.equal(visits[7], 1);
  assert.equal(result.checks.valid, true);
  assert.deepEqual(result.checks.visits, visits);
  heights.forEach(([n, d], i) => {
    assert.equal(String(n), result.checks.heights[i].numerator);
    assert.equal(String(d), result.checks.heights[i].denominator);
  });
  assert.throws(() => p.jump(p.initial_state(), vector(0, 'h8')), /Illegal move/);
});
