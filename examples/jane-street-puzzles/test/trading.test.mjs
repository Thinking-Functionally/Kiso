import assert from 'node:assert/strict';
import test from 'node:test';
import { cljToJs, jsToClj, keyword } from '@thinking-functionally/kiso/runtime';
import * as t from '../dist/puzzles/trading.js';

const clj = (x) => jsToClj(x, keyword('keywordize-keys'), true);
const close = (actual, expected, tolerance = 1e-11) =>
  assert.ok(Math.abs(actual - expected) <= tolerance, `${actual} != ${expected}`);
const invoke = (f, ...args) => cljToJs(f(...args.map(clj)));
const hypotheses = [
  { prior: 0.5, 'fill-likelihood': 0.2, 'future-mid': 101 },
  { prior: 0.5, 'fill-likelihood': 0.8, 'future-mid': 99 },
];
const inventory = {
  capacity: 1, horizon: 2, inventory: 0, 'fill-probability': 0.5,
  spread: 0.3, fee: 0.05, 'adverse-loss': 0.05,
  'inventory-penalty': 0.02, 'terminal-penalty': 0.4,
};
const portfolio = {
  steps: 10, returns: [0.08, 0.04], covariance: [[0.04, 0.01], [0.01, 0.01]],
  caps: [0.6, 0.7], previous: [0, 0], lambda: 1, 'turnover-cost': 0.01,
};
const rates = [[1, 2, 0.9], [0.5, 1, 0.6], [1, 1 / 0.6, 1]];

test('expectation: exact formula, break-even probability and cost sensitivity', () => {
  close(t.expected_profit(0.55, 1, 1, 0.15), -0.05);
  close(t.expected_profit(0.575, 1, 1, 0.15), 0);
  close(t.expected_profit(0, 2, 3, 0.1), -3.1);
  close(t.expected_profit(1, 2, 3, 0.1), 1.9);
  close(t.expected_profit(0.7, 2, 3, 0.4) - t.expected_profit(0.7, 2, 3, 0.1), -0.3);
});

test('Bayes: fills normalize the posterior and reverse the apparent edge', () => {
  const result = invoke(t.condition_on_fill, hypotheses, 99.5, 0.1);
  close(result['fill-probability'], 0.5);
  close(result.hypotheses[0].posterior, 0.2);
  close(result.hypotheses[1].posterior, 0.8);
  close(result.hypotheses.reduce((sum, h) => sum + h.posterior, 0), 1);
  close(result['prior-mid'], 100);
  close(result['conditional-mid'], 99.4);
  close(result['unconditional-edge'], 0.4);
  close(result['conditional-edge'], -0.2);
  close(result['adverse-selection'], 0.6);
  close(invoke(t.condition_on_fill, hypotheses, 99.5, 0.2)['conditional-edge'], -0.3);
  const independent = hypotheses.map((h) => ({ ...h, 'fill-likelihood': 0.3 }));
  close(invoke(t.condition_on_fill, independent, 99.5, 0)['adverse-selection'], 0);
  const certain = [hypotheses[0], hypotheses[1]].map((h, i) => ({
    ...h, 'fill-likelihood': i === 0 ? 1 : 0,
  }));
  assert.deepEqual(invoke(t.condition_on_fill, certain, 100, 0).hypotheses.map((h) => h.posterior), [1, 0]);
});

function bruteInventory(c, time, q) {
  if (time === 0) return -c['terminal-penalty'] * Math.abs(q);
  const actions = [0, ...(q < c.capacity ? [1] : []), ...(q > -c.capacity ? [-1] : [])];
  return Math.max(...actions.map((delta) => {
    const p = delta === 0 ? 0 : c['fill-probability'];
    const next = q + delta;
    const filled = c.spread - c.fee - c['adverse-loss']
      - c['inventory-penalty'] * next ** 2 + bruteInventory(c, time - 1, next);
    const unfilled = -c['inventory-penalty'] * q ** 2 + bruteInventory(c, time - 1, q);
    return p * filled + (1 - p) * unfilled;
  }));
}

test('Bellman: every small state matches exhaustive independent recursion', () => {
  for (const p of [0, 0.25, 0.5, 1]) {
    const c = { ...inventory, capacity: 2, horizon: 3, 'fill-probability': p };
    const result = invoke(t.inventory_policy, c);
    assert.equal(result.states, 20);
    assert.equal(result.policy.length, 20);
    for (const row of result.policy) {
      close(row.value, bruteInventory(c, row['time-left'], row.inventory));
      if (row.inventory === c.capacity) assert.notEqual(row.action, 'buy');
      if (row.inventory === -c.capacity) assert.notEqual(row.action, 'sell');
      if (row['time-left'] === 0) assert.equal(row.action, 'liquidate');
    }
  }
  close(invoke(t.inventory_policy, inventory).value, 0.035);
});

test('Bellman: terminal liquidation, no fill, capacity zero and fee sensitivity', () => {
  close(invoke(t.inventory_policy, { ...inventory, horizon: 0, inventory: 1 }).value, -0.4);
  const noFill = invoke(t.inventory_policy, { ...inventory, inventory: 1, 'fill-probability': 0 });
  close(noFill.value, -0.44);
  assert.equal(noFill.action, 'hold');
  close(invoke(t.inventory_policy, { ...inventory, capacity: 0 }).value, 0);
  const last = { ...inventory, horizon: 1, 'fill-probability': 1 };
  assert.equal(invoke(t.inventory_policy, last).action, 'hold');
  const freeLiquidation = invoke(t.inventory_policy, { ...last, 'terminal-penalty': 0 });
  assert.equal(freeLiquidation.action, 'buy');
  close(freeLiquidation.value, 0.18);
  assert.ok(invoke(t.inventory_policy, { ...inventory, fee: 0.25 }).value <= invoke(t.inventory_policy, inventory).value);
});

function allAllocations(c) {
  const out = [];
  for (let i = 0; i <= c.steps; i++) {
    for (let j = 0; i + j <= c.steps; j++) {
      const a = i / c.steps, b = j / c.steps;
      if (a > c.caps[0] || b > c.caps[1]) continue;
      const mean = a * c.returns[0] + b * c.returns[1];
      const variance = a * a * c.covariance[0][0] + 2 * a * b * c.covariance[0][1] + b * b * c.covariance[1][1];
      const turnover = Math.abs(a - c.previous[0]) + Math.abs(b - c.previous[1]);
      out.push({ weights: [a, b], objective: mean - c.lambda * variance - c['turnover-cost'] * turnover });
    }
  }
  return out;
}

test('portfolio: constraints and global finite-grid optimality against enumeration', () => {
  const cases = [
    portfolio,
    { ...portfolio, caps: [0, 0] },
    { ...portfolio, returns: [-0.1, -0.2] },
    { ...portfolio, steps: 7, previous: [0.2, 0.3], lambda: 5 },
    { ...portfolio, covariance: [[0.01, -0.01], [-0.01, 0.01]], caps: [1, 1] },
    { ...portfolio, covariance: [[0, 0], [0, 0]], lambda: 0 },
    { ...portfolio, covariance: [[1e-200, 0], [0, 1e-200]] },
  ];
  for (const c of cases) {
    const result = invoke(t.portfolio_allocation, c);
    const candidates = allAllocations(c);
    close(result.objective, Math.max(...candidates.map((x) => x.objective)));
    assert.equal(result.evaluated, candidates.length);
    assert.ok(result.cash >= 0);
    close(result.weights[0] + result.weights[1] + result.cash, 1);
    result.weights.forEach((w, i) => {
      assert.ok(w >= 0 && w <= c.caps[i]);
      close(w * c.steps, Math.round(w * c.steps));
    });
    assert.ok(result.variance >= 0);
  }
  const result = invoke(t.portfolio_allocation, portfolio);
  assert.deepEqual(result.weights, [0.6, 0.4]);
  close(result['expected-return'], 0.064);
  close(result.variance, 0.0208);
  close(result.objective, 0.0332);
  assert.equal(result.evaluated, 50);
  assert.deepEqual(invoke(t.portfolio_allocation, { ...portfolio, 'turnover-cost': 1 }).weights, [0, 0]);
});

test('FX: exhaustive directed simple cycles, products and negative log weights', () => {
  const result = invoke(t.fx_cycles, rates, 0);
  assert.equal(result.cycles.length, 5);
  assert.equal(result['has-arbitrage'], true);
  const triangle = result.cycles.find((c) => c.path.join(',') === '0,1,2,0');
  close(triangle.product, 1.2);
  close(triangle['log-weight'], -Math.log(1.2));
  assert.equal(triangle['arbitrage?'], true);
  for (const c of result.cycles) {
    assert.equal(c['effective-rates'].length, c.path.length - 1);
    const product = c.path.slice(1).reduce((p, b, i) => p * rates[c.path[i]][b], 1);
    close(c.product, product);
    close(c['log-weight'], -Math.log(product));
  }
  const withFee = invoke(t.fx_cycles, rates, 0.1);
  assert.equal(withFee['has-arbitrage'], false);
  assert.deepEqual(withFee['arbitrage-cycles'], []);
  close(withFee.cycles[3].product, 1.2 * 0.9 ** 3);
  const consistent = [[1, 2, 4], [0.5, 1, 2], [0.25, 0.5, 1]];
  assert.equal(invoke(t.fx_cycles, consistent, 0)['has-arbitrage'], false);
  const twoEdge = [[1, 2, 1], [0.6, 1, 1], [1, 1, 1]];
  assert.equal(invoke(t.fx_cycles, twoEdge, 0).cycles[0]['arbitrage?'], true);
});

test('invalid inputs are rejected rather than silently repaired', () => {
  for (const p of [-0.1, 1.1, NaN, Infinity, '0.5', null]) {
    assert.throws(() => t.expected_profit(p, 1, 1, 0));
    assert.throws(() => invoke(t.inventory_policy, { ...inventory, 'fill-probability': p }));
  }
  for (const amounts of [[-1, 1, 0], [1, -1, 0], [1, 1, -1], [Infinity, 1, 0]]) {
    assert.throws(() => t.expected_profit(0.5, ...amounts));
  }
  for (const hs of [[], [{ prior: 1, 'fill-likelihood': 0, 'future-mid': 100 }],
    [{ prior: 0.3, 'fill-likelihood': 1, 'future-mid': 100 }],
    [{ prior: 1, 'fill-likelihood': 1.1, 'future-mid': 100 }],
    [{ prior: -1, 'fill-likelihood': 1, 'future-mid': 100 }],
    [{ prior: 1, 'fill-likelihood': 1, 'future-mid': Infinity }]]) {
    assert.throws(() => invoke(t.condition_on_fill, hs, 100, 0));
  }
  assert.throws(() => invoke(t.condition_on_fill, hypotheses, NaN, 0));
  assert.throws(() => invoke(t.condition_on_fill, hypotheses, 100, -1));
  for (const invalid of [{ capacity: 9 }, { capacity: -1 }, { horizon: 21 }, { horizon: 0.5 },
    { inventory: 2 }, { inventory: 0.5 }, { fee: -1 }, { 'inventory-penalty': NaN },
    { 'terminal-penalty': -1 }, { 'adverse-loss': -1 }, { spread: -1 }]) {
    assert.throws(() => invoke(t.inventory_policy, { ...inventory, ...invalid }));
  }
  for (const invalid of [{ steps: 0 }, { steps: 101 }, { steps: 1.2 }, { caps: [1.1, 0] },
    { previous: [0.8, 0.8] }, { lambda: -1 }, { 'turnover-cost': -1 },
    { returns: [NaN, 0] }, { returns: [0.1] }, { covariance: [[1, 2], [0, 1]] },
    { covariance: [[1, 2], [2, 1]] }, { covariance: [[-1, 0], [0, 1]] },
    { covariance: [[0, 1e-200], [1e-200, 0]] },
    { covariance: [[1, Infinity], [Infinity, 1]] }, { covariance: [[1]] }]) {
    assert.throws(() => invoke(t.portfolio_allocation, { ...portfolio, ...invalid }));
  }
  for (const fee of [-0.1, 1, 1.1, NaN]) assert.throws(() => invoke(t.fx_cycles, rates, fee));
  for (const bad of [[], [[1, 1, 1], [1, 1, 1], [1, 1]],
    [[2, 1, 1], [1, 1, 1], [1, 1, 1]],
    [[1, 0, 1], [1, 1, 1], [1, 1, 1]],
    [[1, -1, 1], [1, 1, 1], [1, 1, 1]],
    [[1, Infinity, 1], [1, 1, 1], [1, 1, 1]]]) {
    assert.throws(() => invoke(t.fx_cycles, bad, 0));
  }
  assert.throws(() => invoke(t.fx_cycles, [[1, Number.MIN_VALUE, 1], [1, 1, 1], [1, 1, 1]], 0.9));
  assert.throws(() => invoke(t.fx_cycles, [[1, Number.MAX_VALUE, 1], [2, 1, 1], [1, 1, 1]], 0));
});

test('metadata and solved worked examples are stable', () => {
  assert.equal(cljToJs(t.info).id, 'trading');
  const result = cljToJs(t.solve());
  assert.equal(result.status, 'solved');
  assert.deepEqual(Object.keys(result.answer).sort(), ['expected-profit', 'fx', 'inventory', 'portfolio', 'selection']);
  close(result.answer['expected-profit'], -0.05);
  assert.equal(result.answer.fx['has-arbitrage'], true);
});
