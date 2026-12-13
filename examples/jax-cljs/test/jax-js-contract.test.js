import { describe, expect, it } from 'vitest';
import * as jax from '@jax-js/jax';

/**
 * Pins the upstream exports required by the thin bridge. A version upgrade
 * should fail here before wrapper behavior produces misleading runtime errors.
 */
describe('@jax-js/jax public exports', () => {
  it('exposes the wrapper minimum surface', () => {
    expect(jax.init).toBeTypeOf('function');
    expect(jax.numpy).toBeTypeOf('object');
    expect(jax.grad).toBeTypeOf('function');
    expect(jax.jit).toBeTypeOf('function');
    expect(jax.vmap).toBeTypeOf('function');
  });
});
