import test from 'node:test';
import assert from 'node:assert/strict';
import { cljToJs } from '@thinking-functionally/kiso/runtime';
import { runModuleWithRecovery } from '../scripts/runner.mjs';

const sum = (xs) => xs.reduce((a, b) => a + b, 0);
const product = (xs) => xs.reduce((a, b) => a * b, 1);
const gcd = (a, b) => b ? gcd(b, a % b) : a;
const column = (g, j) => g.map((row) => row[j]);
const ccw = (g) => g[0].map((_, j) => g.map((row) => row[g.length - 1 - j]));
const clockwise = (g) => ccw(ccw(ccw(g)));
const runs = (line) => line.join(',').split(/(?:^|,)0(?:,0)*(?:,|$)/)
  .filter(Boolean).map((part) => part.split(',').map(Number));

function components(grid, occupied) {
  const n = grid.length;
  const remaining = new Set(grid.flat().flatMap((v, i) => Boolean(v) === occupied ? [i] : []));
  const sizes = [];
  while (remaining.size) {
    const todo = [remaining.values().next().value];
    remaining.delete(todo[0]);
    let size = 0;
    while (todo.length) {
      const i = todo.pop(), r = Math.floor(i / n), c = i % n;
      size++;
      for (const [a, b] of [[r - 1, c], [r + 1, c], [r, c - 1], [r, c + 1]]) {
        const j = a * n + b;
        if (a >= 0 && a < n && b >= 0 && b < n && remaining.delete(j)) todo.push(j);
      }
    }
    sizes.push(size);
  }
  return sizes;
}

function gridShape(grid, n, max) {
  assert.equal(grid.length, n);
  for (const row of grid) {
    assert.equal(row.length, n);
    for (const x of row) assert.ok(Number.isInteger(x) && x >= 0 && x <= max);
  }
}

function noSquares(g) {
  for (let r = 0; r < g.length - 1; r++) for (let c = 0; c < g.length - 1; c++) {
    assert.ok([g[r][c], g[r + 1][c], g[r][c + 1], g[r + 1][c + 1]].includes(0));
  }
}

function givens(g, initial) {
  initial.forEach((row, r) => row.forEach((x, c) => {
    if (x > 0) assert.equal(g[r][c], x);
  }));
}

function sideLine(g, side, k) {
  const line = side % 2 ? column(g, k) : [...g[k]];
  return [1, 2].includes(side) ? line.reverse() : line;
}

function visibility(g, clues, sums = false) {
  clues.forEach((side, s) => side.forEach((x, k) => {
    if (x > 0) {
      const line = sideLine(g, s, k);
      assert.equal(sums && x > 7 ? sum(line) : line.find((v) => v > 0), x);
    }
  }));
}

function histogram(g, max) {
  const flat = g.flat();
  for (let k = 1; k <= max; k++) assert.equal(flat.filter((x) => x === k).length, k);
}

function checkTwenty(g) {
  gridShape(g, 7, 7);
  histogram(g, 7);
  for (let j = 0; j < 7; j++) for (const line of [g[j], column(g, j)]) {
    assert.equal(sum(line), 20);
    assert.equal(line.filter(Boolean).length, 4);
  }
  noSquares(g);
}

function checkHooks(r, square = true) {
  gridShape(r.grid, 9, 9);
  histogram(r.grid, 9);
  assert.equal(components(r.grid, true).length, 1);
  assert.equal(product(components(r.grid, false)), r.answer);
  assert.deepEqual([...r['hook-digits']].sort((a, b) => a - b), [1, 2, 3, 4, 5, 6, 7, 8, 9]);
  assert.equal(r.orientations.length, 9);
  let a = 0, b = 0;
  for (let k = 0; k < 9; k++) {
    const o = r.orientations[k], n = 9 - k, digit = r['hook-digits'][k];
    assert.ok([0, 1, 2, 3].includes(o));
    const top = [0, 3].includes(o), left = [0, 1].includes(o);
    const row = top ? a : a + n - 1, col = left ? b : b + n - 1;
    const indices = new Set();
    for (let i = a; i < a + n; i++) indices.add(i * 9 + col);
    for (let j = b; j < b + n; j++) indices.add(row * 9 + j);
    let count = 0;
    for (const i of indices) {
      const v = r.grid[Math.floor(i / 9)][i % 9];
      assert.ok(v === 0 || v === digit);
      if (v) count++;
    }
    assert.equal(count, digit);
    a += Number(top);
    b += Number(left);
  }
  if (square) noSquares(r.grid);
}

function checkRegions(g, regions, target) {
  const sums = new Map();
  regions.forEach((row, i) => row.forEach((region, j) => sums.set(region, (sums.get(region) ?? 0) + g[i][j])));
  for (const total of sums.values()) assert.equal(total, target);
}

function knightPath(g) {
  const n = g.length, length = Math.max(...g.flat()), positions = [];
  gridShape(g, n, length);
  for (let k = 1; k <= length; k++) {
    const cells = g.flat().flatMap((x, i) => x === k ? [i] : []);
    assert.equal(cells.length, 1);
    positions.push([Math.floor(cells[0] / n), cells[0] % n]);
  }
  positions.slice(1).forEach(([a, b], i) => {
    const [r, c] = positions[i];
    assert.deepEqual([Math.abs(a - r), Math.abs(b - c)].sort(), [1, 2]);
  });
  return length;
}

const cases = [
  ['y2018m08', '2018-08-hooks-4', 6000],
  ['y2019m03', '2019-03-twenty-four-seven-2-by-2', 8150],
  ['y2019m06', '2019-06-hooks-5', 78125],
  ['y2019m08', '2019-08-knight-moves-3', 144],
  ['y2019m11', '2019-11-hooks-6', 10000],
  ['y2020m12', '2020-12-twenty-four-seven-2-by-2-2', 8520],
  ['y2021m02', '2021-02-hooks-7', 2200],
  ['y2021m09', '2021-09-knight-moves-4', 14820],
  ['y2022m01', '2022-01-hooks-8', 680],
  ['y2022m06', '2022-06-block-party-4', 24405360],
  ['y2023m02', '2023-02-twenty-four-seven-four-in-one', 74649600],
];

for (const [name, id, answer] of cases) {
  test(`${id}: real search and independent complete constraint verification`, { timeout: 700000 }, async () => {
    const module = await import(`../dist/puzzles/${name}.js`);
    const data = (key) => cljToJs(module[key]);
    const r = await runModuleWithRecovery(name, 660000, 3);
    assert.equal(r.status, 'solved', JSON.stringify(r));
    assert.equal(r.info.id, id);
    assert.equal(r.answer, answer);
    if (['y2018m08', 'y2019m06', 'y2019m11', 'y2021m02', 'y2022m01'].includes(name)) {
      checkHooks(r, name !== 'y2018m08');
      if (name !== 'y2022m01') assert.deepEqual(r['hook-digits'], [9, 8, 7, 6, 5, 4, 3, 2, 1]);
    }
    if (name === 'y2018m08') {
      for (let i = 0; i < 9; i++) {
        assert.equal(sum(runs(r.grid[i]).map(product)), data('rows')[i]);
        assert.equal(sum(runs(column(r.grid, i)).map(product)), data('cols')[i]);
      }
    } else if (['y2019m03', 'y2020m12'].includes(name)) {
      assert.equal(r.grids.length, 4);
      r.grids.forEach((grid, k) => {
        checkTwenty(grid);
        assert.equal(components(grid, true).length, 1);
        givens(grid, data('grids')[k]);
        visibility(grid, data('views')[k]);
      });
      assert.equal(sum(r.grids[0].flat().map((_, i) => sum(r.grids.map((g) => g.flat()[i])) ** 2)), answer);
    } else if (name === 'y2019m06') {
      data('clues').forEach((side, s) => side.forEach((x, k) => {
        if (x) assert.equal(sum(runs(sideLine(r.grid, (s + 2) % 4, k))[0]), x);
      }));
    } else if (name === 'y2019m08') {
      knightPath(r.grid);
      let rotated = r.grid;
      data('clues').forEach((side) => {
        side.forEach((x, k) => { if (x) assert.equal(rotated[k].find(Boolean), x); });
        rotated = ccw(rotated);
      });
      assert.deepEqual(r.checks['solution-counts'], [[37, 12], [38, 6], [39, 17], [40, 23], [41, 28],
        [42, 15], [43, 20], [44, 10], [45, 7], [46, 0]]);
      assert.equal(product(components(r.grid, false)), answer);
      assert.equal(r.checks['globally-minimal'], true);
    } else if (name === 'y2019m11') {
      let rotated = r.grid;
      for (let side = 0; side < 4; side++) {
        rotated.forEach((row, k) => {
          const nums = runs(row).map((digits) => Number(digits.join('')));
          if (data('red')[side][k]) assert.equal(nums.reduce(gcd, 0), data('red')[side][k]);
          if (data('black')[side][k]) assert.equal(product(nums), data('black')[side][k]);
        });
        rotated = clockwise(rotated);
      }
    } else if (['y2021m02', 'y2022m01'].includes(name)) {
      checkRegions(r.grid, data('regions'), 15);
      if (name === 'y2021m02') { assert.equal(r.grid[2][4], 4); assert.equal(r.grid[6][4], 5); }
      else assert.equal(r.grid[0][2], 8);
    } else if (name === 'y2021m09') {
      assert.equal(knightPath(r.grid), 50);
      givens(r.grid, data('givens'));
      checkRegions(r.grid, data('regions'), 75);
      assert.equal(sum(r.grid.map((row) => Math.max(...row) ** 2)), answer);
      assert.deepEqual(r.checks['candidate-lengths'], [50]);
    } else if (name === 'y2022m06') {
      gridShape(r.grid, 10, 10);
      givens(r.grid, data('givens'));
      const regions = data('regions'), groups = new Map();
      regions.forEach((row, i) => row.forEach((region, j) => {
        if (!groups.has(region)) groups.set(region, []);
        groups.get(region).push(r.grid[i][j]);
      }));
      for (const values of groups.values()) assert.deepEqual(values.sort((a, b) => a - b), values.map((_, i) => i + 1));
      r.grid.forEach((row, i) => row.forEach((v, j) => {
        const distances = r.grid.flatMap((other, a) => other.flatMap((w, b) =>
          w === v && (a !== i || b !== j) ? [Math.abs(i - a) + Math.abs(j - b)] : []));
        assert.equal(Math.min(...distances), v);
      }));
      assert.equal(sum(r.grid.map(product)), answer);
    } else if (name === 'y2023m02') {
      gridShape(r.grid, 12, 7);
      givens(r.grid, data('givens'));
      for (const a of [0, 5]) for (const b of [0, 5]) checkTwenty(r.grid.slice(a, a + 7).map((row) => row.slice(b, b + 7)));
      noSquares(r.grid);
      visibility(r.grid, data('blue'), true);
      assert.equal(components(r.grid, true).length, 1);
      assert.equal(product(components(r.grid, false)), answer);
    }
  });
}
