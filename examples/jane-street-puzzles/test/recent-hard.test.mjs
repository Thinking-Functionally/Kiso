import assert from 'node:assert/strict';
import test from 'node:test';
import { cljToJs, jsToClj } from '@thinking-functionally/kiso/runtime';
import { runModuleWithRecovery } from '../scripts/runner.mjs';
import * as nc4 from '../dist/puzzles/y2024m05.js';
import * as mirrors from '../dist/puzzles/y2025m03.js';
import * as nc5 from '../dist/puzzles/y2025m05.js';
import * as packing from '../dist/puzzles/y2025m06.js';
import * as hooks from '../dist/puzzles/y2025m09.js';
import * as box from '../dist/puzzles/y2025m11.js';

const sum = (xs) => xs.reduce((a, b) => a + b, 0);
const product = (xs) => xs.reduce((a, b) => a * b, 1);
const normalized = (x) => JSON.parse(JSON.stringify(x));
const names = ['y2024m05', 'y2025m03', 'y2025m05', 'y2025m06', 'y2025m09', 'y2025m11'];
const modules = [nc4, mirrors, nc5, packing, hooks, box];
const neighbours = (n, i) => [
  ...(i >= n ? [i - n] : []), ...(i < n * (n - 1) ? [i + n] : []),
  ...(i % n ? [i - 1] : []), ...(i % n < n - 1 ? [i + 1] : []),
];
function components(n, cells) {
  const remaining = new Set(cells), parts = [];
  while (remaining.size) {
    const todo = [remaining.values().next().value], part = [];
    remaining.delete(todo[0]);
    while (todo.length) {
      const i = todo.pop(); part.push(i);
      for (const j of neighbours(n, i)) if (remaining.delete(j)) todo.push(j);
    }
    parts.push(part);
  }
  return parts;
}
const words = (grid, black) => grid.map((row) => {
  const result = []; let word = [];
  for (const digit of [...row, black]) {
    if (digit === black) { if (word.length) result.push(word); word = []; }
    else word.push(digit);
  }
  return result;
});
const palindrome = (n) => String(n) === [...String(n)].reverse().join('');
function prime(n) {
  if (n < 2) return false;
  for (let d = 2; d * d <= n; d++) if (n % d === 0) return false;
  return true;
}
function primePower(n) {
  for (let p = 2; p * p <= n; p++) {
    if (n % p) continue;
    let remaining = n, exponent = 0;
    while (remaining % p === 0) { remaining /= p; exponent++; }
    return remaining === 1 && prime(p) && prime(exponent);
  }
  return false;
}
function fibonacci(n) {
  let a = 0, b = 1;
  while (b < n) [a, b] = [b, a + b];
  return b === n;
}
function arithmeticClue(version, row, digits) {
  const n = Number(digits.join(''));
  if (version === 4) return [
    () => Number.isInteger(Math.sqrt(n)), () => palindrome(n - 1),
    () => primePower(n), () => sum(digits) === 7, () => fibonacci(n),
    () => Number.isInteger(Math.sqrt(n)), () => n % 37 === 0,
    () => n % 23 === 0 && palindrome(n), () => product(digits) % 10 === 1,
    () => n % 88 === 0, () => palindrome(n + 1),
  ][row]();
  return [
    () => digits.length <= 6 && Number.isInteger(Math.sqrt(n)),
    () => product(digits) === 20, () => n % 13 === 0, () => n % 32 === 0,
    () => digits.length <= 7 && digits.every((d) => n % d === 0),
    () => product(digits) === 25,
    () => digits.length <= 7 && digits.every((d) => n % d === 0),
    () => n % 2 === 1 && palindrome(n), () => fibonacci(n),
    () => product(digits) === 2025, () => digits.length <= 3 && prime(n),
  ][row]();
}

test('all six ports expose real search APIs and exact reference metadata', () => {
  const ids = ['2024-05-number-cross-4', '2025-03-hall-of-mirrors-3',
    '2025-05-number-cross-5', '2025-06-some-ones-somewhere',
    '2025-09-hooks-11', '2025-11-shut-the-box'];
  modules.forEach((p, i) => {
    const info = cljToJs(p.info);
    assert.equal(info.id, ids[i]);
    assert.equal(info.category, 'constraint');
    assert.ok(info.description);
    assert.equal(typeof p.solve, 'function');
  });
});

test('Number Cross arithmetic predicates include carry-correct palindrome offsets', () => {
  assert.equal(nc4.row_valid_p(1, 1000), true);
  assert.equal(nc4.row_valid_p(1, 1222), true);
  assert.equal(nc4.row_valid_p(1, 1223), false);
  assert.equal(nc4.row_valid_p(10, 9998), true);
  for (const n of [4, 8, 27, 49, 3125]) assert.equal(nc4.prime_power_p(n), true);
  for (const n of [12, 16, 36, 81]) assert.equal(nc4.prime_power_p(n), false);
  assert.equal(nc5.row_valid_p(1, 11225), true);
  assert.equal(nc5.row_valid_p(5, 15115), true);
  assert.equal(nc5.row_valid_p(9, 33559), true);
  assert.equal(nc5.row_valid_p(4, 128), true);
  assert.equal(nc5.row_valid_p(4, 129), false);
});

test('laser path enumeration and exact products do not depend on supplied solutions', () => {
  assert.deepEqual(cljToJs(mirrors.entry(1, 0)), [-1, 9]);
  assert.deepEqual(normalized(cljToJs(mirrors.reflect(jsToClj([0, 1]), 1))), [-1, 0]);
  const paths = cljToJs(mirrors.paths(1, 0, 1));
  assert.ok(paths.length > 0);
  assert.equal(mirrors.ray_product(jsToClj([[0, -1], [0, 9], [10, 9]])), 100n);
  const long = Array.from({ length: 10 }, (_, i) => [i * 1000, 0]);
  assert.equal(mirrors.ray_product(jsToClj(long)), 1000n ** 9n);
});

test('square backtracking solves a newly omitted square and validates every input', () => {
  const fixed = cljToJs(packing.boards)[0];
  const result = cljToJs(packing.solve_board(jsToClj(fixed.slice(1))));
  assert.equal(result.squares.length, 45);
  assert.ok(result.squares.some(([r, c, size]) => r === 9 && c === 0 && size === 9));
  assert.throws(() => packing.solve_board(jsToClj([[0, 0, 9], [0, 0, 8]])), /Conflicting/);
});

test('pentomino placements are unique shapes, respect visibility, and cannot fill a 2 by 2', () => {
  const ps = cljToJs(hooks.placements());
  assert.ok(ps.length > 1000);
  assert.equal(ps.filter((p) => p.type === 3).length, 0);
  for (const p of ps) {
    assert.equal(new Set(p.cells).size, 5);
    assert.equal(components(9, p.cells).length, 1);
  }
});

test('cuboid surface transport is reversible, exact, and searches dimensions', () => {
  const state = [[1, 1, 14], [1, 0, 0], [0, 1, 0], [0, 0, 1]];
  const right = box.surface_step(jsToClj([2, 6, 7]), jsToClj(state), jsToClj([0, 1]));
  assert.deepEqual(cljToJs(box.surface_step(jsToClj([2, 6, 7]), right, jsToClj([0, -1]))), state);
  const across = cljToJs(box.surface_step(jsToClj([2, 6, 7]), jsToClj([[3, 1, 14], ...state.slice(1)]), jsToClj([0, 1])));
  assert.deepEqual(normalized(across), [[4, 1, 13], [0, 0, -1], [0, 1, 0], [1, 0, 0]]);
  assert.ok(cljToJs(box.dimensions_for(136)).some((d) => d.join() === '2,6,7'));
  assert.deepEqual(cljToJs(box.dimensions_for(135)), []);
});

function validateCross(result, p, black) {
  assert.equal(result.grid.length, 11);
  const regions = cljToJs(p.regions), grid = result.grid, flat = grid.flat();
  assert.ok(grid.every((row) => row.length === 11));
  assert.ok(flat.every((x) => Number.isInteger(x) && x >= black && x <= 9));
  for (let i = 0; i < 121; i++) {
    const r = Math.floor(i / 11), c = i % 11;
    if (flat[i] === black) {
      assert.ok(c !== 1 && c !== 9);
      for (const j of neighbours(11, i)) assert.notEqual(flat[j], black);
      if (c < 9) assert.notEqual(flat[i + 2], black);
    }
    for (const j of neighbours(11, i)) {
      const source = result['base-grid']?.flat() ?? flat;
      if (source[i] === black || source[j] === black) continue;
      assert.equal(source[i] === source[j], regions[r][c] === regions[Math.floor(j / 11)][j % 11]);
    }
  }
  const entries = words(grid, black);
  entries.forEach((row, i) => row.forEach((digits) => {
    assert.ok(digits.length >= 2 && digits[0] > 0);
    assert.equal(arithmeticClue(black === -1 ? 4 : 5, i, digits), true);
  }));
  const values = entries.flat().map((digits) => BigInt(digits.join('')));
  assert.equal(BigInt(result.answer), values.reduce((a, b) => a + b, 0n));
  if (black === 0) {
    assert.equal(new Set(values).size, values.length);
    const base = result['base-grid'].flat(), flows = result.flows.flat();
    assert.equal(sum(base), sum(flat));
    for (const [r, c] of cljToJs(nc5.highlighted)) {
      assert.ok(grid[r][c] > 0);
      assert.equal(grid[r][c], result['base-grid'][r][c]);
    }
    const dirs = [[0, 1], [-1, 0], [0, -1], [1, 0]];
    const received = Array(121).fill(0);
    flows.forEach((out, i) => {
      assert.equal(sum(out), flat[i] === 0 ? base[i] : 0);
      out.forEach((x, d) => {
        assert.ok(Number.isInteger(x) && x >= 0 && x <= 9);
        const r = Math.floor(i / 11) + dirs[d][0], c = i % 11 + dirs[d][1];
        if (r < 0 || r >= 11 || c < 0 || c >= 11) assert.equal(x, 0);
        else received[r * 11 + c] += x;
      });
    });
    flat.forEach((x, i) => assert.equal(x, x === 0 ? 0 : base[i] + received[i]));
  }
}

function validateMirrors(result) {
  const grid = result.grid, clues = cljToJs(mirrors.clues);
  const starts = [(k) => [k, -1], (k) => [-1, 9 - k], (k) => [9 - k, 10], (k) => [10, k]];
  const directions = [[0, 1], [1, 0], [0, -1], [-1, 0]], totals = [];
  grid.flat().forEach((x, i, flat) => {
    assert.ok([0, 1, 2].includes(x));
    for (const j of neighbours(10, i)) assert.ok(x === 0 || flat[j] === 0);
  });
  for (let side = 0; side < 4; side++) {
    let total = 0n;
    for (let k = 0; k < 10; k++) {
      let [r, c] = starts[side](k), [dr, dc] = directions[side], distance = 0, value = 1n;
      const seen = new Set();
      while (true) {
        r += dr; c += dc; distance++;
        if (r < 0 || r >= 10 || c < 0 || c >= 10) { value *= BigInt(distance); break; }
        const key = [r, c, dr, dc].join();
        assert.ok(!seen.has(key)); seen.add(key);
        if (grid[r][c]) {
          value *= BigInt(distance); distance = 0;
          [dr, dc] = grid[r][c] === 1 ? [-dc, -dr] : [dc, dr];
        }
      }
      assert.equal(BigInt(result.rays[side][k]), value);
      if (clues[side][k]) assert.equal(value, BigInt(clues[side][k]));
      else total += value;
    }
    assert.equal(BigInt(result['side-sums'][side]), total); totals.push(total);
  }
  assert.equal(BigInt(result.answer), totals.reduce((a, b) => a * b, 1n));
}

function validatePacking(result) {
  result.boards.forEach(({ squares }, b) => {
    const covered = new Uint8Array(2025), counts = Array(10).fill(0);
    for (const [r, c, size] of squares) {
      counts[size]++;
      assert.ok(r >= 0 && c >= 0 && r + size <= 45 && c + size <= 45);
      for (let i = r; i < r + size; i++) for (let j = c; j < c + size; j++) {
        assert.equal(covered[i * 45 + j], 0); covered[i * 45 + j] = 1;
      }
    }
    assert.ok(covered.every((x) => x === 1));
    assert.deepEqual(counts.slice(1), [1, 2, 3, 4, 5, 6, 7, 8, 9]);
    for (const fixed of cljToJs(packing.boards)[b]) assert.ok(squares.some((s) => s.join() === fixed.join()));
  });
  let word = 'THE';
  result.boards.forEach(({ squares }, index) => {
    const [r, c] = squares.find((s) => s[2] === 1);
    if (index === 6) word += 'A';
    word += String.fromCharCode(65 + (r + 45 * Math.floor(index / 3)) % 26,
      65 + (c + 45 * (index % 3)) % 26);
  });
  assert.equal(result.answer, word);
}

function validateHooks(result) {
  const flat = result.grid.flat(), labels = result.pentominos.flat();
  assert.equal(flat.length, 81);
  for (let d = 1; d <= 9; d++) assert.equal(flat.filter((x) => x === d).length, d);
  assert.equal(components(9, flat.flatMap((x, i) => x ? [i] : [])).length, 1);
  assert.deepEqual([...result['hook-digits']].sort((a, b) => a - b), [1, 2, 3, 4, 5, 6, 7, 8, 9]);
  let top = 0, left = 0, bottom = 8, right = 8;
  result.orientations.forEach((o, k) => {
    const row = [0, 3].includes(o) ? top : bottom, col = [0, 1].includes(o) ? left : right;
    for (let r = top; r <= bottom; r++) for (let c = left; c <= right; c++)
      if (r === row || c === col) assert.ok([0, result['hook-digits'][k]].includes(result.grid[r][c]));
    if (row === top) top++; else bottom--;
    if (col === left) left++; else right--;
  });
  for (let r = 0; r < 8; r++) for (let c = 0; c < 8; c++)
    assert.ok([result.grid[r][c], result.grid[r][c + 1], result.grid[r + 1][c], result.grid[r + 1][c + 1]].includes(0));
  for (const [i, x] of cljToJs(hooks.clues)) assert.equal(flat[i], x);
  flat.forEach((x, i) => assert.equal(x === 0, labels[i] === 0));
  const ps = cljToJs(hooks.placements());
  for (let type = 1; type <= 12; type++) {
    const cells = labels.flatMap((x, i) => x === type ? [i] : []);
    if (!cells.length) continue;
    assert.equal(cells.length, 5);
    assert.equal(sum(cells.map((i) => flat[i])) % 5, 0);
    assert.ok(ps.some((p) => p.type === type && [...p.cells].sort((a, b) => a - b).join() === cells.join()));
  }
  const sight = (xs, [value, axis, index, reversed]) => {
    const line = Array.from({ length: 9 }, (_, i) => xs[axis === 'row' ? index * 9 + i : i * 9 + index]);
    if (reversed) line.reverse();
    assert.equal(line.find((x) => x !== 0), value);
  };
  cljToJs(hooks.digit_sights).forEach((s) => sight(flat, s));
  cljToJs(hooks.pento_sights).forEach((s) => sight(labels, s));
  assert.equal(result.answer, product(components(9, flat.flatMap((x, i) => x === 0 ? [i] : [])).map((part) => part.length)));
}

function validateBox(result) {
  const flat = result.grid.flat(), embedding = result.embedding, dims = result.dimensions;
  assert.equal(flat.length, 400);
  assert.equal(components(20, flat.flatMap((x, i) => x ? [i] : [])).length, 1);
  const outside = Array.from({ length: 484 }, (_, i) => {
    const r = Math.floor(i / 22), c = i % 22;
    return r === 0 || c === 0 || r === 21 || c === 21 || flat[(r - 1) * 20 + c - 1] === 0;
  });
  assert.equal(components(22, outside.flatMap((x, i) => x ? [i] : [])).length, 1);
  for (const [r, c, value] of cljToJs(box.clues)) {
    assert.equal(flat[r * 20 + c], 1); let count = 0;
    for (let i = Math.max(0, r - 1); i <= Math.min(19, r + 1); i++)
      for (let j = Math.max(0, c - 1); j <= Math.min(19, c + 1); j++) count += flat[i * 20 + j];
    assert.equal(count, value);
  }
  for (const [r, c, text] of cljToJs(box.arrows)) {
    assert.equal(flat[r * 20 + c], 0);
    const distances = [[-1, 0], [1, 0], [0, -1], [0, 1]].map(([dr, dc]) => {
      for (let k = 1; k < 20; k++) {
        const i = r + k * dr, j = c + k * dc;
        if (i < 0 || i >= 20 || j < 0 || j >= 20) return Infinity;
        if (flat[i * 20 + j]) return k;
      }
      return Infinity;
    });
    const nearest = Math.min(...distances); assert.ok(Number.isFinite(nearest));
    '↑↓←→'.split('').forEach((symbol, d) => assert.equal(distances[d] === nearest, text.includes(symbol)));
  }
  const keys = new Set(), sums = Array(6).fill(0);
  embedding.forEach((state, i) => {
    assert.equal(Boolean(state), flat[i] === 1);
    if (!state) return;
    const [point, u, v, normal] = state, axis = normal.findIndex((x) => x !== 0);
    assert.equal(normal.filter((x) => x !== 0).length, 1);
    for (let d = 0; d < 3; d++) {
      if (d === axis) assert.equal(point[d], normal[d] > 0 ? dims[d] * 2 : 0);
      else assert.ok(point[d] > 0 && point[d] < dims[d] * 2 && point[d] % 2 === 1);
    }
    assert.equal(sum(u.map((x, d) => x * v[d])), 0);
    const key = [point, normal].join('/'); assert.ok(!keys.has(key)); keys.add(key);
    for (const j of neighbours(20, i)) if (flat[j]) {
      const dr = Math.floor(j / 20) - Math.floor(i / 20), dc = j % 20 - i % 20;
      const direction = u.map((x, d) => dc * x + dr * v[d]);
      const next = point.map((x, d) => x + 2 * direction[d]);
      const crossing = next.some((x, d) => x < 0 || x > 2 * dims[d]);
      const expected = crossing
        ? [point.map((x, d) => x + direction[d] - normal[d]),
          dc ? normal.map((x) => -dc * x) : u,
          dr ? normal.map((x) => -dr * x) : v, direction]
        : [next, u, v, normal];
      assert.deepEqual(embedding[j], normalized(expected));
    }
  });
  assert.equal(keys.size, 2 * (dims[0] * dims[1] + dims[1] * dims[2] + dims[0] * dims[2]));
  cljToJs(box.clues).forEach(([r, c, value]) => {
    const normal = embedding[r * 20 + c][3], axis = normal.findIndex((x) => x !== 0);
    sums[2 * axis + (normal[axis] > 0 ? 1 : 0)] += value;
  });
  assert.deepEqual(result['face-sums'], sums); assert.equal(result.answer, product(sums));
}

const validators = [(r) => validateCross(r, nc4, -1), validateMirrors,
  (r) => validateCross(r, nc5, 0), validatePacking, validateHooks, validateBox];
const answers = [88243711283, '601931086080', 4135658, 'THESUMOFCUBESISASQUARE', 1620, 16414860];
for (let i = 0; i < names.length; i++) {
  test(`${names[i]} full unseeded solve with independent witness validation`,
    { timeout: 660000 }, async () => {
      const result = await runModuleWithRecovery(names[i], 650000, 3);
      assert.equal(result.status, 'solved', JSON.stringify(result));
      if (answers[i] !== undefined) assert.equal(result.answer, answers[i]);
      validators[i](result);
      for (const value of Object.values(result.checks)) assert.equal(value, true);
    });
}
