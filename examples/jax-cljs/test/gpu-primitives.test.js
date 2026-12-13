import { beforeAll, describe, expect, it } from 'vitest';
import { get, keyword, nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { conv } from '../src/jax/lax.cljs';
import { array } from '../src/jax/numpy.cljs';
import { dot_product_attention as dotProductAttention } from '../src/jax/nn.cljs';
import { cholesky, raw as rawLinalg, solve } from '../src/jax/numpy/linalg.cljs';
import { rfft } from '../src/jax/numpy/fft.cljs';

beforeAll(() => init('wasm'));

// WASM is the deterministic functional baseline for GPU-oriented primitives.
// Browser backend placement and throughput are tested separately by gpu.html.
describe('GPU-oriented primitives', () => {
  it('runs an ownership-safe NCHW convolution', () => {
    const input = array([[[[1, 2], [3, 4]]]]);
    const kernel = array([[[[1, 1], [1, 1]]]]);

    const output = conv(input, kernel, [1, 1], 'VALID');

    expect(pr_str(to_clj(output))).toBe('[[[[10]]]]');
    expect(input.refCount).toBe(1);
    expect(kernel.refCount).toBe(1);
    dispose([input, kernel, output]);
  });

  it('runs scaled dot-product attention with retained operands', () => {
    const query = array([[[0]]]);
    const key = array([[[0]], [[0]]]);
    const value = array([[[2]], [[4]]]);

    const output = dotProductAttention(query, key, value);

    expect(pr_str(to_clj(output))).toBe('[[[3]]]');
    expect(query.refCount).toBe(1);
    expect(key.refCount).toBe(1);
    expect(value.refCount).toBe(1);
    dispose([query, key, value, output]);
  });

  it('solves systems and computes Cholesky factors without consuming inputs', () => {
    const matrix = array([[4, 6], [6, 25]]);
    const rhs = array([14, 37]);

    const factor = cholesky(matrix);
    const solution = solve(matrix, rhs);

    expect(pr_str(to_clj(factor))).toBe('[[2 0] [3 4]]');
    expect(pr_str(to_clj(solution))).toBe('[2 1]');
    expect(rawLinalg).toBeDefined();
    expect(matrix.refCount).toBe(1);
    expect(rhs.refCount).toBe(1);
    dispose([matrix, rhs, factor, solution]);
  });

  it('returns ownership-safe real FFT component trees', () => {
    const input = array([1, 2, 3, 4]);
    const spectrum = rfft(input);
    const data = to_clj(spectrum);

    expect(pr_str(get(data, keyword('real')))).toBe('[10 -2 -2]');
    const imag = get(data, keyword('imag'));
    expect(pr_str(nth(imag, 0))).toBe('0');
    expect(pr_str(nth(imag, 1))).toBe('2');
    expect(Math.abs(nth(imag, 2))).toBeLessThan(1e-6);
    expect(input.refCount).toBe(1);
    dispose([input, spectrum]);
  });
});
