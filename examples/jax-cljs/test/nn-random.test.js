import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import { relu } from '../src/jax/nn.cljs';
import { key, normal } from '../src/jax/random.cljs';

beforeAll(() => init('wasm'));

// NN outputs and PRNG keys are both caller-owned jax arrays. These tests guard
// the shared rule that wrapped functions never consume reusable operands.
describe('jax nn and random wrappers', () => {
  it('keeps returned arrays owned by the caller', () => {
    const activated = relu(array([-2, 0, 3]));
    expect(pr_str(to_clj(activated))).toBe('[0 0 3]');
    dispose(activated);
  });

  it('does not consume random keys', () => {
    const rng = key(7);
    const sample = normal(rng, [4]);

    expect(pr_str(to_clj(sample)).length).toBeGreaterThan(2);
    expect(rng.refCount).toBe(1);
    dispose([rng, sample]);
  });
});

afterAll(() => {});
