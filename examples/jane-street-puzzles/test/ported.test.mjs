import assert from 'node:assert/strict';
import test from 'node:test';
import { cljToJs } from '@thinking-functionally/kiso/runtime';

const close = (actual, expected, tolerance = 1e-9) =>
  assert.ok(Math.abs(actual - expected) <= tolerance, `${actual} != ${expected}`);
const cases = [
  ['y2022m05', 0.999560481936708, 1e-12],
  ['y2022m07', 0.448032556171802, 1e-12],
  ['y2023m01', [0, 1389537, 3945294, 8646064]],
  ['y2023m03', 0.114845886, 1e-9],
  ['y2023m04', 89519144, 0],
  ['y2023m08', [0.7452572090880794, 0.5095346021430078]],
  ['y2024m02', 1 - Math.PI / 6, 1e-12],
  ['y2024m04', 0.1661864864740085, 1e-10],
  ['y2024m07', 'saidthedairyproducer'],
  ['y2024m08', (27 / 32) ** (1 / 3), 1e-12],
  ['y2024m09', 404320, 0],
  ['y2024m11', -Math.log(2) / 6 + 1 / 12 + Math.PI / 6, 1e-12],
  ['y2024m12', 'BATTLESHIP'],
  ['y2025m04', 0.5306035754300054, 1e-12],
  ['y2025m07', 1.1771414166504415, 1e-9],
  ['y2025m08', 'KC,9C'],
  ['y2025m10', 0.295967993374272, 1e-10],
  ['y2025m12', (229 - 60 * Math.sqrt(5)) / 192, 1e-12],
];

for (const [name, expected, tolerance] of cases) {
  test(`${name}: calculated result agrees with the reference and declared checks`, async () => {
    const module = await import(`../dist/puzzles/${name}.js`);
    const result = cljToJs(await module.solve());
    assert.ok(['solved', 'given-solution', 'approximate'].includes(result.status));
    if (typeof expected === 'number') close(result.answer, expected, tolerance);
    else assert.deepEqual(result.answer, expected);
    for (const [key, value] of Object.entries(result.checks ?? {})) {
      if (typeof value === 'boolean') assert.equal(value, true, key);
    }
    if (['y2023m01', 'y2023m08'].includes(name)) assert.equal(result.optimal, false);
    if (['y2024m07', 'y2024m09', 'y2024m12', 'y2025m08'].includes(name)) {
      assert.equal(result.status, 'given-solution');
    }
  });
}

test('critical tree probability is a tangency, not merely a fixed point', async () => {
  const p = await import('../dist/puzzles/y2024m08.js');
  const { answer, a, q, checks } = cljToJs(p.solve());
  close(a, 8 / 9);
  close(q, 27 / 32);
  close(checks['fixed-point'], 0);
  close(checks['numeric-a'], 8 / 9, 1e-7);
  assert.ok(p.q_of_a(a - 0.01) > answer ** 3);
  assert.ok(p.q_of_a(a + 0.01) > answer ** 3);
});

test('road-trip optimization uses encounter weighting and a stationary loss', async () => {
  const p = await import('../dist/puzzles/y2025m07.js');
  const { answer } = cljToJs(p.solve());
  close(p.loss_derivative(answer), 0, 1e-12);
  assert.ok(p.loss(answer) < p.loss(1));
  assert.ok(p.loss(answer) < p.loss(2));
  const refined = (x) => (p.loss(x + 1e-4) - p.loss(x - 1e-4)) / 2e-4;
  close(refined(answer), 0, 3e-9);
});
