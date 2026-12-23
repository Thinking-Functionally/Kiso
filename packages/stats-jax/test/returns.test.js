import { beforeAll, describe, expect, it } from 'vitest';
import { clj_to_js } from '@thinking-functionally/kiso/runtime';
import {
  covariance_matrix, log_returns,
} from '@thinking-functionally/stats-financial-econometrics/src/returns.cljs';
import {
  covariance_matrix as jax_covariance_matrix,
  init,
  log_returns as jax_log_returns,
} from '../src/stats/jax/returns.cljs';

beforeAll(() => init('wasm'));

describe('stats-jax finance equivalence', () => {
  it('matches the CPU Float64 log-return semantics', () => {
    const prices = Float64Array.from([100, 102, 101, 105, 99, 110]);
    const cpu = clj_to_js(log_returns(prices));
    const accelerated = clj_to_js(jax_log_returns(prices));
    expect(accelerated).toHaveLength(cpu.length);
    cpu.forEach((expected, i) => expect(accelerated[i]).toBeCloseTo(expected, 12));
  });

  it('rejects NA instead of changing semantics or silently falling back', () => {
    expect(() => jax_log_returns([100, null, 101])).toThrow(/dense values/);
    expect(() => jax_log_returns([100, 0, 101])).toThrow(/finite positive/);
  });

  it('matches the CPU covariance matrix on dense observations', () => {
    const matrix = [
      [1, 2, 5],
      [2, 1, 7],
      [3, 6, 4],
      [5, 4, 2],
      [6, 3, 8],
    ];
    const cpu = clj_to_js(covariance_matrix(matrix));
    const accelerated = clj_to_js(jax_covariance_matrix(matrix));
    accelerated.forEach((row, i) =>
      row.forEach((value, j) => expect(value).toBeCloseTo(cpu[i][j], 12)));
    expect(() => jax_covariance_matrix([[1, 2], [3]])).toThrow(/same length/);
  });
});
