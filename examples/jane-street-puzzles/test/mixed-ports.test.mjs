import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile, writeFile } from 'node:fs/promises';
import { compile } from '@thinking-functionally/kiso/compiler';
import { cljToJs, keyword, vector } from '@thinking-functionally/kiso/runtime';
import { runModule } from '../scripts/runner.mjs';

const names = ['y2020m02', 'y2020m08', 'y2021m04', 'y2021m05', 'y2021m12',
  'y2022m03', 'y2022m08', 'y2022m09', 'y2022m12', 'y2023m12'];
for (const name of ['mixed_helpers', ...names]) {
  const source = await readFile(new URL(`../src/puzzles/${name}.cljs`, import.meta.url), 'utf8');
  const { code } = compile(source, { filename: `puzzles/${name}.cljs`, target: 'js' });
  await writeFile(new URL(`../dist/puzzles/${name}.js`, import.meta.url), code);
}
const modules = {};
const results = {};
for (const name of names) {
  modules[name] = await import(`../dist/puzzles/${name}.js`);
  results[name] = await runModule(name, 60000);
  assert.ok(['solved', 'given-solution', 'approximate'].includes(results[name].status),
    `${name}: ${JSON.stringify(results[name])}`);
}
const inputs = JSON.parse(await readFile(new URL('../data/reference-inputs.json', import.meta.url), 'utf8'));
const referenceText = path => readFile(new URL(`../docs/reference/jane-street-puzzles/${path}`, import.meta.url), 'utf8');
const close = (a, b, tolerance = 1e-10) => assert.ok(Math.abs(a - b) < tolerance, `${a} != ${b}`);

test('Single Cross: full solve, angular quadrature, global monotonic branches and seeded simulation', () => {
  const p = modules.y2020m02, result = results.y2020m02;
  assert.equal(result.answer.length, 1);
  close(result.answer.probability, 2 / Math.PI);
  for (const d of [0, 0.3, 0.9, 1, 1.05, 1.3, Math.SQRT2, 1.6, 2, 2.1, Math.sqrt(5), 3]) {
    let sum = 0;
    for (let i = 0; i < 20000; i++) {
      const angle = (i + 0.5) * Math.PI / 40000;
      const x = d * Math.cos(angle), y = d * Math.sin(angle);
      const zero = v => Math.max(0, 1 - v);
      const one = v => Math.max(0, 1 - Math.abs(v - 1));
      sum += one(x) * zero(y) + zero(x) * one(y);
    }
    close(p.probability(d), sum / 20000, 2e-8);
  }
  for (let i = 1; i < 100; i++) assert.ok(p.probability(i / 100) < p.probability((i + 1) / 100));
  for (let i = 100; i < 224; i++) assert.ok(p.probability(i / 100) >= p.probability((i + 1) / 100) - 1e-12);
  let seed = 41, hits = 0;
  const random = () => ((seed = (1664525 * seed + 1013904223) >>> 0) / 2 ** 32);
  for (let i = 0; i < 100000; i++) hits += p.num_crossings(1, random(), random(), 2 * Math.PI * random()) === 1;
  close(hits / 100000, 2 / Math.PI, 0.006);
  assert.equal(p.num_crossings_1d(-0.7, 0.2), 1);
});

test('Study and Ponder: every frozen ticker is searched in the literal, unnormalized text', async () => {
  const tickers = (await referenceText('2020/tickers.txt')).trim().split(/\r?\n/);
  assert.deepEqual(results.y2020m08.answer, tickers.filter(ticker => !inputs.studyText.includes(ticker)));
  assert.ok(results.y2020m08.answer.includes('SPGI'));
  assert.ok(inputs.studyText.includes('    '));
  assert.equal(results.y2020m08['ticker-count'], tickers.length);
});

function bracketDistribution(bracket) {
  let probabilities = bracket.map(() => 1);
  for (let size = 2; size <= bracket.length; size *= 2) {
    probabilities = probabilities.map((probability, index) => {
      const block = Math.floor(index / size) * size;
      const half = index < block + size / 2 ? block + size / 2 : block;
      let opponent = 0;
      for (let j = half; j < half + size / 2; j++) {
        opponent += probabilities[j] * bracket[j] / (bracket[index] + bracket[j]);
      }
      return probability * opponent;
    });
  }
  return probabilities;
}

test('Bracketology: all 16 original winners and all 120 swaps checked independently', () => {
  const result = results.y2021m04, bracket = cljToJs(modules.y2021m04.players);
  const original = bracketDistribution(bracket);
  result['original-probabilities'].forEach((entry, i) => close(entry.probability, original[i]));
  close(original.reduce((a, b) => a + b, 0), 1);
  assert.equal(result.swaps.length, 120);
  for (const entry of result.swaps) {
    const changed = bracket.map(seed => seed === entry.swap[0] ? entry.swap[1] : seed === entry.swap[1] ? entry.swap[0] : seed);
    close(entry.probability, bracketDistribution(changed)[changed.indexOf(2)]);
  }
  assert.deepEqual(result.answer.swap, [3, 16]);
  close(result.answer.before, 0.2160396878170165);
  close(result.answer.after, 0.2816191915195929);
  assert.equal(result.answer.after, Math.max(...result.swaps.map(entry => entry.probability)));
});

test('Past Tens: extraction is computed from all 104 records; band identification is explicitly manual', () => {
  const result = results.y2021m05;
  assert.equal(inputs.records.length, 104);
  const selected = inputs.records.filter((_, i) => i < 100 && i % 10 === 9);
  assert.deepEqual(result.extraction.records, selected);
  assert.equal(result.extraction.question, selected.map(([, album]) => album.split(/\s+/)[0]).join(' '));
  assert.equal(result.extraction.question, 'whats The band for the #1 1973 Song My Love');
  assert.equal(result.status, 'given-solution');
  assert.equal(result.answer, 'Paul McCartney & Wings');
});

test('Robot Archery: probability normalization, RK4 refinement and independent closed expression', () => {
  const result = results.y2021m12, probabilities = result.probabilities;
  assert.equal(result.status, 'approximate');
  for (const value of Object.values(probabilities)) assert.ok(value >= 0 && value <= 1);
  for (const n of [2, 3, 4]) close(Array.from({ length: n }, (_, i) => probabilities[`p${n}${i + 1}`]).reduce((a, b) => a + b), 1);
  const closed = -5 / 4 * (Math.cos(1) + Math.sin(1)) + Math.exp(-1) / 2
    + Math.exp(-0.5) * (Math.cos(Math.sqrt(3) / 2) + 5 / Math.sqrt(3) * Math.sin(Math.sqrt(3) / 2));
  close(result.answer, closed);
  assert.ok(result.checks['refinement-error'] < 1e-10);
  const coarse = cljToJs(modules.y2021m12.probabilities(modules.y2021m12.integrate(64)));
  const medium = cljToJs(modules.y2021m12.probabilities(modules.y2021m12.integrate(128)));
  assert.ok(Math.abs(coarse.p44 - closed) > 10 * Math.abs(medium.p44 - closed));
});

test('Hidden Warning: preserve all 17 given clue cases and the source raw/manual mismatch', () => {
  const result = results.y2022m03;
  assert.equal(result.rows.length, 17);
  assert.equal(result['raw-extraction'], result.rows.map(row => row[3]).join(''));
  assert.equal(result['raw-extraction'], 'BRIGETROL');
  assert.equal(result.answer, 'BRIDGETROLL');
  assert.notEqual(result.answer, result['raw-extraction']);
  assert.equal(result.status, 'given-solution');
});

test('New York Minute: simultaneous substitution, actual word paths and unused cell union', () => {
  const result = results.y2022m08;
  const substitutions = { c: 'd', m: 'c', μ: 'm', n: 'μ', p: 'n', f: 'p', a: 'f', z: 'a' };
  const grid = inputs.soup.map(row => [...row].map(c => substitutions[c] ?? c));
  assert.deepEqual(result.grid, grid);
  assert.equal(result.words.length, 24);
  const used = new Set();
  for (const entry of result.words) {
    assert.ok(entry.paths.length > 0, entry.word);
    for (const path of entry.paths) {
      assert.equal(path.map(([r, c]) => grid[r][c]).join(''), entry.word);
      const dr = path[1][0] - path[0][0], dc = path[1][1] - path[0][1];
      assert.ok(Math.abs(dr) <= 1 && Math.abs(dc) <= 1 && (dr || dc));
      path.forEach(([r, c], i) => {
        assert.deepEqual([r, c], [path[0][0] + i * dr, path[0][1] + i * dc]);
        used.add(`${r},${c}`);
      });
    }
  }
  const remaining = grid.flatMap((row, r) => row.filter((_, c) => !used.has(`${r},${c}`))).join('').toUpperCase();
  assert.equal(remaining, 'LITTLEITALY');
  assert.equal(result.answer, remaining);
  assert.equal(used.size, result['used-count']);
});

function pairPattern(word) {
  const letters = [...new Set(word)];
  if (!letters.every(c => [...word].filter(x => x === c).length === 2)) return null;
  return letters.map(c => word.lastIndexOf(c) - word.indexOf(c));
}

test('Pair Dance: all candidate lists checked against frozen dictionary, then exact multiset anagram', async () => {
  const result = results.y2022m09;
  const dictionary = (await referenceText('utils/words.txt')).trim().split(/\r?\n/);
  const grouped = new Map();
  for (const word of dictionary) {
    if (![6, 8, 10].includes(word.length)) continue;
    const key = JSON.stringify(pairPattern(word));
    if (!grouped.has(key)) grouped.set(key, []);
    grouped.get(key).push(word);
  }
  for (const row of result.rows) {
    assert.deepEqual(row.candidates, grouped.get(JSON.stringify(row.pattern)));
    assert.ok(row.candidates.includes(row.selected));
    assert.deepEqual(pairPattern(row.selected), row.pattern);
    assert.equal(row.valid, true);
  }
  assert.equal(result.extraction, 'pancchhenpea');
  const sorted = word => [...word].sort().join('');
  assert.deepEqual(result.anagrams, dictionary.filter(word => sorted(word) === sorted(result.extraction)));
  assert.deepEqual(result.anagrams, ['happenchance']);
  assert.deepEqual(result.answer, pairPattern(result.anagrams[0]));
  assert.deepEqual(result.answer, [7, 7, 1, 7, 4, 4]);
});

test('Die Agony: reconstruct fixed physical faces, verify every score and unique-visited sum', () => {
  const result = results.y2022m12, { path, die, step } = result.state, grid = result.grid;
  const permutations = { '0,1': [3, 2, 0, 1, 4, 5], '0,-1': [2, 3, 1, 0, 4, 5],
    '-1,0': [5, 4, 2, 3, 0, 1], '1,0': [4, 5, 2, 3, 1, 0] };
  const moves = path.slice(1).map(([r, c], i) => [r - path[i][0], c - path[i][1]]);
  const tilt = (faces, direction) => permutations[direction].map(i => faces[i]);
  let faces = [...die];
  for (const [dr, dc] of [...moves].reverse()) faces = tilt(faces, [-dr, -dc]);
  moves.forEach((move, i) => {
    assert.equal(Math.abs(move[0]) + Math.abs(move[1]), 1);
    faces = tilt(faces, move);
    const [r, c] = path[i], [nr, nc] = path[i + 1];
    assert.equal(grid[nr][nc], grid[r][c] + (i + 1) * faces[0]);
  });
  assert.deepEqual(faces, die);
  assert.deepEqual(path[0], [5, 0]);
  assert.deepEqual(path.at(-1), [0, 5]);
  assert.equal(step, moves.length);
  assert.equal(step, 32);
  assert.deepEqual(die, [7, 9, -3, 9, 5, -9]);
  const unique = new Set(path.map(String));
  assert.ok(unique.size < path.length, 'revisits must be allowed');
  const unvisited = grid.flatMap((row, r) => row.filter((_, c) => !unique.has(`${r},${c}`))).reduce((a, b) => a + b, 0);
  assert.equal(result.answer, unvisited);
  assert.equal(unvisited, 1935);
  assert.equal(result.checks['path-valid'], true);
  const p = modules.y2022m12;
  const zeroDie = vector(0, 0, 0, 0, 0, 0);
  assert.equal(p.move(vector(-1, 0), p.initial.assoc(keyword('die'), zeroDie)), null,
    'assigned zero is a known face, not an unknown face');
  for (const direction of [[0, 1], [0, -1], [-1, 0], [1, 0]]) {
    const forward = p.tilt(vector(...direction), zeroDie);
    assert.deepEqual(cljToJs(p.tilt(vector(...direction.map(x => -x)), forward)), [0, 0, 0, 0, 0, 0]);
  }
});

test('Hall of Mirrors 2: manual provenance and complete discrete reflection invariants', () => {
  const result = results.y2023m12, p = modules.y2023m12;
  assert.equal(result.status, 'given-solution');
  assert.equal(result.answer, "SEASON'S GREETINGS");
  assert.equal(result.steps.length, 2);
  assert.match(result.method, /no image, mirror grid/);
  for (let axis = 0; axis < 8; axis++) {
    for (let incoming = 0; incoming < 8; incoming++) {
      const outgoing = p.reflect_direction(incoming, axis);
      assert.equal((outgoing + incoming) % 8, (2 * axis) % 8);
      assert.equal(p.reflect_direction(outgoing, axis), incoming);
    }
  }
});
