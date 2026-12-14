import { beforeAll, describe, expect, it } from 'vitest';
import { get, keyword, nth } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array, sum } from '../src/jax/numpy.cljs';
import {
  fano_bound,
  cross_entropy,
  entropy,
  infonce_loss,
  fisher_divergence_gaussian,
  jensen_shannon,
  mix_score,
  kl_divergence,
  ksd2_ustat,
  linear_kernel,
  mmd2_gaussian_rbf,
  mmd2_unbiased,
  mmd_witness,
  quadratic_kernel,
  quartic_score_matching_theta,
  rbf_kernel,
  sinkhorn,
  stein_expectation,
  wasserstein1_cdf,
  wasserstein2_gaussian,
  mutual_information,
  perplexity,
  score_matching_1d,
  total_variation,
  wasserstein_1d,
} from '../src/jax/example/mathematics/information.cljs';

beforeAll(() => init('wasm'));

describe('D2L 25 information theory', () => {
  it('relates entropy, cross-entropy, and KL divergence', () => {
    const p = array([0.5, 0.5]);
    const q = array([0.25, 0.75]);
    const h = to_clj(entropy(p));
    const ce = to_clj(cross_entropy(p, q));
    const kl = to_clj(kl_divergence(p, q));

    expect(h).toBeCloseTo(Math.log(2), 5);
    expect(ce).toBeCloseTo(h + kl, 5);
    dispose([p, q]);
  });

  it('computes mutual information of independent joint variables as zero', () => {
    const joint = array([[0.25, 0.25], [0.25, 0.25]]);
    expect(to_clj(mutual_information(joint))).toBeCloseTo(0, 5);
    dispose(joint);
  });

  it('connects perplexity, JS divergence, and total variation', () => {
    const p = array([0.5, 0.5]);
    const q = array([1, 0]);
    const pp = perplexity(p, q);
    const tv = total_variation(p, q);
    const js = jensen_shannon(p, q);

    expect(Number.isFinite(to_clj(pp))).toBe(true);
    expect(to_clj(tv)).toBeCloseTo(0.5, 6);
    expect(to_clj(js)).toBeGreaterThanOrEqual(0);
    dispose([p, q, pp, tv, js]);
  });

  it('computes a stable InfoNCE loss and mutual-information lower bound', () => {
    const similarities = array([[2, 0.2], [0.1, 1.8]]);
    const loss = infonce_loss(similarities);
    expect(to_clj(loss)).toBeLessThan(0.5);
    expect(Math.log(2) - to_clj(loss)).toBeGreaterThanOrEqual(0);
    dispose([similarities, loss]);
  });

  it('covers transport, score matching, and Fano bounds', () => {
    const source = array([0, 1]);
    const target = array([1, 2]);
    const wasserstein = wasserstein_1d(source, target);
    const samples = array([-1, 1]);
    const score = score_matching_1d(samples, -1);
    const fano = fano_bound(0.1, 10);

    expect(to_clj(wasserstein)).toBeCloseTo(1, 6);
    expect(to_clj(score)).toBeCloseTo(-0.5, 6);
    expect(to_clj(fano)).toBeLessThan(1);
    dispose([source, target, wasserstein, samples, score, fano]);
  });

  it('D2L 25.4.1 estimates MMD^2 with linear, quadratic, and RBF kernels', () => {
    const x = array([0, 1]);
    const y = array([0, 1]);
    // Linear kernel: within terms are 0, cross mean is 0.25, so -0.5.
    const same = mmd2_unbiased(x, y, linear_kernel);
    expect(to_clj(same)).toBeCloseTo(-0.5, 5);
    const rbf = mmd2_unbiased(array([0, 0]), array([5, 5]), rbf_kernel(1));
    expect(to_clj(rbf)).toBeCloseTo(2, 4); // 1 + 1 - 2*exp(-12.5) ~ 2
    dispose(rbf);

    // Linear kernel k=ab: unbiased estimate compares mean features.
    const u = array([1, 1, 1]);
    const v = array([3, 3, 3]);
    const lin = mmd2_unbiased(u, v, linear_kernel);
    const quad = mmd2_unbiased(u, v, quadratic_kernel);
    expect(to_clj(lin)).toBeCloseTo(4, 5); // (1-3)^2
    expect(to_clj(quad)).toBeCloseTo(4 + 64, 4); // (1-3)^2 + (1-9)^2
    dispose([x, y, same, u, v, lin, quad]);
  });

  it('D2L 25.4.1 matches the closed-form Gaussian RBF MMD^2 and witness', () => {
    // N(0,1) vs N(d,1): 2/sqrt(3) * (1 - exp(-d^2/6)) at ell=1.
    expect(mmd2_gaussian_rbf(0, 1, 0.5, 1, 1)).toBeCloseTo(0.047, 3);
    expect(mmd2_gaussian_rbf(0, 1, 8, 1, 1)).toBeCloseTo(1.155, 3);
    // N(0,1) vs N(0,4): 3^-1/2 + 9^-1/2 - 2*6^-1/2
    expect(mmd2_gaussian_rbf(0, 1, 0, 2, 1)).toBeCloseTo(0.0942, 4);

    const p = array([-0.5, 0, 0.5]);
    const q = array([2.5, 3, 3.5]);
    const grid = array([0, 3]);
    const w = mmd_witness(grid, p, q, rbf_kernel(1));
    expect(nth(to_clj(w), 0)).toBeGreaterThan(0);
    expect(nth(to_clj(w), 1)).toBeLessThan(0);
    dispose([p, q, grid, w]);
  });

  it('D2L 25.4.2.3 computes W1 from CDF gaps and W2 between Gaussians', () => {
    const atoms = array([0, 1, 2, 3, 4, 5]);
    const p = array([0.3, 0.2, 0.25, 0.1, 0.1, 0.05]);
    const q = array([0.05, 0.1, 0.1, 0.25, 0.2, 0.3]);
    const w1 = wasserstein1_cdf(atoms, p, q);
    expect(to_clj(w1)).toBeCloseTo(1.7, 5);
    expect(wasserstein2_gaussian(0, 1, 3, 5)).toBeCloseTo(5, 10); // sqrt(9+16)
    dispose([atoms, p, q, w1]);
  });

  it('D2L 25.4.2.4 Sinkhorn iterations meet both marginals', () => {
    const atoms = [0, 1, 2, 3, 4, 5];
    const cost = array(atoms.map((a) => atoms.map((b) => (a - b) ** 2)));
    const p = array([0.3, 0.2, 0.25, 0.1, 0.1, 0.05]);
    const q = array([0.05, 0.1, 0.1, 0.25, 0.2, 0.3]);
    const result = sinkhorn(p, q, cost, 2.0, 1e-5, 10000);
    const plan = get(result, keyword('plan'));
    expect(to_clj(get(result, keyword('cost')))).toBeCloseTo(4.065, 2);
    expect(get(result, keyword('iterations'))).toBeLessThan(200);
    expect(nth(to_clj(sum(plan, 0)), 5)).toBeCloseTo(0.3, 4);
    expect(nth(to_clj(sum(plan, 1)), 0)).toBeCloseTo(0.3, 4);
    dispose([cost, p, q, plan, get(result, keyword('cost'))]);
  });

  it('D2L 25.5.1 mixture score and Gaussian Fisher divergence', () => {
    const x = array([-5, 0, 5]);
    const w = array([0.7, 0.3]);
    const mus = array([-5, 5]);
    const sigmas = array([1, 1]);
    const score = mix_score(x, w, mus, sigmas);
    // At a mode the responsibility is ~1, so the score is that mode's spring.
    expect(nth(to_clj(score), 0)).toBeCloseTo(0, 4);
    expect(nth(to_clj(score), 2)).toBeCloseTo(0, 4);
    // Weighted valley point: s(0) = m*tanh(-c_w) with c_w=0.5*log(7/3), m=5.
    expect(nth(to_clj(score), 1)).toBeCloseTo(5 * Math.tanh(-0.5 * Math.log(0.7 / 0.3)), 4);
    expect(fisher_divergence_gaussian(0, 1, 1, 1)).toBeCloseTo(0.5, 10);
    expect(fisher_divergence_gaussian(0, 2, 2, 2)).toBeCloseTo(0.125, 10);
    dispose([x, w, mus, sigmas, score]);
  });

  it('D2L 25.5.2 fits the quartic by score matching and applies Stein tests', () => {
    const x = array([1, -1, 2]);
    // theta = 3*mean(x^2)/mean(x^6) = 3*2 / (66/3) = 6/22
    expect(to_clj(quartic_score_matching_theta(x))).toBeCloseTo(6 / 22, 5);

    // Stein operator of N(0,1) with g=x: mean(1 - x^2) is 0 for unit second moment.
    const s = array([-1, 1]);
    const scores = array([1, -1]); // score -x at the samples
    const ones = array([1, 1]);
    expect(to_clj(stein_expectation(ones, s, scores))).toBeCloseTo(0, 6);
    // g=1 (g'=0): mean(g*s_Q)=mean(score)
    const shifted = array([1, 2]);
    expect(to_clj(stein_expectation(array([0, 0]), array([1, 1]), array([-1, -2])))).toBeCloseTo(-1.5, 6);
    dispose([x, s, scores, ones, shifted]);
  });

  it('D2L 25.5.3 kernel Stein discrepancy U-statistic', () => {
    // Two points x=0,1 with score s=0: kappa(0,1)=d2k=(1-1)*k=0 -> KSD^2=0.
    const flat = ksd2_ustat(array([0, 1]), array([0, 0]), 1);
    expect(to_clj(flat)).toBeCloseTo(0, 6);
    // x=0,2 with scores (1,-1), d=-2: kappa = (-1 - 2 - 2 - 3) * e^-2.
    const kappa = -8 * Math.exp(-2);
    const value = ksd2_ustat(array([0, 2]), array([1, -1]), 1);
    expect(to_clj(value)).toBeCloseTo(kappa, 5);
    dispose([flat, value]);
  });
});
