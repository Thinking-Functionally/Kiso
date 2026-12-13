import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { get, keyword, nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import {
  bernoulli_posterior_mean,
  gaussian_mle,
  sample_moments,
} from '../src/jax/example/mathematics/probability.cljs';

beforeAll(() => init('wasm'));

describe('D2L 24 probability and statistics', () => {
  it('computes sample mean and variance', () => {
    const samples = array([1, 2, 3, 4]);
    const moments = sample_moments(samples);
    expect(to_clj(get(moments, keyword('mean')))).toBeCloseTo(2.5, 6);
    expect(to_clj(get(moments, keyword('variance')))).toBeCloseTo(1.25, 6);
    dispose([samples, moments]);
  });

  it('computes Gaussian maximum-likelihood parameters', () => {
    const samples = array([1, 2, 3, 4]);
    const mle = gaussian_mle(samples);
    expect(to_clj(get(mle, keyword('mean')))).toBeCloseTo(2.5, 6);
    expect(to_clj(get(mle, keyword('variance')))).toBeCloseTo(1.25, 6);
    dispose([samples, mle]);
  });

  it('updates a beta prior for Bernoulli observations', () => {
    const posterior = bernoulli_posterior_mean(1, 1, 9, 13);
    expect(to_clj(posterior)).toBeCloseTo(10 / 15, 6);
  });
});

afterAll(() => {});
