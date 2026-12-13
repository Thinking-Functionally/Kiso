import { beforeAll, describe, expect, it } from 'vitest';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import {
  cross_entropy,
  entropy,
  kl_divergence,
  mutual_information,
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
});
