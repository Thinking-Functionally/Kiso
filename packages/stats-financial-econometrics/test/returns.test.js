// Expected values come from equivalent base R formulas.
import { describe, expect, it } from 'vitest';
import { clj_to_js } from '@thinking-functionally/kiso/runtime';
import {
  annualized, covariance, covariance_matrix, cumulative_returns, drawdown, log_returns, rolling_mean,
  rolling_sd, simple_returns, correlation,
} from '../src/stats/finance/returns.cljs';

const close = (actual, expected, tolerance = 1e-12) => {
  expect(actual.length).toBe(expected.length);
  expected.forEach((e, i) =>
    expect(Math.abs(actual[i] - e), `${actual[i]} != ${e}`)
      .toBeLessThan(tolerance * Math.abs(e) + 1e-14));
};
const values = () => Float64Array.from([100, 102, 101, 105, 99, 110]);

describe('financial returns', () => {
  it('matches R simple, log, cumulative, and drawdown formulas', () => {
    close(clj_to_js(simple_returns(values())),
      [0.02, -0.00980392156862745, 0.039603960396039604,
        -0.05714285714285714, 0.1111111111111111]);
    close(clj_to_js(log_returns(values())),
      [0.019802627296178876, -0.0098522964430109994,
        0.038839833316263395, -0.058840500022933284, 0.10536051565782678]);
    close(clj_to_js(cumulative_returns(simple_returns(values()))),
      [0.02, 0.01, 0.05, -0.01, 0.1]);
    close(clj_to_js(drawdown(values())),
      [0, 0, -0.009803921568627416, 0, -0.057142857142857162, 0]);
  });

  it('annualizes sample mean and volatility like R', () => {
    close(clj_to_js(annualized(log_returns(values()), 252)),
      [4.80363306213798, 0.96377943928498089], 1e-13);
  });

  it('computes rolling moments and pairwise covariance like R', () => {
    const x = [1, 2, 3, null, 5, 6];
    close(clj_to_js(rolling_mean(x, 3)), [2, 2.5, 4, 5.5]);
    close(clj_to_js(rolling_sd(x, 3)), [1, 0.70710678118654757,
      1.4142135623730951, 0.70710678118654757]);
    const y = [2, 1, 6, 4, 3, 8];
    const pairwiseX = [1, 2, 3, 5, 6, null];
    expect(covariance(pairwiseX, y)).toBeCloseTo(1.3999999999999997, 14);
    expect(correlation(pairwiseX, y)).toBeCloseTo(0.35098854739473007, 14);
  });

  it('computes an R sample covariance matrix for observations', () => {
    const matrix = clj_to_js(covariance_matrix([
      [1, 2, 5],
      [2, 1, 7],
      [3, 6, 4],
      [5, 4, 2],
      [6, 3, 8],
    ]));
    close(matrix[0], [4.3, 1.4, 0.15]);
    close(matrix[1], [1.4, 3.7, -2.55]);
    close(matrix[2], [0.15, -2.55, 5.7]);
  });

  it('keeps NA positions and rejects invalid finance inputs', () => {
    expect(clj_to_js(simple_returns([100, null, 102]))).toEqual([null, null]);
    const cumulative = clj_to_js(cumulative_returns([0.1, null, 0.2]));
    expect(cumulative[0]).toBeCloseTo(0.1, 14);
    expect(cumulative[1]).toBeNull();
    expect(cumulative[2]).toBeCloseTo(0.32, 14);
    expect(() => simple_returns([0, 1])).toThrow(/zero price/);
    expect(() => log_returns([-1, 2])).toThrow(/positive/);
    expect(() => rolling_mean([1, 2], 0)).toThrow(/positive integer/);
    expect(() => covariance([1], [1, 2])).toThrow(/same length/);
  });
});
