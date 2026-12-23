import { beforeAll, describe, expect, it } from 'vitest';
import { clj_to_js } from '@thinking-functionally/kiso/runtime';
import { log_returns } from '@thinking-functionally/stats-financial-econometrics/src/returns.cljs';
import { init, log_returns as jax_log_returns } from '../src/stats/jax/returns.cljs';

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
});
