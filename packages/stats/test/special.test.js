// Expected values come from R 4.6.2 (lgamma, pbeta, pt, pf, qt).
import { describe, expect, it } from 'vitest';
import {
  f_p_value, incomplete_beta, log_gamma, t_p_value, t_quantile,
} from '../src/stats/special.cljs';

const relative = (actual, expected, tolerance = 1e-10) =>
  expect(Math.abs(actual - expected), `${actual} != ${expected}`)
    .toBeLessThanOrEqual(tolerance * Math.abs(expected) + 1e-13);

describe('special functions', () => {
  it('log-gamma', () => {
    [[0.25, 1.28802252469808], [0.5, 0.5723649429247], [1, 0],
      [5.5, 3.95781396761872], [100, 359.134205369575]]
      .forEach(([x, e]) => relative(log_gamma(x), e));
  });

  it('regularized incomplete beta, including its end points', () => {
    relative(incomplete_beta(0.2, 2, 3), 0.1808);
    relative(incomplete_beta(0.7, 0.5, 0.5), 0.630989880434455);
    relative(incomplete_beta(0.999, 50, 2), 0.998765909606883);
    expect(incomplete_beta(0, 2, 3)).toBe(0);
    expect(incomplete_beta(1, 2, 3)).toBe(1);
  });

  it('two-sided t p-value, from near zero to the far tail', () => {
    relative(t_p_value(1e-6, 10), 0.999999221783232);
    relative(t_p_value(-0.5, 1), 0.704832764699134);
    relative(t_p_value(2.3, 4), 0.0829390371123824);
    expect(Math.abs(t_p_value(12, 200) / 2.42213600524659e-25 - 1)).toBeLessThan(1e-9);
    expect(t_p_value(0, 5)).toBe(1);
  });

  it('upper-tail F p-value', () => {
    relative(f_p_value(1, 2, 10), 0.401877572016461);
    relative(f_p_value(5, 3, 25), 0.00747940551653105);
    relative(f_p_value(80, 1, 7), 4.44148224651765e-5);
  });

  it('t quantile', () => {
    [[0.975, 1, 12.7062047361747], [0.975, 4, 2.77644510519779], [0.975, 30, 2.04227245630124],
      [0.975, 1000, 1.96233908082641], [0.6, 7, 0.263166861352023]]
      .forEach(([p, df, e]) => relative(t_quantile(p, df), e));
    relative(t_quantile(0.025, 4), -2.77644510519779);
    expect(t_quantile(0.5, 4)).toBe(0);
  });
});
