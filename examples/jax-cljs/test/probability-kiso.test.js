import { describe, expect, it } from 'vitest';
import { bins_to_density_check as binsToDensityCheck } from '../src/jax/example/mathematics/probability_test.cljs';

describe('Kiso D2L probability tests', () => {
  it('implements 24.1.1.1 in Kiso source', () => {
    expect(binsToDensityCheck()).toBe(true);
  });
});
