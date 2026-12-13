import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { hashMap, keyword, pr_str } from '@thinking-functionally/kiso/runtime';
import {
  block_until_ready,
  default_device,
  device_put,
  devices,
  dispose,
  dtype,
  init,
  item,
  shape,
  size,
  to_clj,
  to_clj_async,
  raw,
} from '../src/jax/core.cljs';
import { array, add, raw as rawNumpy, sum } from '../src/jax/numpy.cljs';

beforeAll(() => init('wasm'));

describe('jax.numpy wrapper', () => {
  it('supports wrapped operations while retaining raw access', () => {
    const x = array([1, 2, 3]);
    const y = add(x, x, x);

    expect(sum(y).item()).toBe(18);
    expect(rawNumpy).toBe(raw.numpy);
    dispose([x, y]);
  });

  it('converts wrapped results to Clojure data', () => {
    const x = array([[1, 2], [3, 4]]);
    expect(pr_str(to_clj(x))).toBe('[[1 2] [3 4]]');
    dispose(x);
  });

  it('converts keyword dtypes to jax-js dtype constants', () => {
    const x = array(
      [1, 2],
      hashMap(keyword('dtype'), keyword('int32')),
    );

    expect(x.dtype).toBe(rawNumpy.int32);
    dispose(x);
  });

  it('exposes non-consuming metadata and async readback', async () => {
    const x = array([[1, 2], [3, 4]]);

    expect(pr_str(shape(x))).toBe('[2 2]');
    expect(dtype(x)).toBe('float32');
    expect(size(x)).toBe(4);
    expect(pr_str(await to_clj_async(x))).toBe('[[1 2] [3 4]]');
    expect(await block_until_ready(x)).toBe(x);
    expect(x.refCount).toBe(1);
    dispose(x);
  });

  it('supports device selection and scalar readback without consuming inputs', async () => {
    const x = array([4]);
    const moved = await device_put(x, 'wasm');

    expect(pr_str(devices())).toContain(':wasm');
    expect(default_device()).toBe(keyword('wasm'));
    expect(item(x)).toBe(4);
    expect(moved).toBe(x);
    expect(x.refCount).toBe(2);
    dispose([x, moved]);
  });
});

afterAll(() => {});
