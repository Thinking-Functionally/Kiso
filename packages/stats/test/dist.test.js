// Expected values come from R 4.6.2 (d/p/q functions and RNGkind("L'Ecuyer-CMRG")).
import { describe, expect, it } from 'vitest';
import { clj_to_js, hash_map, keyword, vector } from '@thinking-functionally/kiso/runtime';
import * as d from '../src/stats/dist.cljs';

const close = (actual, expected, tolerance = 1e-10) => {
  if (!Number.isFinite(expected) || expected === 0) expect(actual).toBe(expected);
  else expect(Math.abs(actual / expected - 1), `${actual} != ${expected}`).toBeLessThan(tolerance);
};
const all = (f, dist, xs, expected, tolerance) =>
  xs.forEach((x, i) => close(f(dist, x), expected[i], tolerance));
const probabilities = [0.001, 0.2, 0.5, 0.975];
const options = (object) =>
  hash_map(...Object.entries(object).flatMap(([k, v]) => [keyword(k), v]));
const gamma = () => d.gamma(options({ shape: 2, rate: 0.5 }));

describe('continuous distributions', () => {
  it('normal, including both far tails', () => {
    const n = d.normal(1, 2);
    close(d.pdf(n, 1.3), 0.197239665453944);
    close(d.log_pdf(n, 1.3), -1.62333571376462);
    all(d.cdf, d.normal(), [-30, -2, 0.3, 1.7],
      [4.90671392714819e-198, 0.0227501319481792, 0.617911422188953, 0.955434537241457]);
    all(d.quantile, n, [1e-10, ...probabilities],
      [-11.7226818048081, -5.18046461233563, -0.683242467145828, 1, 4.91992796908011]);
  });

  it('uniform and exponential', () => {
    const u = d.uniform(2, 6);
    close(d.pdf(u, 3), 0.25);
    close(d.cdf(u, 3), 0.25);
    close(d.quantile(u, 0.25), 3);
    const e = d.exponential(2);
    close(d.pdf(e, 0.7), 0.493193927883213);
    close(d.cdf(e, 0.7), 0.753403036058394);
    close(d.quantile(e, 0.9), 1.15129254649702);
    close(d.pdf(e, 0), 2);
  });

  it('gamma and chi-squared', () => {
    close(d.pdf(gamma(), 1.5), 0.177137457277881);
    all(d.cdf, gamma(), [0.1, 1.5, 40], [0.00120910427425029, 0.173358532703224, 0.999999956715774]);
    const quantiles = [0.0908040355389791, 1.64877661806597, 3.35669398003332, 11.1432867818778];
    all(d.quantile, gamma(), probabilities, quantiles);
    all(d.quantile, d.chi_squared(4), probabilities, quantiles);
    close(d.pdf(d.chi_squared(4), 3), 0.167347620111322);
    const small = d.gamma(options({ shape: 0.3 }));
    close(d.cdf(small, 0.5), 0.813811804674393);
    close(d.quantile(small, 0.001), 6.97269909678335e-11, 1e-9);
  });

  it('takes gamma rate or scale by name, never both', () => {
    close(d.pdf(d.gamma(options({ shape: 2, scale: 2 })), 1.5), 0.177137457277881);
    expect(() => d.gamma(options({ shape: 2, rate: 1, scale: 1 }))).toThrow(/rate or scale/);
    expect(() => d.gamma(options({ rate: 1 }))).toThrow(/shape/);
  });

  it('beta, t and F', () => {
    const b = d.beta(2, 5);
    close(d.pdf(b, 0.3), 2.1609);
    close(d.cdf(b, 0.3), 0.579825);
    all(d.quantile, b, probabilities,
      [0.00825549278774668, 0.139880688269958, 0.26444998329566, 0.641234578997675]);
    const t = d.student_t(5);
    close(d.pdf(t, 1.3), 0.158476735728982);
    all(d.cdf, t, [-2, 1.3], [0.0509697394149292, 0.874849682914661]);
    all(d.quantile, t, [0.2, 0.975], [-0.919543780240826, 2.57058183563631]);
    const f = d.f_dist(4, 9);
    close(d.pdf(f, 1.5), 0.265023602800958);
    all(d.cdf, f, [0.01, 1.5], [0.000239794885587927, 0.718914360665651]);
    all(d.quantile, f, probabilities,
      [0.0206293982590957, 0.406124667247371, 0.905803854396826, 4.71807845812819]);
  });
});

describe('discrete distributions', () => {
  it('binomial', () => {
    const b = d.binomial(10, 0.3);
    close(d.pdf(b, 3), 0.266827932);
    all(d.cdf, b, [0, 3, 9], [0.0282475249, 0.6496107184, 0.9999940951]);
    all(d.quantile, b, probabilities, [0, 2, 3, 6]);
    close(d.pdf(d.binomial(1000, 0.5), 500), 0.0252250181783608);
    expect([d.pdf(b, 2.5), d.pdf(b, -1), d.pdf(d.binomial(4, 0), 0)]).toEqual([0, 0, 1]);
  });

  it('poisson', () => {
    const p = d.poisson(3.5);
    close(d.pdf(p, 2), 0.184958973461701);
    all(d.cdf, p, [0, 2, 10], [0.0301973834223185, 0.320847198862134, 0.998980605562383]);
    all(d.quantile, p, probabilities, [0, 2, 3, 8]);
    close(d.cdf(d.poisson(1000), 1000), 0.508409367168506);
  });
});

describe('edge cases, as in R', () => {
  it('densities at the boundary of the support', () => {
    close(d.pdf(d.gamma(options({ shape: 0.5 })), 0), Infinity);
    close(d.pdf(gamma(), 0), 0);
    close(d.pdf(d.beta(0.5, 2), 0), Infinity);
    close(d.pdf(d.beta(2, 1), 1), 2);
    close(d.pdf(d.f_dist(2, 5), 0), 1);
  });

  it('end points and exact steps of quantiles', () => {
    const b = d.binomial(10, 0.3);
    expect([d.quantile(b, 0), d.quantile(b, 1), d.quantile(b, d.cdf(b, 3))]).toEqual([0, 10, 3]);
    expect([d.quantile(d.normal(), 0), d.quantile(d.normal(), 1)]).toEqual([-Infinity, Infinity]);
    expect(d.quantile(d.normal(), 1.5)).toBeNaN();
  });

  it('keeps NA and NaN apart and rejects invalid parameters', () => {
    for (const f of [d.pdf, d.log_pdf, d.cdf, d.quantile]) {
      expect(f(d.normal(), null)).toBeNull();
      expect(f(gamma(), NaN)).toBeNaN();
    }
    expect(() => d.normal(0, -1)).toThrow(/sd/);
    expect(() => d.binomial(2.5, 0.5)).toThrow(/n must/);
    expect(() => d.uniform(1, 1)).toThrow(/max/);
  });

  it('has cdf 0 and 1 at the infinities', () => {
    const dists = [d.normal(), d.uniform(), d.exponential(), d.beta(2, 3), d.student_t(3),
      d.f_dist(3, 4), d.binomial(5, 0.5), d.poisson(2)];
    for (const dist of dists) {
      expect([d.cdf(dist, -Infinity), d.cdf(dist, Infinity)]).toEqual([0, 1]);
      expect(d.pdf(dist, Infinity)).toBe(0);
    }
  });

  it('reports support, mean and variance', () => {
    const facts = (dist) => [clj_to_js(d.support(dist)), d.mean(dist), d.variance(dist)];
    expect(facts(gamma())).toEqual([[0, Infinity], 4, 8]);
    expect(facts(d.binomial(10, 0.5))).toEqual([[0, 10], 5, 2.5]);
    expect(facts(d.student_t(2))).toEqual([[-Infinity, Infinity], 0, Infinity]);
    expect(d.mean(d.student_t(1))).toBeNaN();
  });
});

describe('sampling', () => {
  it('generates the same uniforms as R L’Ecuyer-CMRG', () => {
    const r = d.rng_from_state(vector(12345, 12345, 12345, 12345, 12345, 12345));
    [0.12701112204657714, 0.3185275653967945, 0.30918601558327008, 0.82584686292711362, 0.2216299157820229]
      .forEach((e) => close(d.uniform01(r), e, 1e-15));
  });

  it('is reproducible from a seed and advances the generator', () => {
    const draw = (r) => clj_to_js(d.sample(d.normal(), r, 5));
    const r = d.rng(42);
    const first = draw(r);
    expect(draw(d.rng(42))).toEqual(first);
    expect(draw(r)).not.toEqual(first);
    expect(draw(d.rng(43))).not.toEqual(first);
    expect(typeof d.sample(d.poisson(3), r)).toBe('number');
  });

  it('matches the mean and variance of the distribution', () => {
    for (const dist of [d.normal(3, 2), gamma(), d.binomial(10, 0.3)]) {
      const xs = clj_to_js(d.sample(dist, d.rng(1), 4000));
      const mean = xs.reduce((a, b) => a + b, 0) / xs.length;
      const variance = xs.reduce((a, b) => a + (b - mean) ** 2, 0) / (xs.length - 1);
      expect(Math.abs(mean - d.mean(dist))).toBeLessThan(5 * Math.sqrt(d.variance(dist) / xs.length));
      close(variance, d.variance(dist), 0.15);
    }
  }, 30_000);
});
