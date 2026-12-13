import { describe, expect, it } from 'vitest';
import * as jax from '@jax-js/jax';

describe('@jax-js/jax public exports', () => {
  it('exposes the wrapper minimum surface', () => {
    expect(jax.init).toBeTypeOf('function');
    expect(jax.numpy).toBeTypeOf('object');
    expect(jax.grad).toBeTypeOf('function');
    expect(jax.jit).toBeTypeOf('function');
    expect(jax.vmap).toBeTypeOf('function');
  });
});
