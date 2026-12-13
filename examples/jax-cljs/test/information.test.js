import { beforeAll, describe, expect, it } from 'vitest';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import {
  fano_bound,
  cross_entropy,
  entropy,
  infonce_loss,
  jensen_shannon,
  kl_divergence,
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
});
