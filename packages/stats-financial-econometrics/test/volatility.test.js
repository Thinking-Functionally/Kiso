import { describe, expect, it } from 'vitest';
import { clj_to_js } from '@thinking-functionally/kiso/runtime';
import {
  ewma_variance, ewma_volatility, realized_volatility,
} from '../src/stats/finance/volatility.cljs';

describe('financial volatility', () => {
  const returns = () => [0.01, -0.02, 0.015];

  it('matches base R realized volatility with optional annualization', () => {
    expect(realized_volatility(returns())).toBeCloseTo(0.026925824035672518, 14);
    expect(realized_volatility(returns(), 252))
      .toBeCloseTo(0.42743420546325017, 14);
  });

  it('uses the RiskMetrics EWMA recursion with the first squared return as seed', () => {
    const variance = clj_to_js(ewma_variance(returns(), 0.94));
    const volatility = clj_to_js(ewma_volatility(returns(), 0.94));
    [0.0001, 0.000118, 0.00012442]
      .forEach((expected, i) => expect(variance[i]).toBeCloseTo(expected, 16));
    [0.01, 0.010862780491200217, 0.011154371340420761]
      .forEach((expected, i) => expect(volatility[i]).toBeCloseTo(expected, 14));
  });

  it('omits NA returns and rejects all-NA or invalid decay inputs', () => {
    expect(realized_volatility([0.01, null, -0.02])).toBeCloseTo(Math.sqrt(0.0005), 14);
    const variance = clj_to_js(ewma_variance([0.01, null, -0.02], 0.94));
    expect(variance[0]).toBeCloseTo(0.0001, 16);
    expect(variance[1]).toBeNull();
    expect(variance[2]).toBeCloseTo(0.000118, 16);
    expect(() => realized_volatility([null])).toThrow(/observation/);
    expect(() => ewma_variance(returns(), 1)).toThrow(/decay/);
  });
});
