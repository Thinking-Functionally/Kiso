// Expected values come from R 4.6.2 lm(y ~ l1 + l2).
import { describe, expect, it } from 'vitest';
import { clj_to_js, hash_map, keyword } from '@thinking-functionally/kiso/runtime';
import {
  ar_ols, arma_ols, forecast_ar,
} from '../src/stats/econometrics/timeseries.cljs';

const close = (actual, expected, tolerance = 1e-10) => {
  expect(actual.length).toBe(expected.length);
  expected.forEach((e, i) =>
    expect(Math.abs(actual[i] - e)).toBeLessThan(tolerance * Math.abs(e) + 1e-12));
};
const series = () => [1, 1.4, 2, 2.3, 3.1, 4, 4.4, 5.2, 5.7, 6.1];

describe('OLS autoregression', () => {
  it('matches R lm coefficients, inference, and residuals', () => {
    const model = ar_ols(series(), 2);
    const js = clj_to_js(model);
    close(js.coefficients.map((c) => c.estimate),
      [0.7879330034259607, 0.7270650932622778, 0.2592310620479618]);
    close(js.coefficients.map((c) => c['std-error']),
      [0.300452045414802, 0.4337976980233016, 0.4504005541115602]);
    close(js.residuals, [-0.06505519604111233, -0.3049866768176621,
      0.12135515797487699, 0.36193376475066585, -0.09980966882375347,
      0.17605633802816914, -0.009288161400837701, -0.1802055576703464]);
    expect(js.order).toBe(2);
    expect(js.rows).toEqual([2, 3, 4, 5, 6, 7, 8, 9]);
  });

  it('forecasts recursively from the fitted AR equation', () => {
    const model = ar_ols(series(), 2);
    close(clj_to_js(forecast_ar(model, 2)),
      [6.700647125999237, 7.241049109500777], 1e-10);
  });

  it('handles NA by complete lag rows and can omit the intercept', () => {
    const model = ar_ols(
      [1, 1.4, null, 2.3, 3.1, 4, 4.4],
      2,
      hash_map(keyword('intercept'), false),
    );
    const js = clj_to_js(model);
    expect(js.rows).toEqual([5, 6]);
    close(js.coefficients.map((c) => c.estimate),
      [5.5609756097561, -5.756097560975612]);
  });

  it('matches R two-stage OLS for ARMA(1,1)', () => {
    const model = arma_ols(series(), 1, 1);
    const js = clj_to_js(model);
    expect(js.rows).toEqual([3, 4, 5, 6, 7, 8, 9]);
    close(js.coefficients.map((c) => c.estimate),
      [0.640733833709021, 0.9880367089918836, -0.3646777984875101]);
    close(js.coefficients.map((c) => c['std-error']),
      [0.3420161450561348, 0.08687009281708866, 0.5681105760736146]);
    close(js.residuals, [-0.34053143736523417, 0.07555986573976105,
      0.34060790026152249, -0.06089146114898536, 0.17550627643227751,
      -0.01432088270492964, -0.1759302612144118]);
    expect(js.method).toBe('arma-ols');
  });

  it('rejects invalid ARMA orders', () => {
    expect(() => arma_ols(series(), 0, 0)).toThrow(/positive AR or MA/);
    expect(() => arma_ols(series(), 6, 5)).toThrow(/smaller than/);
  });
});
