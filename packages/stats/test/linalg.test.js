// Expected values come from R 4.6.2 (lm.fit).
import { describe, expect, it } from 'vitest';
import { clj_to_js } from '@thinking-functionally/kiso/runtime';
import { least_squares as solve } from '../src/stats/linalg.cljs';

const least_squares = (columns, y) => clj_to_js(solve(columns, y));

const col = (...v) => Float64Array.from(v);
const close = (actual, expected, digits = 10) => {
  expect(actual.length).toBe(expected.length);
  expected.forEach((e, i) => expect(actual[i]).toBeCloseTo(e, digits));
};
const x0 = () => col(1, 1, 1, 1, 1, 1);
const x1 = () => col(1, 2, 3, 4, 5, 6);
const x2 = () => col(2, 1, 4, 3, 7, 5);
const y = () => col(3.1, 3.9, 7.2, 7.8, 12.1, 11.7);
const run = (columns) => least_squares(columns, y());

describe('least-squares (Householder QR)', () => {
  it('matches R coefficients, unscaled variances and residuals', () => {
    const columns = [x0(), x1(), x2()];
    const [coefficients, unscaled, residuals, rank] = run(columns);
    close(coefficients, [0.470787746170677, 1.27746170678337, 0.734026258205689]);
    close(unscaled, [0.89168490153173, 0.153172866520788, 0.114879649890591]);
    close(residuals, [-0.116301969365427, 0.140262582056893, -0.0392778993435439,
      0.0172866520787753, 0.103719912472648, -0.105689277899344]);
    expect(rank).toBe(3);
    close(columns[1], [1, 2, 3, 4, 5, 6]);
  });

  it('reports a collinear column as aliased, like R', () => {
    const [coefficients, , , rank] = run([x0(), x1(), x1().map((v) => 2 * v)]);
    expect(rank).toBe(2);
    expect(Number.isNaN(coefficients[2])).toBe(true);
    expect(Number.isNaN(coefficients[1])).toBe(false);
  });

  it('stays accurate where normal equations lose precision', () => {
    const t = [1, 2, 3, 4, 5].map((v) => 1e8 + v);
    const [coefficients] = least_squares(
      [col(1, 1, 1, 1, 1), col(...t.map((v) => v - 1e8 + 1e4))],
      col(...[1, 2, 3, 4, 5].map((v) => 5 + 2 * (v + 1e4))),
    );
    close(coefficients, [5, 2], 6);
  });
});
