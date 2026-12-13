import { beforeAll, describe, expect, it } from 'vitest';
import { nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import {
  euler_step,
  exponential_decay,
  rk4_step,
} from '../src/jax/example/mathematics/dynamics.cljs';

beforeAll(() => init('wasm'));

describe('D2L 26 dynamics and flows', () => {
  it('advances an exponential decay with Euler and RK4', () => {
    const point = array([1]);
    const field = exponential_decay(-1);
    const euler = euler_step(field, point, 0.1);
    const rk4 = rk4_step(field, point, 0.1);

    expect(nth(to_clj(euler), 0)).toBeCloseTo(0.9, 5);
    expect(nth(to_clj(rk4), 0)).toBeCloseTo(Math.exp(-0.1), 4);
    dispose([point, euler, rk4]);
  });
});
