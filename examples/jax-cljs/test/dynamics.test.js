import { beforeAll, describe, expect, it } from 'vitest';
import { nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import {
  euler_maruyama_step,
  euler_step,
  exponential_decay,
  integrate,
  rotation_field,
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

  it('integrates a rotation and advances an Ornstein-Uhlenbeck SDE', () => {
    const initial = array([1, 0]);
    const orbit = integrate(rk4_step, rotation_field, initial, 0.1, 10);
    const state = array([2]);
    const noise = array([0.5]);
    const drift = exponential_decay(-1);
    const sde = euler_maruyama_step(drift, state, noise, 0.1, 1);

    const end = to_clj(orbit);
    expect(Math.hypot(nth(end, 0), nth(end, 1))).toBeCloseTo(1, 2);
    expect(nth(to_clj(sde), 0)).toBeCloseTo(1.958113883, 5);
    dispose([initial, orbit, state, noise, sde]);
  });
});
