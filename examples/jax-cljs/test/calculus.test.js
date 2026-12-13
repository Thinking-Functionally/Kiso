import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { get, keyword, nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { add, array, divide, square, subtract } from '../src/jax/numpy.cljs';
import {
  matrix_product_vjp,
  normal_integral,
  newton_scalar,
  directional_derivative,
  dual_add,
  dual_exp,
  dual_mul,
  dual_number,
  dual_sin,
  finite_difference,
  gradient_quadratic,
  graph_output_and_gradient,
  hessian_quadratic,
  left_riemann_sum,
  jacobian_rotation,
  logsumexp_gradient,
  leibniz_uniform_derivative,
  relu_network_gradient,
  score_function_estimate,
  softplus_derivatives,
  taylor2,
  pathwise_estimate,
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

  it('checks softplus derivatives and D2L log-sum-exp softmax gradients', () => {
    const point = array(0);
    const softplus = softplus_derivatives(point);
    const xy = array([0, Math.log(2)]);
    const gradient = logsumexp_gradient(xy);

    expect(to_clj(get(softplus, keyword('first')))).toBeCloseTo(0.5, 6);
    expect(to_clj(get(softplus, keyword('second')))).toBeCloseTo(0.25, 6);
    expect(nth(to_clj(gradient), 0)).toBeCloseTo(1 / 3, 6);
    expect(nth(to_clj(gradient), 1)).toBeCloseTo(2 / 3, 6);
    dispose([point, softplus, xy, gradient]);
  });

  it('evaluates scalar graph backprop and a matrix/ReLU layer gradient', () => {
    const inputs = array([1, 1, -2, 1]);
    const graph = graph_output_and_gradient(inputs);
    const x = array([1, 1]);
    const reluGradient = relu_network_gradient(x);

    expect(to_clj(nth(graph, 0))).toBeCloseTo(26896, 4);
    expect(pr_str(to_clj(nth(graph, 1)))).toBe('[73472 73472 -68224 -68224]');
    expect(pr_str(to_clj(reluGradient))).toBe('[2 4]');
    dispose([inputs, graph, x, reluGradient]);
  });

  it('integrates a function numerically and compares expectation gradients', () => {
    const integral = left_riemann_sum(
      (x) => divide(x, add(1, square(x))),
      0, 2, 1e-3,
    );
    const samples = array([-1.25, 0, 1.25]);
    const score = score_function_estimate(samples, 1.5);
    const pathwise = pathwise_estimate(samples, 1.5);

    expect(integral).toBeCloseTo(Math.log(5) / 2, 3);
    expect(to_clj(pathwise)).toBeCloseTo(3, 5);
    expect(Number.isFinite(to_clj(score))).toBe(true);
    dispose([samples]);
  });

  it('checks Newton, matrix VJP, and Gaussian integration', () => {
    const root = newton_scalar(2, (x) => subtract(square(x), 2), 5);
    const x = array([[1, 2]]);
    const weights = array([[3], [4]]);
    const vjp = matrix_product_vjp(x, weights);
    const gaussian = normal_integral(-1, 1, 0.002);

    expect(to_clj(root)).toBeCloseTo(Math.sqrt(2), 6);
    expect(pr_str(to_clj(vjp))).toBe('[[3 4]]');
    expect(gaussian).toBeCloseTo(0.682689, 3);
    dispose([x, weights, vjp]);
  });

  it('implements D2L dual-number forward mode from scratch', () => {
    const x = dual_number(1.3, 1);
    const x2 = dual_mul(x, x);
    const result = dual_add(dual_sin(x2), dual_exp(x));
    const exact = 2 * 1.3 * Math.cos(1.3 * 1.3) + Math.exp(1.3);

    expect(get(result, keyword('value'))).toBeCloseTo(Math.sin(1.3 * 1.3) + Math.exp(1.3), 12);
    expect(get(result, keyword('tangent'))).toBeCloseTo(exact, 12);
  });

  it('adds the moving-boundary term from the Leibniz rule', () => {
    const derivative = leibniz_uniform_derivative(2);
    expect(get(derivative, keyword('interior'))).toBeCloseTo(-0.5, 12);
    expect(get(derivative, keyword('boundary'))).toBeCloseTo(1, 12);
    expect(get(derivative, keyword('total'))).toBeCloseTo(0.5, 12);
  });
});

afterAll(() => {});
