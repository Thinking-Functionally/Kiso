import test, { before } from 'node:test';
import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { compile } from '@thinking-functionally/kiso/compiler';
import { cljToJs, jsToClj } from '@thinking-functionally/kiso/runtime';
import { runModuleWithRecovery } from '../scripts/runner.mjs';
import { root } from '../scripts/build.mjs';

const owned = ['middle_constraints', 'y2022m02', 'y2022m04', 'y2022m10', 'y2023m06', 'y2023m07'];
before(async () => {
  for (const name of owned) {
    const source = await readFile(`${root}/src/puzzles/${name}.cljs`, 'utf8');
    const output = compile(source, { filename: `puzzles/${name}.cljs`, target: 'js' });
    await writeFile(`${root}/dist/puzzles/${name}.js`, output.code);
  }
});

const sum = (xs) => xs.reduce((a, b) => a + b, 0);
const gcd = (a, b) => b ? gcd(b, a % b) : a;
function neighbours(i, rows, cols) {
  const r = Math.floor(i / cols), c = i % cols;
  return [[r - 1, c], [r + 1, c], [r, c - 1], [r, c + 1]]
    .filter(([a, b]) => a >= 0 && a < rows && b >= 0 && b < cols).map(([a, b]) => a * cols + b);
}
function components(cells, adjacent) {
  const unseen = new Set(cells), result = [];
  while (unseen.size) {
    const queue = [unseen.values().next().value], part = [];
    unseen.delete(queue[0]);
    while (queue.length) {
      const i = queue.pop();
      part.push(i);
      for (const j of adjacent(i)) if (unseen.delete(j)) queue.push(j);
    }
    result.push(part);
  }
  return result;
}
async function solved(name, budget = 180000) {
  const result = await runModuleWithRecovery(name, budget, 3);
  assert.equal(result.status, 'solved', JSON.stringify(result));
  assert.equal(result.info.id.slice(0, 7).replace('-', 'm'), name.slice(1));
  return result;
}
function wordle(word, target) {
  const colors = [...word].map((c, i) => c === target[i] ? 2 : 0), remaining = {};
  [...target].forEach((c, i) => { if (!colors[i]) remaining[c] = (remaining[c] ?? 0) + 1; });
  [...word].forEach((c, i) => {
    if (!colors[i] && remaining[c]) { colors[i] = 1; remaining[c]--; }
  });
  return colors;
}
function respects(guess, colors, later) {
  for (let j = 0; j < 5; j++) {
    const c = guess[j];
    if ((colors[j] === 2) !== (later[j] === c)) return false;
    if (colors[j] === 2) continue;
    const required = [...guess].filter((v, k) => v === c && colors[k]).length;
    const actual = [...later].filter((v) => v === c).length;
    const hasGray = [...guess].some((v, k) => v === c && !colors[k]);
    if (actual < required || (hasGray && actual !== required)) return false;
  }
  return true;
}

test('2022-02 full dictionary search obeys duplicate-aware feedback for every later guess', async () => {
  const result = await solved('y2022m02');
  const words = (await readFile(`${root}/docs/reference/jane-street-puzzles/utils/eldrow_wordlist.csv`, 'utf8')).trim().split(/\s+/);
  const dictionary = new Set(words), chain = result.answer, target = chain.at(-1);
  assert.equal(chain.length, 16);
  assert.equal(new Set(chain).size, 16);
  assert.deepEqual(chain.slice(-7), words.filter((w) => /^.OWER$/.test(w)));
  chain.forEach((guess, i) => {
    assert.ok(dictionary.has(guess));
    const colors = wordle(guess, target);
    assert.deepEqual(result.feedback[i], colors);
    chain.slice(i + 1).forEach((later) => assert.ok(respects(guess, colors, later), `${guess} -> ${later}`));
  });
  const port = await import('../dist/puzzles/y2022m02.js');
  for (const guess of ['QUEUE', 'QUEER', 'WOOER', 'TOWER']) {
    assert.deepEqual(cljToJs(port.feedback(guess, 'TOWER')), wordle(guess, 'TOWER'));
  }
});

test('Almost Magic global PB cost identity is exact coefficient-by-coefficient', async () => {
  const port = await import('../dist/puzzles/y2022m04.js');
  const corners = [[0, 1], [2, 0], [3, 2], [1, 3]];
  const lines = corners.flatMap((corner) => cljToJs(port.lines(jsToClj(corner))));
  const coefficients = cljToJs(port.cost_coefficients);
  const active = new Set(corners.flatMap((corner) => cljToJs(port.square_cells(jsToClj(corner)))));
  const centers = new Set(corners.map(([r, c]) => (r + 1) * 6 + c + 1));
  assert.equal(coefficients.length, 32);
  for (let k = 0; k < 4; k++) assert.equal(sum(coefficients.slice(k * 8, k * 8 + 8)), 0);
  for (let i = 0; i < 36; i++) {
    const actual = sum(lines.map((line, j) => line.includes(i) ? coefficients[j] : 0));
    assert.equal(actual, Number(active.has(i)) - 7 * Number(centers.has(i)));
  }
});

test('2022-04 complete optimization proves 470 and independently validates all 32 magic lines', { timeout: 180000 }, async () => {
  const result = await solved('y2022m04', 150000), grid = result.grid;
  const corners = [[0, 1], [2, 0], [3, 2], [1, 3]], active = new Set();
  for (const [r, c] of corners) {
    const square = Array.from({ length: 3 }, (_, i) => grid[r + i].slice(c, c + 3));
    const lines = [...square.map(sum), ...[0, 1, 2].map((j) => sum(square.map((row) => row[j]))),
      sum([0, 1, 2].map((j) => square[j][j])), sum([0, 1, 2].map((j) => square[j][2 - j]))];
    assert.ok(Math.max(...lines) - Math.min(...lines) <= 1);
    for (let i = r; i < r + 3; i++) for (let j = c; j < c + 3; j++) active.add(i * 6 + j);
  }
  const values = [];
  grid.flat().forEach((v, i) => {
    assert.ok(Number.isInteger(v));
    if (active.has(i)) { assert.ok(v > 0 && v <= 60); values.push(v); }
    else assert.equal(v, 0);
  });
  assert.equal(new Set(values).size, values.length);
  assert.ok([grid[2][2], grid[2][3], grid[3][2]].every((v) => grid[3][3] < v));
  assert.equal(sum(values), 470);
  assert.equal(result.answer, 470);
  assert.equal(result.checks.optimal, true);
  assert.equal(result.checks['lower-bound'], 470);
  assert.equal(result.checks['upper-bound'], 470);
  assert.equal(result.checks['solver-status'], 'OPTIMAL');
  assert.equal(result.checks.executor, 'direct');
  assert.ok(!result.diagnostics?.includes('Cloud'));
});

test('2022-10 full four-board search validates degrees, visibility, noncrossing and global connectivity', async () => {
  const result = await solved('y2022m10');
  for (const p of result.puzzles) {
    const degree = p.islands.map(() => 0), graph = p.islands.map(() => []);
    p.edges.forEach(([a, b], e) => {
      const [r, c] = p.islands[a], [s, d] = p.islands[b], amount = p.bridges[e];
      assert.ok([0, 1, 2].includes(amount));
      assert.ok(r === s || c === d);
      assert.ok(!p.islands.some(([x, y]) =>
        (x === r && r === s && y > Math.min(c, d) && y < Math.max(c, d)) ||
        (y === c && c === d && x > Math.min(r, s) && x < Math.max(r, s))));
      degree[a] += amount; degree[b] += amount;
      if (amount) { graph[a].push(b); graph[b].push(a); }
    });
    p.edges.forEach(([a, b], e) => p.edges.slice(e + 1).forEach(([c, d], offset) => {
      if (!p.bridges[e] || !p.bridges[e + 1 + offset]) return;
      const [r, x] = p.islands[a], [s, y] = p.islands[b], [t, z] = p.islands[c], [u, w] = p.islands[d];
      const cross = (r === s && z === w && Math.min(t, u) < r && r < Math.max(t, u) && Math.min(x, y) < z && z < Math.max(x, y)) ||
        (x === y && t === u && Math.min(r, s) < t && t < Math.max(r, s) && Math.min(z, w) < x && x < Math.max(z, w));
      assert.equal(cross, false);
    }));
    assert.equal(components(p.islands.map((_, i) => i), (i) => graph[i]).length, 1);
    assert.deepEqual(degree.map((d, i) => d !== p.islands[i][2] ? i : -1).filter((i) => i >= 0), [p['wrong-island']]);
    assert.equal(degree[p['wrong-island']], p.correct);
  }
  assert.deepEqual(result.shape, [5, 4, 3, 1]);
  assert.deepEqual(result.precision, { numerator: 8640, denominator: 28561, decimal: '0.3025104' });
  assert.equal(result.answer, 8640 / 28561);
});

test('2023-06 full conditional hook search obeys every hook, run GCD, 2x2 and connectivity rule', async () => {
  const result = await solved('y2023m06'), grid = result.grid, flat = grid.flat();
  let top = 0, left = 0, bottom = 9, right = 9;
  for (const [orientation, digit] of result.configuration) {
    const up = orientation === 0 || orientation === 3, west = orientation < 2;
    const r = up ? top : bottom - 1, c = west ? left : right - 1;
    const cells = new Set([...Array.from({ length: right - left }, (_, j) => r * 9 + left + j),
      ...Array.from({ length: bottom - top }, (_, i) => (top + i) * 9 + c)]);
    const values = [...cells].map((i) => flat[i]);
    assert.ok(values.every((v) => v === 0 || v === digit));
    assert.equal(values.filter((v) => v === digit).length, digit);
    if (up) top++; else bottom--;
    if (west) left++; else right--;
  }
  const runGcd = (xs) => xs.join('').split('0').filter(Boolean).map(Number).reduce(gcd, 0);
  assert.deepEqual(grid.map(runGcd), [55, 1, 6, 1, 24, 3, 6, 7, 2]);
  assert.deepEqual(Array.from({ length: 9 }, (_, j) => runGcd(grid.map((row) => row[j]))), [5, 1, 6, 1, 8, 1, 22, 7, 8]);
  for (let i = 0; i < 8; i++) for (let j = 0; j < 8; j++) {
    assert.ok([grid[i][j], grid[i][j + 1], grid[i + 1][j], grid[i + 1][j + 1]].includes(0));
  }
  assert.equal(components(flat.flatMap((v, i) => v ? [i] : []), (i) => neighbours(i, 9, 9)).length, 1);
  const areas = components(flat.flatMap((v, i) => !v ? [i] : []), (i) => neighbours(i, 9, 9)).map((p) => p.length);
  assert.equal(areas.reduce((a, b) => a * b, 1), 15552);
  assert.equal(result.answer, 15552);
});

test('2023-07 real DFS validates every clue area, rectangular black and nonrectangular white component', async () => {
  const result = await solved('y2023m07'), grid = result.grid, flat = grid.flat();
  const reference = await readFile(`${root}/docs/reference/jane-street-puzzles/2023/2023-07-choco-banana.py`, 'utf8');
  const input = reference.split('nums: Nums = np.array([')[1].split('], dtype=')[0];
  const clues = [...input.matchAll(/\[([^\]]+)\]/g)].map((m) =>
    m[1].split(',').map((v) => v.trim() === 'z' ? 0 : Number(v.trim()))).flat();
  assert.equal(clues.length, 240);
  assert.equal(grid.length, 12);
  assert.ok(grid.every((row) => row.length === 20));
  assert.ok(flat.every((v) => v === 0 || v === 1));
  for (const color of [0, 1]) {
    for (const cells of components(flat.flatMap((v, i) => v === color ? [i] : []), (i) => neighbours(i, 12, 20))) {
      const rows = cells.map((i) => Math.floor(i / 20)), cols = cells.map((i) => i % 20);
      const rectangular = cells.length === (Math.max(...rows) - Math.min(...rows) + 1) * (Math.max(...cols) - Math.min(...cols) + 1);
      assert.equal(rectangular, color === 1);
      const digits = [...new Set(cells.map((i) => clues[i]).filter(Boolean))];
      assert.ok(digits.length <= 1);
      if (digits.length) assert.equal(cells.length, digits[0]);
    }
  }
  const answer = grid.map((row) => row.filter((v) => !v).length).reduce((a, b) => a * BigInt(b), 1n);
  assert.equal(answer, 809321103360n);
  assert.equal(BigInt(result.answer), answer);
  assert.ok(result.checks.nodes > 1);
});

test('Choco Banana search also solves fresh small inputs rather than returning a stored grid', async () => {
  const port = await import('../dist/puzzles/y2023m07.js');
  const singleton = cljToJs(port.solve_input(jsToClj([[1]])));
  assert.deepEqual(singleton.grid, [[1]]);
  const whiteL = cljToJs(port.solve_input(jsToClj([[3, 3], [3, 0]])));
  assert.deepEqual(whiteL.grid, [[0, 0], [0, 1]]);
  assert.equal(whiteL.answer, 2);
});
