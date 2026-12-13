import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import {
  adam_step,
  bfgs_inverse_update,
  condition_number_diag,
  convexity_gap,
  fixed_step_noise_floor,
  gradient_descent_step,
  kkt_residual,
  momentum_step,
  narrow_quadratic,
  newton_step,
  project_nonnegative,
  safe_step_bound,
  quadratic_lagrangian_residual,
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

  it('checks convexity, KKT projection, and Adam per-coordinate scaling', () => {
    const point = array([-2, 3]);
    const other = array([4, -1]);
    const gap = convexity_gap(point, other, 0.25);
    const kkt = kkt_residual(point);
    const m = array([0, 0]);
    const v = array([0, 0]);
    const adam = adam_step(point, m, v, 0.1, 0.9, 0.999, 1, 1e-8);

    expect(to_clj(gap)).toBeGreaterThanOrEqual(0);
    expect(to_clj(kkt)).toBeCloseTo(0, 5);
    expect(pr_str(to_clj(nth(adam, 0)))).toBe('[-1.8999993801116943 2.8999993801116943]');
    dispose([point, other, gap, kkt, m, v, adam]);
  });

  it('reports smoothness, noise floor, conditioning, and equality dual residual', () => {
    const condition = condition_number_diag(array([1, 1000]));
    const safe = safe_step_bound(1000);
    const noiseFloor = fixed_step_noise_floor(0.001, 1, 4);
    const lagrangian = quadratic_lagrangian_residual(
      array([1, 1]), 2, -2,
    );

    expect(to_clj(condition)).toBeCloseTo(1000, 6);
    expect(to_clj(safe)).toBeCloseTo(0.002, 6);
    expect(to_clj(noiseFloor)).toBeCloseTo(0.002, 6);
    expect(to_clj(lagrangian)).toBeCloseTo(0, 6);
    dispose([condition, safe, noiseFloor, lagrangian]);
  });

  it('performs the BFGS secant inverse-Hessian update', () => {
    const h0 = array([[1, 0], [0, 1]]);
    const displacement = array([1, 0]);
    const gradientChange = array([2, 0]);
    const h1 = bfgs_inverse_update(h0, displacement, gradientChange);
    expect(pr_str(to_clj(h1))).toBe('[[0.5 0] [0 1]]');
    dispose([h0, displacement, gradientChange, h1]);
  });
});

afterAll(() => {});
