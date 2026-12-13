import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import {
  gradient_descent_step,
  momentum_step,
  narrow_quadratic,
  newton_step,
  project_nonnegative,
} from '../src/jax/example/mathematics/optimization.cljs';

beforeAll(() => init('wasm'));

describe('D2L 23 optimization', () => {
  it('shows the narrow bowl and a safe gradient descent step', () => {
    const point = array([1, 1]);
    const next = gradient_descent_step(point, 0.001);

    expect(to_clj(narrow_quadratic(point))).toBeCloseTo(500.5, 5);
    expect(pr_str(to_clj(next))).toBe('[0.9990000128746033 0]');
    dispose([point, next]);
  });

  it('preconditions the bowl with Newton and momentum updates', () => {
    const point = array([1, 1]);
    const velocity = array([0, 0]);
    const newton = newton_step(point);
    const momentum = momentum_step(point, velocity, 0.001, 0.9);

    expect(pr_str(to_clj(newton))).toBe('[0 0]');
    expect(pr_str(to_clj(nth(momentum, 0)))).toBe('[0.9990000128746033 0]');
    dispose([point, velocity, newton, momentum]);
  });

  it('projects onto a convex nonnegative constraint set', () => {
    const point = array([-2, 3]);
    const projected = project_nonnegative(point);
    expect(pr_str(to_clj(projected))).toBe('[0 3]');
    dispose([point, projected]);
  });
});

afterAll(() => {});
