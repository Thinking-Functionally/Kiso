import assert from 'node:assert/strict';
import test from 'node:test';
import * as r from '@thinking-functionally/kiso/runtime';
import * as jump from '../dist/puzzles/y2023m03.js';
import * as hooks from '../dist/puzzles/y2024m03.js';
import * as h from '../dist/puzzles/recent_helpers.js';
import * as z from '../dist/puzzles/solver.js';
import { runModule } from '../scripts/runner.mjs';

const close = (actual, expected, tolerance = 1e-9) =>
  assert.ok(Math.abs(actual - expected) < tolerance, `${actual} != ${expected}`);
const field = (value, key) => r.get(value, r.keyword(key));
const witness = [
  [9, 0, 9, 9, 0, 0, 0, 0, 0],
  [7, 0, 0, 7, 0, 0, 7, 7, 9],
  [6, 0, 0, 5, 5, 5, 8, 0, 9],
  [6, 3, 4, 4, 0, 5, 0, 7, 9],
  [0, 0, 2, 0, 4, 0, 8, 0, 0],
  [0, 0, 2, 1, 4, 5, 8, 7, 9],
  [0, 0, 3, 0, 0, 3, 0, 0, 9],
  [6, 6, 6, 6, 0, 0, 8, 7, 9],
  [0, 8, 0, 8, 8, 0, 8, 0, 0],
];

function validateGrid(grid, orientations, digits) {
  const flat = grid.flat();
  assert.equal(flat.length, 81);
  assert.ok(flat.every((x) => Number.isInteger(x) && x >= 0 && x <= 9));
  for (let d = 1; d <= 9; d++) assert.equal(flat.filter((x) => x === d).length, d);
  assert.deepEqual([...digits].sort((a, b) => a - b), [1, 2, 3, 4, 5, 6, 7, 8, 9]);
  assert.equal(digits[8], 1);
  assert.equal(digits[7], 2);
  const covered = new Set();
  let top = 0, left = 0, bottom = 9, right = 9;
  for (let k = 0; k < 9; k++) {
    const o = orientations[k];
    assert.ok([0, 1, 2, 3].includes(o));
    const fromTop = o === 0 || o === 3;
    const fromLeft = o === 0 || o === 1;
    const row = fromTop ? top : bottom - 1;
    const col = fromLeft ? left : right - 1;
    for (let i = top; i < bottom; i++) for (let j = left; j < right; j++) {
      if (i !== row && j !== col) continue;
      assert.ok(!covered.has(i * 9 + j));
      covered.add(i * 9 + j);
      assert.ok(grid[i][j] === 0 || grid[i][j] === digits[k]);
    }
    if (fromTop) top++; else bottom--;
    if (fromLeft) left++; else right--;
  }
  assert.equal(covered.size, 81);
  const neighbours = (i) => [i - 9, i + 9, ...(i % 9 ? [i - 1] : []),
    ...(i % 9 < 8 ? [i + 1] : [])].filter((j) => j >= 0 && j < 81);
  for (const [i, clue] of r.cljToJs(hooks.clues)) {
    assert.equal(flat[i], 0);
    assert.equal(neighbours(i).reduce((sum, j) => sum + flat[j], 0), clue);
  }
  for (let i = 0; i < 8; i++) for (let j = 0; j < 8; j++)
    assert.ok([grid[i][j], grid[i][j + 1], grid[i + 1][j], grid[i + 1][j + 1]].includes(0));
  const flood = (start, accept) => {
    const seen = new Set([start]), todo = [start];
    while (todo.length) for (const j of neighbours(todo.pop()))
      if (!seen.has(j) && accept(j)) { seen.add(j); todo.push(j); }
    return seen;
  };
  assert.equal(flood(flat.findIndex((x) => x > 0), (j) => flat[j] > 0).size, 45);
  const zeros = new Set(flat.flatMap((x, i) => x === 0 ? [i] : []));
  let product = 1;
  while (zeros.size) {
    const part = flood(zeros.values().next().value, (j) => flat[j] === 0);
    product *= part.size;
    for (const i of part) zeros.delete(i);
  }
  assert.equal(product, 8400);
}

test('long jump: symmetry, stationarity, reference answer and unilateral deviations', () => {
  for (const l of [0.05, 0.2, 0.4, 0.6, 0.8, 0.95]) close(jump.win(l, l), 0.5);
  const result = r.cljToJs(jump.solve());
  const l = result.checks.threshold;
  close(l, 0.416195355);
  close(result.answer, 0.114845886);
  close(result.checks.stationarity, 0, 1e-8);
  close(result.checks.normalization, 1);
  for (const delta of [-0.1, -0.01, -0.001, 0.001, 0.01, 0.1])
    assert.ok(jump.win(l + delta, l) < 0.5);
  for (let i = 0; i <= 100; i++) {
    assert.ok(jump.win(i / 100, l) <= 0.5 + 1e-10);
    close(jump.win(i / 100, l) + jump.win(l, i / 100), 1);
  }
});

test('hooks: lazy sequences reach Z3; reference witness satisfies every constraint', async () => {
  const ctx = await z.context();
  const p = h.hooks(ctx, 9);
  const s = field(p, 'solver'), xs = field(p, 'cells'), ds = field(p, 'digits');
  witness.flat().forEach((value, i) => s.add(z.eq(r.nth(xs, i), value)));
  s.add(z.eq(r.nth(ds, 8), 1), z.eq(r.nth(ds, 7), 2));
  for (const [i, clue] of r.cljToJs(hooks.clues)) {
    s.add(z.eq(r.nth(xs, i), 0));
    s.add(z.eq(h.zsum(ctx, r.map((j) => r.nth(xs, j), h.neighbours(9, i))), clue));
  }
  s.add(z.eq(h.zsum(ctx, r.map((x) => z.add(r.nth(xs, 0), x), r.vector(2, 3))), 23));
  const model = await z.check(s);
  const orientations = r.cljToJs(r.mapv((o) => z.value(model, o), field(p, 'orientations')));
  const digits = r.cljToJs(r.mapv((d) => z.value(model, d), ds));
  validateGrid(r.cljToJs(h.model_grid(model, xs, 9)), orientations, digits);
  assert.equal(h.connected_p(9, r.jsToClj(witness.flat())), true);
  assert.equal(h.product(h.areas(9, r.jsToClj(witness.flat()))), 8400);
  assert.equal(h.connected_p(3, r.jsToClj([1, 0, 0, 0, 0, 0, 0, 0, 2])), false);
  s.add(z.eq(r.nth(xs, 0), 0));
  await assert.rejects(z.check(s), { code: 'UNSAT' });
});

test('hooks: unseeded full search', {
  timeout: 155000,
}, async () => {
  const result = await runModule('y2024m03', 150000);
  assert.equal(result.status, 'solved', result.error);
  assert.equal(result.answer, 8400);
  validateGrid(result.grid, result.checks.orientations, result.checks['hook-digits']);
});
