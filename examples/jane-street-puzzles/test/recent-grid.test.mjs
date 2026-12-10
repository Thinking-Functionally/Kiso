import assert from 'node:assert/strict';
import test from 'node:test';
import { cljToJs, jsToClj } from '@thinking-functionally/kiso/runtime';
import { runModuleWithRecovery } from '../scripts/runner.mjs';

const sum = (xs) => xs.reduce((a, b) => a + b, 0);
const digits = (n) => String(n).padStart(9, '0').split('').map(Number);
const number = (row) => row.reduce((n, d) => 10 * n + d, 0);
const gcd = (a, b) => b ? gcd(b, a % b) : a;
const unique = (xs) => new Set(xs).size === xs.length;
const solve = async (name, budget = 180000) => {
  const result = await runModuleWithRecovery(name, budget, 3);
  assert.ok(['solved', 'given-solution'].includes(result.status), JSON.stringify(result));
  assert.equal(result.info.id.slice(0, 7).replace('-', ''), name.slice(1).replace('m', ''));
  for (const [key, value] of Object.entries(result.checks ?? {})) {
    if (typeof value === 'boolean') assert.equal(value, true, key);
  }
  return result;
};

function orientations(shape) {
  const forms = new Map();
  for (let flip = 0; flip < 2; flip++) for (let rotation = 0; rotation < 4; rotation++) {
    const coords = shape.map(([r, c]) => {
      if (flip) r = -r;
      for (let k = 0; k < rotation; k++) [r, c] = [-c, r];
      return [r, c];
    });
    const mr = Math.min(...coords.map(([r]) => r));
    const mc = Math.min(...coords.map(([, c]) => c));
    const normalized = coords.map(([r, c]) => [r - mr, c - mc]).sort(([a, b], [c, d]) => a - c || b - d);
    forms.set(JSON.stringify(normalized), normalized);
  }
  return [...forms.values()];
}

function checkFShapes(grid) {
  const covered = new Set();
  for (let k = 1; k <= 3; k++) {
    const shape = [];
    for (const [r, c] of [[0, 0], [0, 1], [1, 1], [1, 2], [2, 1]]) {
      for (let a = 0; a < k; a++) for (let b = 0; b < k; b++) shape.push([r * k + a, c * k + b]);
    }
    for (const form of orientations(shape)) {
      const height = 1 + Math.max(...form.map(([r]) => r));
      const width = 1 + Math.max(...form.map(([, c]) => c));
      for (let r = 0; r <= 17 - height; r++) for (let c = 0; c <= 17 - width; c++) {
        if (form.every(([a, b]) => grid[r + a][c + b] === k)) {
          for (const [a, b] of form) covered.add((r + a) * 17 + c + b);
        }
      }
    }
  }
  grid.flat().forEach((value, i) => { if (value) assert.ok(covered.has(i), `uncovered ${i}`); });
}

function zeroAreas(grid) {
  const remaining = new Set(grid.flatMap((row, r) => row.flatMap((v, c) => v ? [] : [r * 17 + c])));
  const areas = [];
  while (remaining.size) {
    const stack = [remaining.values().next().value];
    remaining.delete(stack[0]);
    let area = 0;
    while (stack.length) {
      const i = stack.pop(), r = Math.floor(i / 17), c = i % 17;
      area++;
      for (const [a, b] of [[r - 1, c], [r + 1, c], [r, c - 1], [r, c + 1]]) {
        const j = a * 17 + b;
        if (a >= 0 && a < 17 && b >= 0 && b < 17 && remaining.delete(j)) stack.push(j);
      }
    }
    areas.push(area);
  }
  return areas.sort((a, b) => a - b);
}

test('2024-01: actual CSP grid satisfies every F, row, column, region and zero-area constraint', { timeout: 240000 }, async () => {
  const result = await solve('y2024m01', 230000);
  const p = await import('../dist/puzzles/y2024m01.js');
  const regions = cljToJs(p.regions);
  const { grid } = result;
  assert.equal(grid.length, 17);
  for (const row of grid) {
    assert.equal(row.length, 17);
    assert.ok(row.every((d) => Number.isInteger(d) && d >= 0 && d <= 3));
  }
  const rows = grid.map(sum), cols = grid[0].map((_, c) => sum(grid.map((row) => row[c])));
  assert.deepEqual(rows, [14, 24, 24, 39, 43, 39, 22, 23, 29, 28, 34, 36, 29, 26, 26, 24, 20]);
  assert.deepEqual(cols, [13, 20, 22, 28, 30, 36, 35, 39, 49, 39, 39, 22, 23, 32, 23, 17, 13]);
  const totals = Array(20).fill(0);
  grid.forEach((row, r) => row.forEach((d, c) => { totals[regions[r][c]] += d; }));
  assert.deepEqual(totals, Array(20).fill(24));
  checkFShapes(grid);
  const areas = zeroAreas(grid);
  assert.deepEqual([...result.areas].sort((a, b) => a - b), areas);
  assert.equal(areas.reduce((a, b) => a * b, 1), result.answer);
  assert.equal(result.answer, 346816512);
  assert.deepEqual(cljToJs(p.sum_options()), [23, 24]);
});

function existsWord(grid, name) {
  const word = name.replaceAll(' ', '').toUpperCase(), n = grid.length;
  let frontier = new Set();
  for (let i = 0; i < n * n; i++) frontier.add(`${i}:${grid[Math.floor(i / n)][i % n] === word[0] ? 0 : 1}`);
  for (const letter of word.slice(1)) {
    const next = new Set();
    for (const state of frontier) {
      const [i, errors] = state.split(':').map(Number), r = Math.floor(i / n), c = i % n;
      for (let dr = -1; dr <= 1; dr++) for (let dc = -1; dc <= 1; dc++) {
        if ((!dr && !dc) || r + dr < 0 || r + dr >= n || c + dc < 0 || c + dc >= n) continue;
        const e = errors + Number(grid[r + dr][c + dc] !== letter);
        if (e <= 1) next.add(`${(r + dr) * n + c + dc}:${e}`);
      }
    }
    frontier = next;
  }
  return frontier.size > 0;
}

test('2024-06: manual board scored by exhaustive wordsearch, including all negative states', { timeout: 180000 }, async () => {
  const result = await solve('y2024m06');
  assert.equal(result.status, 'given-solution');
  assert.equal(result.answer, 'tsholecalisnidnerofowylsi');
  assert.equal(result.states.length, 50);
  let points = 0;
  for (const { state, population, exists, path } of result.states) {
    assert.equal(exists, existsWord(result.grid, state), state);
    if (!exists) { assert.equal(path, null); continue; }
    points += population;
    const word = state.replaceAll(' ', '').toUpperCase();
    assert.equal(path.length, word.length);
    let errors = 0;
    path.forEach((i, k) => {
      assert.ok(i >= 0 && i < 25);
      errors += Number(result.grid[Math.floor(i / 5)][i % 5] !== word[k]);
      if (k) {
        const a = path[k - 1];
        assert.ok(i !== a && Math.abs(Math.floor(i / 5) - Math.floor(a / 5)) <= 1 && Math.abs(i % 5 - a % 5) <= 1);
      }
    });
    assert.ok(errors <= 1);
  }
  assert.equal(result.points, points);
  assert.ok(points > 165379868);
  const p = await import('../dist/puzzles/y2024m06.js');
  // Reusing a cell and using the single substitution are both required here.
  assert.equal(existsWord(['AB', 'CD'], 'AXABA'), true);
  assert.equal(existsWord(['AB', 'CD'], 'XYZ'), false);
  assert.equal(cljToJs(p.find_state(jsToClj(['AB', 'CD']), 'AXABA')).length, 5);
});

function knightScore(triple, grid, path) {
  const value = (i) => triple[grid[Math.floor(i / 6)][i % 6]];
  return path.slice(1).reduce((score, i, k) => value(path[k]) === value(i) ? score + value(i) : score * value(i), value(path[0]));
}

function knightPossible(triple, grid, start, end) {
  const values = grid.flat().map((region) => triple[region]);
  const edges = Array.from({ length: 36 }, (_, i) =>
    Array.from({ length: 36 }, (_, j) => j).filter((j) => {
      const dr = Math.abs(Math.floor(i / 6) - Math.floor(j / 6)), dc = Math.abs(i % 6 - j % 6);
      return dr * dc === 2;
    }));
  const distance = Array(36).fill(Infinity), queue = [end];
  distance[end] = 0;
  for (const i of queue) for (const j of edges[i]) if (!Number.isFinite(distance[j])) {
    distance[j] = distance[i] + 1;
    queue.push(j);
  }
  const visited = new Uint8Array(36);
  visited[start] = 1;
  function visit(i, length, score) {
    if (score > 2024) return false;
    if (i === end) return score === 2024;
    if (length + distance[i] > 15) return false;
    for (const j of edges[i]) if (!visited[j]) {
      visited[j] = 1;
      const found = visit(j, length + 1, values[i] === values[j] ? score + values[j] : score * values[j]);
      visited[j] = 0;
      if (found) return true;
    }
    return false;
  }
  return visit(start, 1, values[start]);
}

test('2024-10: minimum triple and both real simple knight paths score 2024', { timeout: 180000 }, async () => {
  const result = await solve('y2024m10');
  const p = await import('../dist/puzzles/y2024m10.js');
  const grid = cljToJs(p.grid);
  assert.deepEqual(result.triple, [1, 3, 2]);
  assert.equal(result['minimum-sum'], 6);
  for (const [path, start, end] of [[result.blue, 0, 35], [result.red, 30, 5]]) {
    assert.equal(path[0], start);
    assert.equal(path.at(-1), end);
    assert.ok(path.length <= 15 && unique(path));
    for (let k = 1; k < path.length; k++) {
      const a = path[k - 1], b = path[k];
      assert.ok(a >= 0 && a < 36 && b >= 0 && b < 36);
      assert.deepEqual([Math.abs(Math.floor(a / 6) - Math.floor(b / 6)), Math.abs(a % 6 - b % 6)].sort(), [1, 2]);
    }
    assert.equal(knightScore(result.triple, grid, path), 2024);
  }
  const label = (i) => `${'abcdef'[i % 6]}${6 - Math.floor(i / 6)}`;
  assert.equal(result.answer, [...result.triple, ...result.red.map(label), ...result.blue.map(label)].join(','));
  for (let a = 1; a < 4; a++) for (let b = 1; b < 4; b++) for (let c = 1; c < 4; c++) {
    if (a + b + c >= result['minimum-sum']) continue;
    assert.equal(knightPossible([a, b, c], grid, 0, 35) && knightPossible([a, b, c], grid, 30, 5), false,
      `smaller triple ${a},${b},${c} has two paths`);
  }
});

function divisors(n) {
  const ds = [];
  for (let d = 1; d * d <= n; d++) if (n % d === 0) {
    ds.push(d);
    if (d * d !== n) ds.push(n / d);
  }
  return ds;
}

function rowDomains(o, g, clues) {
  const rows = [];
  for (let n = g; n <= 987654320; n += g) {
    const row = digits(n);
    if (unique(row) && !row.includes(o)) rows.push(row);
  }
  return clues.map((given) => rows.filter((row) => given.every((d, c) => d < 0 || d === row[c])));
}

function sudokuPossible(domains, placed = []) {
  if (!domains.length) return true;
  const compatible = (r, row) => placed.every(([s, other]) =>
    row.every((d, c) => d !== other[c]) &&
    (Math.floor(r / 3) !== Math.floor(s / 3) ||
      row.every((d, c) => !other.slice(3 * Math.floor(c / 3), 3 * Math.floor(c / 3) + 3).includes(d))));
  const filtered = domains.map(([r, rows]) => [r, rows.filter((row) => compatible(r, row))]).sort((a, b) => a[1].length - b[1].length);
  const [r, rows] = filtered[0];
  return rows.some((row) => sudokuPossible(filtered.slice(1), [...placed, [r, row]]));
}

test('2025-01: true maximum GCD, complete higher-candidate exclusion, zeros, clues and all 27 units', { timeout: 180000 }, async () => {
  const result = await solve('y2025m01');
  const p = await import('../dist/puzzles/y2025m01.js');
  const clues = cljToJs(p.input_grid), { grid, omitted, rows } = result;
  assert.equal(result.answer, 12345679);
  assert.equal(result.optimal, true);
  const units = [...grid, ...grid[0].map((_, c) => grid.map((row) => row[c]))];
  for (let r = 0; r < 9; r += 3) for (let c = 0; c < 9; c += 3) units.push(grid.slice(r, r + 3).flatMap((row) => row.slice(c, c + 3)));
  const alphabet = Array.from({ length: 10 }, (_, d) => d).filter((d) => d !== omitted);
  assert.equal(units.length, 27);
  for (const unit of units) assert.deepEqual([...unit].sort(), alphabet);
  clues.forEach((row, r) => row.forEach((d, c) => { if (d >= 0) assert.equal(grid[r][c], d); }));
  assert.deepEqual(rows, grid.map(number));
  assert.equal(rows.reduce(gcd), result.answer);
  assert.ok(grid.some((row) => row[0] === 0), 'leading zero must be retained in the grid');
  for (const n of rows) assert.equal(n % result.answer, 0);
  const larger = [];
  for (let o = 0; o < 10; o++) if (![0, 2, 5].includes(o)) {
    for (const g of divisors(111111111 * (45 - o))) if (g > result.answer && g <= 98765432) larger.push([o, g]);
  }
  for (const [o, g] of larger) {
    assert.ok(result.excluded.some((item) => item.omitted === o && item.gcd === g), `unproven candidate ${o},${g}`);
    const domains = rowDomains(o, g, clues);
    assert.equal(sudokuPossible(domains.map((rs, r) => [r, rs])), false, `larger GCD ${g} is feasible`);
  }
  assert.deepEqual(cljToJs(p.decimal_row(12345678)), [0, 1, 2, 3, 4, 5, 6, 7, 8]);
});

test('2025-02: all 28 letter multisets, both extracted messages, twelve films and explicit source correction', async () => {
  const result = await solve('y2025m02');
  assert.equal(result.status, 'given-solution');
  assert.equal(result.answer, 'John Williams');
  assert.equal(result.clue, 'FILMCOMPOSERJW');
  const sorted = (word) => [...word].sort().join('');
  for (const [rows, top] of [[result.top, true], [result.bottom, false]]) {
    assert.deepEqual(rows.map((r) => r.number), Array.from({ length: 14 }, (_, i) => i + 1));
    for (const { word, anagram, extra } of rows) {
      assert.equal(extra.length, 1);
      assert.equal(top ? sorted(word) : sorted(anagram), top ? sorted(anagram + extra) : sorted(word + extra));
    }
    assert.equal(rows.map((r) => r.extra).join(''), 'FILMCOMPOSERJW');
  }
  assert.deepEqual(result.titles, [
    'FIDDLER on the ROOF', 'STAR WARS', 'CLOSE ENCOUNTERS of the THIRD KIND',
    'The EMPIRE STRIKES BACK', 'RAIDERS of the LOST ARK',
    'INDIANA JONES and the LAST CRUSADE', 'HOME ALONE', 'JURASSIC PARK',
    "SCHINDLER'S LIST", 'MINORITY REPORT', 'WAR of the WORLDS', 'MEMOIRS of a GEISHA',
  ]);
  assert.equal(result['reference-corrections'][0]['source-anagram'], 'ROCK');
  assert.equal(result['reference-corrections'][0].anagram, 'ARK');
});
