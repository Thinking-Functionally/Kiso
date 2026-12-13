import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array, square } from '../src/jax/numpy.cljs';
import {
  directional_derivative,
  finite_difference,
  gradient_quadratic,
  hessian_quadratic,
  jacobian_rotation,
  taylor2,
} from '../src/jax/example/mathematics/calculus.cljs';

beforeAll(() => init('wasm'));

describe('D2L 22 calculus and autodiff', () => {
  it('compares finite differences with exact autodiff', () => {
    const x = array(2);
    const numerical = to_clj(finite_difference(square, x, 1e-3));
    const exact = to_clj(gradient_quadratic(x));

    expect(numerical).toBeCloseTo(4, 3);
    expect(exact).toBeCloseTo(4, 6);
    dispose([x]);
  });

  it('computes directional derivatives, Jacobians, and Hessians', () => {
    const x = array([1, 2]);
    const direction = array([3, 4]);
    const directional = directional_derivative(x, direction);
    const jacobian = jacobian_rotation(x);
    const hessian = hessian_quadratic(x);

    expect(to_clj(directional)).toBeCloseTo(22, 5);
    expect(pr_str(to_clj(jacobian))).toBe('[[0 -1] [1 0]]');
    expect(pr_str(to_clj(hessian))).toBe('[[2 0] [0 2]]');
    dispose([x, direction]);
  });

  it('builds the second-order Taylor approximation', () => {
    const center = array([1, 1]);
    const point = array([1.25, 0.75]);
    const approximation = taylor2(center, point);
    expect(to_clj(approximation)).toBeCloseTo(2.125, 5);
    dispose([center, point]);
  });
});

afterAll(() => {});
