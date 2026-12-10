import assert from 'node:assert/strict';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import test from 'node:test';
import { compile } from '@thinking-functionally/kiso/compiler';
import { cljToJs } from '@thinking-functionally/kiso/runtime';
import { q_of_a, solve as solveTree } from '../dist/puzzles/y2024m08.js';
import { loss, loss_derivative, solve as solveRoad } from '../dist/puzzles/y2025m07.js';

// Other solver modules are built by the example's normal build step.
const source = await readFile(new URL('../src/puzzles/figures.cljs', import.meta.url), 'utf8');
const { code } = compile(source, { filename: 'puzzles/figures.cljs', target: 'js' });
await mkdir(new URL('../dist/puzzles/', import.meta.url), { recursive: true });
await writeFile(new URL('../dist/puzzles/figures.js', import.meta.url), `${code}\n`);
const { render, escape_xml } = await import('../dist/puzzles/figures.js');
const figures = cljToJs(render());

function attributes(svg, tag, id) {
  const match = svg.match(new RegExp(`<${tag}\\b[^>]*\\bid="${id}"[^>]*>`));
  assert.ok(match, `${tag}#${id} must exist`);
  return Object.fromEntries([...match[0].matchAll(/([\w:-]+)="([^"]*)"/g)]
    .map(([, key, value]) => [key, value]));
}

function near(actual, expected, tolerance = 1e-11) {
  assert.ok(Number.isFinite(actual), `Expected finite value, got ${actual}`);
  assert.ok(Math.abs(actual - expected) < tolerance, `${actual} != ${expected}`);
}

function verifyCurve(svg, lo, hi, objective) {
  const curve = attributes(svg, 'polyline', 'curve');
  assert.equal(Number(curve['data-a-min']), lo);
  assert.equal(Number(curve['data-a-max']), hi);
  assert.equal(Number(curve['data-y-min']), 0);
  assert.equal(Number(curve['data-sample-count']), 201);
  const maximum = Number(curve['data-y-max']);
  assert.ok(Number.isFinite(maximum) && maximum > 0);
  const points = curve.points.split(' ').map((point) => point.split(',').map(Number));
  assert.equal(points.length, 201);
  for (const [i, point] of points.entries()) {
    assert.equal(point.length, 2);
    const [x, y] = point;
    assert.ok(x >= 80 && x <= 720 && y >= 75 && y <= 375, `Unclipped point ${point}`);
    const a = lo + (hi - lo) * i / 200;
    near(x, 80 + 640 * (a - lo) / (hi - lo));
    near((375 - y) * maximum / 300, objective(a));
  }
  return maximum;
}

function verifyMarker(svg, lo, hi, maximum, a, value) {
  const marker = attributes(svg, 'circle', 'critical-point');
  near(Number(marker['data-a']), a);
  near(Number(marker['data-value']), value);
  near(Number(marker.cx), 80 + 640 * (a - lo) / (hi - lo));
  near(Number(marker.cy), 375 - 300 * value / maximum);
  assert.ok(Number(marker.r) > 0);
}

test('render returns deterministic, JSON-safe named SVG documents with escaped XML', () => {
  assert.deepEqual(Object.keys(figures).sort(), ['highway-loss.svg', 'tree-critical.svg']);
  assert.deepEqual(JSON.parse(JSON.stringify(figures)), figures);
  assert.deepEqual(cljToJs(render()), figures);
  for (const svg of Object.values(figures)) {
    assert.ok(svg.startsWith('<?xml version="1.0" encoding="UTF-8"?>\n'));
    assert.match(svg, /<svg\b[^>]*xmlns="http:\/\/www.w3.org\/2000\/svg"/);
    assert.match(svg, /viewBox="0 0 760 500"/);
    assert.match(svg, /<title id="figure-title">[^<]+ &amp; [^<]+<\/title>/);
    assert.match(svg, /<text\b[^>]*>a<\/text>/);
    assert.match(svg, /Critical: a=/);
    assert.match(svg, /&lt;=/);
    assert.ok(svg.endsWith('</svg>\n'));
    assert.doesNotMatch(svg, /NaN|Infinity|undefined|clipPath/);
    assert.doesNotMatch(svg, /&(?!amp;|lt;|gt;|quot;|apos;)/);
    // Check nesting and escaped text without adding an XML parser dependency.
    const stack = [];
    for (const token of svg.matchAll(/<([^>]+)>|([^<]+)/g)) {
      if (token[2]) {
        assert.doesNotMatch(token[2], />/);
      } else if (!token[1].startsWith('?')) {
        const name = token[1].match(/^\/?([\w-]+)/)[1];
        if (token[1].startsWith('/')) assert.equal(stack.pop(), name);
        else stack.push(name);
      }
    }
    assert.deepEqual(stack, []);
  }
  assert.equal(escape_xml(`<title a="x">'&</title>`),
    '&lt;title a=&quot;x&quot;&gt;&apos;&amp;&lt;/title&gt;');
});

test('tree curve samples q(a)^(1/3), retains values above one, and marks exact critical solution', () => {
  const svg = figures['tree-critical.svg'];
  const maximum = verifyCurve(svg, 0.01, 1, (a) => Math.pow(q_of_a(a), 1 / 3));
  const solution = cljToJs(solveTree());
  near(solution.a, 8 / 9);
  near(solution.answer, Math.pow(27 / 32, 1 / 3));
  verifyMarker(svg, 0.01, 1, maximum, solution.a, solution.answer);
  assert.ok(maximum > Math.pow(q_of_a(0.01), 1 / 3));
  assert.match(svg, /stroke-dasharray="5 4"/);
  assert.match(svg, /a→0: p→∞/);
  assert.match(svg, /p&gt;1 is infeasible/);
});

test('highway samples the full loss domain and marks the actual stationary minimizer', () => {
  const svg = figures['highway-loss.svg'];
  const maximum = verifyCurve(svg, 1, 2, loss);
  const solution = cljToJs(solveRoad());
  verifyMarker(svg, 1, 2, maximum, solution.answer, solution.loss);
  near(solution.loss, loss(solution.answer));
  near(loss_derivative(solution.answer), 0);
  assert.ok(solution.answer > 1 && solution.answer < 2);
  assert.ok(solution.loss < loss(1) && solution.loss < loss(2));
  assert.match(svg, /Encounter-weighted loss/);
});
