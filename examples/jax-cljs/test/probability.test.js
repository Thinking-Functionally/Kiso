import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { get, keyword, nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import {
  bernoulli_nb_log_scores,
  bernoulli_nb_weights,
  fit_bernoulli_nb,
  bernoulli_fisher_information,
  bernoulli_posterior_mean,
  gaussian_log_likelihood,
  gaussian_log_pdf,
  gaussian_mle,
  gaussian_naive_bayes,
  mixture_em_step,
  metropolis_normal_step,
  hoeffding_tail_bound,
  sample_moments,
  standard_error,
  toy_elbo,
  confidence_interval,
  bernoulli_log_pmf,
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

  it('connects likelihood, Fisher information, uncertainty, and concentration', () => {
    const samples = array([1, 2, 3, 4]);
    const likelihood = gaussian_log_likelihood(samples, 2.5, 1.25);
    const fisher = bernoulli_fisher_information(0.5, 100);
    const se = standard_error(samples);
    const bound = hoeffding_tail_bound(100, 0.1, 0, 1);

    expect(Number.isFinite(to_clj(likelihood))).toBe(true);
    expect(to_clj(fisher)).toBeCloseTo(400, 6);
    expect(to_clj(se)).toBeCloseTo(Math.sqrt(5 / 3) / 2, 5);
    expect(to_clj(bound)).toBeCloseTo(2 * Math.exp(-2), 5);
    dispose([samples, likelihood, fisher, se, bound]);
  });

  it('computes a toy ELBO and Gaussian Naive Bayes decision', () => {
    const elbo = toy_elbo(2, 3, 0.5);
    const trainX = array([[0, 0], [0.1, -0.1], [3, 3], [2.9, 3.1]]);
    const trainY = array([0, 0, 1, 1]);
    const query = array([[0.05, 0], [3.05, 3]]);
    const prediction = gaussian_naive_bayes(trainX, trainY, query);

    expect(to_clj(elbo)).toBeLessThanOrEqual(0.01);
    expect(pr_str(to_clj(prediction))).toBe('[0 1]');
    dispose([trainX, trainY, query, prediction]);
  });

  it('covers named densities, confidence intervals, and EM updates', () => {
    const point = array(0);
    const logPdf = gaussian_log_pdf(point, 0, 1);
    const logPmf = bernoulli_log_pmf(array(1), 0.7);
    const samples = array([1, 2, 3, 4]);
    const interval = confidence_interval(samples, 1.96);
    const observations = array([0, 0.2, 9.8, 10]);
    const em = mixture_em_step(observations, array([0, 10]), array([0.5, 0.5]), 1);

    expect(to_clj(logPdf)).toBeCloseTo(-0.5 * Math.log(2 * Math.PI), 5);
    expect(to_clj(logPmf)).toBeCloseTo(Math.log(0.7), 5);
    expect(to_clj(get(interval, keyword('lower')))).toBeLessThan(2.5);
    expect(nth(to_clj(get(em, keyword('means'))), 0)).toBeCloseTo(0.1, 1);
    expect(nth(to_clj(get(em, keyword('means'))), 1)).toBeCloseTo(9.9, 1);
    dispose([point, logPdf, logPmf, samples, interval, observations, em]);
  });

  it('implements D2L 24.11.2 Bernoulli Naive Bayes counting and log scores', () => {
    const x = array([
      [1, 0],
      [1, 0],
      [1, 0],
      [0, 0],
      [1, 0],
      [0, 1],
      [0, 1],
      [0, 1],
      [0, 1],
      [0, 0],
    ]);
    const y = array([1, 1, 1, 1, 0, 0, 0, 0, 0, 0]);
    const smoothed = fit_bernoulli_nb(x, y, 1);
    const unsmoothed = fit_bernoulli_nb(x, y, 0);
    const query = array([[1, 1], [1, 0]]);

    const smoothedTheta = to_clj(get(smoothed, keyword('theta')));
    const unsmoothedTheta = to_clj(get(unsmoothed, keyword('theta')));
    expect(nth(nth(smoothedTheta, 1), 0)).toBeCloseTo(4 / 6, 6);
    expect(nth(nth(smoothedTheta, 1), 1)).toBeCloseTo(1 / 6, 6);
    expect(nth(nth(unsmoothedTheta, 1), 1)).toBeCloseTo(0, 6);

    const scores = bernoulli_nb_log_scores(smoothed, query);
    const affine = bernoulli_nb_weights(smoothed);
    expect(Number.isFinite(nth(nth(to_clj(scores), 0), 0))).toBe(true);
    expect(get(affine, keyword('weights'))).toBeDefined();
    dispose([x, y, smoothed, unsmoothed, query, scores, affine]);
  });

  it('performs a deterministic Metropolis-Hastings kernel step', () => {
    const accepted = metropolis_normal_step(0, 0.5, 0.5);
    const rejected = metropolis_normal_step(0, 5, 0.99);
    expect(accepted).toBe(0.5);
    expect(rejected).toBe(0);
  });
});

afterAll(() => {});
