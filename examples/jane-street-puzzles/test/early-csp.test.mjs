import test from 'node:test';
import assert from 'node:assert/strict';
import { cljToJs, jsToClj } from '@thinking-functionally/kiso/runtime';
import { runModuleWithRecovery } from '../scripts/runner.mjs';
import * as helper from '../dist/puzzles/early_csp.js';

const expected = {
  y2015m08: 276, y2016m03: 19675656, y2016m05: 17418240,
  y2017m04: 17280, y2017m11: 6647, y2018m02: 20736,
  y2018m06: 240, y2018m12: 210, y2019m04: 1105, y2019m09: 6092,
};
const sum = (xs) => xs.reduce((a, b) => a + b, 0);
const product = (xs) => xs.reduce((a, b) => a * b, 1);
const columns = (g) => g[0].map((_, j) => g.map((row) => row[j]));
const sorted = (xs) => [...xs].sort((a, b) => a - b);
const distinct = (xs) => assert.equal(new Set(xs).size, xs.length);
const indices = (n) => Array.from({ length: n * n }, (_, i) => i);
const coords = (n, i) => [Math.floor(i / n), i % n];
const adjacent = (n, i) => {
  const [r, c] = coords(n, i);
  return [[r + 1, c], [r - 1, c], [r, c + 1], [r, c - 1]]
    .filter(([a, b]) => a >= 0 && b >= 0 && a < n && b < n)
    .map(([a, b]) => a * n + b);
};
function components(g, occupied) {
  const n = g.length, xs = g.flat();
  const left = new Set(indices(n).filter((i) => Boolean(xs[i]) === occupied));
  const sizes = [];
  while (left.size) {
    const stack = [left.values().next().value];
    let size = 0;
    while (stack.length) {
      const i = stack.pop();
      if (!left.delete(i)) continue;
      size++;
      stack.push(...adjacent(n, i).filter((j) => left.has(j)));
    }
    sizes.push(size);
  }
  return sizes;
}
function noSquares(g) {
  for (let r = 0; r < g.length - 1; r++)
    for (let c = 0; c < g.length - 1; c++)
      assert.ok([g[r][c], g[r + 1][c], g[r][c + 1], g[r + 1][c + 1]].includes(0));
}
function multiplicities(g) {
  for (let d = 1; d <= g.length; d++)
    assert.equal(g.flat().filter((x) => x === d).length, d);
}
function givens(g, clues) {
  clues.flat().forEach((v, i) => { if (v) assert.equal(g.flat()[i], v); });
}
function regionGroups(regions) {
  return Array.from({ length: Math.max(...regions.flat()) + 1 }, (_, r) =>
    indices(regions.length).filter((i) => regions.flat()[i] === r));
}
function blockParty(g, regions, clues) {
  givens(g, clues);
  const n = g.length, xs = g.flat(), groups = regionGroups(regions);
  for (const cells of groups)
    assert.deepEqual(sorted(cells.map((i) => xs[i])), cells.map((_, i) => i + 1));
  for (const i of indices(n)) {
    const [a, b] = coords(n, i), k = xs[i];
    const distances = indices(n).filter((j) => j !== i && xs[j] === k)
      .map((j) => {
        const [c, d] = coords(n, j);
        return a === c || b === d ? Math.abs(a - c) + Math.abs(b - d) : Infinity;
      });
    assert.equal(Math.min(...distances), k, `nearest ${k} at ${a},${b}`);
  }
  return sum(groups.map((cells) => Math.max(...g.map((row, r) =>
    Number(row.filter((_, c) => cells.includes(r * n + c)).join(''))))));
}
function hooks(g, orientations) {
  const n = g.length;
  assert.equal(orientations.length, n);
  let r0 = 0, c0 = 0, r1 = n - 1, c1 = n - 1;
  orientations.forEach((o, k) => {
    assert.ok(Number.isInteger(o) && o >= 0 && o <= 3);
    const top = o === 0 || o === 3, left = o === 0 || o === 1;
    const r = top ? r0 : r1, c = left ? c0 : c1;
    for (let j = c0; j <= c1; j++) assert.ok([0, n - k].includes(g[r][j]));
    for (let i = r0; i <= r1; i++) assert.ok([0, n - k].includes(g[i][c]));
    if (top) r0++; else r1--;
    if (left) c0++; else c1--;
  });
  multiplicities(g);
}
function knight(g, length, givensList, regions) {
  const n = g.length, xs = g.flat();
  assert.deepEqual(sorted(xs.filter(Boolean)), Array.from({ length }, (_, i) => i + 1));
  for (const [i, v] of givensList) assert.equal(xs[i], v);
  for (let k = 1; k < length; k++) {
    const i = xs.indexOf(k), j = xs.indexOf(k + 1);
    const [a, b] = coords(n, i), [c, d] = coords(n, j);
    assert.deepEqual(sorted([Math.abs(a - c), Math.abs(b - d)]), [1, 2]);
    if (regions) assert.notEqual(regions.flat()[i], regions.flat()[j]);
  }
}
function transversal(g) {
  const n = g.length;
  function visit(r, used) {
    if (r === n) return 1;
    return Math.max(...g[r].map((x, c) => (used & (1 << c)) ? 0 :
      x * visit(r + 1, used | (1 << c))));
  }
  return visit(0, 0);
}
async function validate(name, result) {
  assert.equal(result.status, 'solved', JSON.stringify(result));
  assert.equal(result.answer, expected[name]);
  const p = await import(`../dist/puzzles/${name}.js`);
  const g = result.grid, n = g.length, xs = g.flat();
  assert.ok(g.every((row) => row.length === n));
  assert.ok(xs.every((x) => Number.isSafeInteger(x) && x >= 0));
  const value = (key) => cljToJs(p[key]);
  if (name === 'y2015m08') {
    const layout = value('layout');
    xs.forEach((x, i) => assert.ok(layout.flat()[i] === 0 ? x === 0 : x >= 1 && x <= 9));
    for (const [key, dr, dc] of [['across', 0, 1], ['down', 1, 0]]) {
      const labels = value(key);
      for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) {
        const target = labels[layout[r][c]];
        if (target === undefined) continue;
        const run = [];
        for (let a = r, b = c; a < n && b < n && layout[a][b]; a += dr, b += dc) run.push(g[a][b]);
        assert.ok(sum(run) === target || product(run) === target);
      }
    }
    assert.equal(sum(xs), result.answer);
  } else if (['y2017m11', 'y2019m09'].includes(name)) {
    assert.equal(blockParty(g, value('regions'), value('clues')), result.answer);
  } else if (name === 'y2016m03') {
    knight(g, 28, value('givens'));
    assert.deepEqual(g.map(sum), value('row_labels'));
    assert.deepEqual(columns(g).map(sum), value('col_labels'));
    for (let r = 0; r < n; r++) for (let c = 0; c < n; c++)
      assert.equal(Boolean(g[r][c]), Boolean(g[c][n - 1 - r]));
    assert.equal(Math.max(...[...g, ...columns(g)].map((line) => product(line.filter(Boolean)))), result.answer);
  } else if (name === 'y2017m04') {
    const regions = value('regions');
    knight(g, 60, value('givens'), regions);
    [...g, ...columns(g)].forEach((line) => assert.equal(line.filter(Boolean).length, 6));
    regionGroups(regions).forEach((cells) => assert.equal(cells.filter((i) => xs[i]).length, 5));
    assert.equal(product(components(g, false)), result.answer);
  } else if (name === 'y2016m05') {
    hooks(g, result.orientations);
    assert.deepEqual(g.map(sum), value('row_labels'));
    assert.deepEqual(columns(g).map(sum), value('col_labels'));
    assert.equal(transversal(g), result.answer);
  } else if (name === 'y2018m02') {
    hooks(g, result.orientations);
    noSquares(g);
    assert.equal(components(g, true).length, 1);
    const sides = [columns(g).map((row) => [...row].reverse()), g, columns(g), g.map((row) => [...row].reverse())];
    value('clues').forEach((side, s) => side.forEach((clue, i) => {
      if (clue) assert.equal(product(sides[s][i].filter(Boolean).slice(0, 2)), clue);
    }));
    assert.equal(product(components(g, false)), result.answer);
  } else if (name === 'y2018m06') {
    givens(g, value('clues'));
    multiplicities(g);
    [...g, ...columns(g)].forEach((line) => {
      assert.equal(sum(line), 20);
      assert.equal(line.filter(Boolean).length, 4);
    });
    noSquares(g);
    assert.equal(components(g, true).length, 1);
    assert.equal(product(components(g, false)), result.answer);
  } else if (name === 'y2019m04') {
    [...g, ...columns(g)].forEach((line) => assert.deepEqual(sorted(line), [1, 2, 3, 4, 5, 6, 7, 8, 9]));
    for (let a = 0; a < 3; a++) for (let b = 0; b < 3; b++)
      distinct(g.slice(a * 3, a * 3 + 3).flatMap((row) => row.slice(b * 3, b * 3 + 3)));
    const clues = value('clues');
    for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) {
      const d = clues[r][c];
      if (d) assert.ok([[r + d, c], [r - d, c], [r, c + d], [r, c - d]].some(([a, b]) => g[a]?.[b] === d));
    }
    assert.equal(sum(xs.map((x, i) => clues.flat()[i] ? x * x : 0)), result.answer);
  } else if (name === 'y2018m12') {
    [...g, ...columns(g)].forEach(distinct);
    const regions = value('regions'), groups = regionGroups(regions);
    const maxima = new Set();
    const actualCounts = new Map();
    groups.forEach((cells, r) => {
      const digits = sorted(cells.map((i) => xs[i]));
      distinct(digits);
      if (r === 15) assert.equal(digits.shift(), 1);
      const [a, b, ab] = digits;
      assert.ok(a >= 2 && b > a && b <= 6);
      assert.equal(a * b, ab);
      actualCounts.set(`${a},${b}`, (actualCounts.get(`${a},${b}`) ?? 0) + 1);
      maxima.add(cells.find((i) => xs[i] === ab));
    });
    for (const i of maxima) for (const j of adjacent(n, i)) assert.ok(!maxima.has(j));
    value('pairs').forEach((pair, i) => assert.equal(result['pair-counts'][i], actualCounts.get(pair.join(',')) ?? 0));
    assert.equal(sum([...maxima].map((i) => xs[i])), result.answer);
    assert.equal(result['lower-bound'], result.answer);
  }
}

test('area decomposition, connectivity and assignment helper edge cases', () => {
  assert.deepEqual(cljToJs(helper.areas([[0, 1], [1, 0]])), [1, 1]);
  assert.equal(helper.connected_p([[1, 0], [0, 1]]), false);
  assert.equal(helper.connected_p([[1, 1], [0, 1]]), true);
  assert.equal(helper.assignment_product(jsToClj([[1, 8], [7, 2]])), 56);
  assert.equal(helper.assignment_product(jsToClj([[0, 0], [2, 3]])), 0);
});

test('independent exhaustive counting relaxation proves Block Party 2 lower bound', async () => {
  const p = await import('../dist/puzzles/y2018m12.js');
  const pairs = cljToJs(p.pairs).map(([a, b]) => [a, b, a * b]).sort((a, b) => a[2] - b[2]);
  let best = Infinity;
  function visit(i, left, score, capacities) {
    if (!left) { best = Math.min(best, score); return; }
    if (i === pairs.length || score + left * pairs[i][2] >= best) return;
    const [a, b, ab] = pairs[i];
    for (let k = 0; k <= Math.min(left, capacities[a], capacities[b], capacities[ab]); k++) {
      const next = [...capacities];
      next[a] -= k; next[b] -= k; next[ab] -= k;
      visit(i + 1, left - k, score + k * ab, next);
    }
  }
  visit(0, 16, 0, Array(31).fill(7));
  assert.equal(best, 210);
});

for (const name of Object.keys(expected)) {
  test(`${name}: actual solve and independent full constraints`, {
    timeout: 310000,
  }, async () => {
    const result = await runModuleWithRecovery(name, 300000, 3);
    console.log(`${name}: ${result.status}, ${result.elapsedMs} ms`);
    await validate(name, result);
  });
}
