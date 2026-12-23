import { describe, expect, it } from 'vitest';
import { clj_to_js } from '@thinking-functionally/kiso/runtime';
import {
  acf, autocovariance, difference, lag, lead, rolling_mean, rolling_sd,
} from '../src/stats/timeseries.cljs';

describe('stats.timeseries', () => {
  it('aligns lag, lead and first differences without collapsing NA positions', () => {
    const values = [1, null, 3, 5, 6];
    expect(clj_to_js(lag(values))).toEqual([null, 1, null, 3, 5]);
    expect(clj_to_js(lead(values, 2))).toEqual([3, 5, 6, null, null]);
    expect(clj_to_js(difference(values))).toEqual([null, null, null, 2, 1]);
  });

  it('matches R ACF normalization on a dense series', () => {
    const values = [1, 2, 3, 4, 5];
    expect(autocovariance(values, 1)).toBeCloseTo(0.8, 14);
    expect(acf(values, 1)).toBeCloseTo(0.4, 14);
    expect(acf(values, 2)).toBeCloseTo(-0.1, 14);
    expect(autocovariance(values, 0)).toBeCloseTo(2, 14);
  });

  it('uses complete observations in rolling means and pairwise ACF', () => {
    const values = [1, null, 3, 5, 6];
    expect(clj_to_js(rolling_mean(values, 3))).toEqual([2, 4, 14 / 3]);
    expect(clj_to_js(rolling_sd(values, 3))[0]).toBeCloseTo(Math.sqrt(2), 14);
    expect(clj_to_js(rolling_sd(values, 3))[1]).toBeCloseTo(Math.sqrt(2), 14);
    expect(clj_to_js(rolling_sd(values, 3))[2]).toBeCloseTo(Math.sqrt(7 / 3), 14);
    expect(acf(values, 1)).toBeCloseTo(0.1271186440677966, 14);
  });
});
