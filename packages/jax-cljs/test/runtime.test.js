import { beforeAll, describe, expect, it } from 'vitest';
import { clj_to_js } from '@thinking-functionally/kiso/runtime';
import { dispose, init, scoped, to_clj } from '../src/jax/core.cljs';
import { add, array } from '../src/jax/numpy.cljs';

beforeAll(() => init('wasm'));

describe('@thinking-functionally/jax-cljs', () => {
  it('owns array temporaries and returns ordinary Clojure data', () => {
    const result = scoped(() => {
      const values = array([1, 2, 3], { dtype: 'float64' });
      return add(values, 2);
    });
    expect(clj_to_js(to_clj(result))).toEqual([3, 4, 5]);
    dispose(result);
  });
});
