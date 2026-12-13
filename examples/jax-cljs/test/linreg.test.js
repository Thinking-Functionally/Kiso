import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { get, keyword, nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import { train_step } from '../src/jax/example/linreg.cljs';

beforeAll(() => init('wasm'));

// End-to-end Kiso consumer test: JS only enters to construct/assert data, while
// the model, value-and-grad transform, JIT, pytree update, and readback come
// from .cljs source.
describe('Kiso linear regression example', () => {
  it('runs a jitted value-and-grad step over a params map', () => {
    const params = {
      w: array([[0]]),
      b: array([0]),
    };
    const xs = array([[0], [1]]);
    const ys = array([[1], [3]]);

    const step = train_step(params, xs, ys);
    const nextParams = nth(step, 0);
    const loss = nth(step, 1);
    const lossValue = to_clj(loss);

    expect(pr_str(to_clj(get(nextParams, keyword('w'))))).toBe('[[0.30000001192092896]]');
    expect(pr_str(to_clj(get(nextParams, keyword('b'))))).toBe('[0.4000000059604645]');
    expect(lossValue).toBe(5);
    dispose([params, xs, ys, nextParams, loss]);
  });
});

afterAll(() => {});
