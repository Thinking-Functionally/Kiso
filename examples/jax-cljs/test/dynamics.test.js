import { beforeAll, describe, expect, it } from 'vitest';
import { get, keyword, nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array } from '../src/jax/numpy.cljs';
import {
  flow_matching_loss,
  gaussian_score,
  linear_adjoint_rate_gradient,
  ou_variance_evolution,
  euler_maruyama_step,
  euler_step,
  exponential_decay,
  integrate,
  neural_ode_one_step_rate_gradient,
  ou_exact_step,
  rotation_field,
  rk4_step,
  solve_ivp,
  stability_multiplier,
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

  it('solves an explicit initial-value problem with absolute time', () => {
    const initial = array([1]);
    const field = exponential_decay(-1);
    const solution = solve_ivp(field, 2, 3, initial, 0.1, rk4_step);
    const state = get(solution, keyword('state'));

    expect(get(solution, keyword('time'))).toBeCloseTo(3, 10);
    expect(get(solution, keyword('steps'))).toBe(10);
    expect(nth(to_clj(state), 0)).toBeCloseTo(Math.exp(-1), 4);
    dispose([initial, solution]);
  });

  it('uses absolute time for a nonautonomous IVP', () => {
    const initial = array([0]);
    const field = (_x, time) => array([time]);
    const solution = solve_ivp(field, 0, 1, initial, 0.1, rk4_step);

    expect(nth(to_clj(get(solution, keyword('state'))), 0)).toBeCloseTo(0.5, 6);
    dispose([initial, solution]);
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

  it('checks linear stability, OU transition, and flow/Neural ODE gradients', () => {
    const stable = stability_multiplier(-10, 0.05);
    const ou = ou_exact_step(array(2), 1, 0, 0.1);
    const source = array([1, 2]);
    const target = array([3, 4]);
    const flowLoss = flow_matching_loss(source, target);
    const neuralGradient = neural_ode_one_step_rate_gradient(array(0.2), 0.1);

    expect(to_clj(stable)).toBeCloseTo(0.5, 6);
    expect(to_clj(ou)).toBeCloseTo(2 * Math.exp(-0.1), 5);
    expect(to_clj(flowLoss)).toBeCloseTo(0, 5);
    expect(to_clj(neuralGradient)).toBeCloseTo(-0.09789824, 5);
    dispose([stable, ou, source, target, flowLoss, neuralGradient]);
  });

  it('tracks OU Fokker-Planck variance and Gaussian score', () => {
    const stateVariance = ou_variance_evolution(0, 1, 1, 0.5);
    const score = gaussian_score(array([1, -1]), stateVariance);

    expect(to_clj(stateVariance)).toBeCloseTo((1 - Math.exp(-1)) / 2, 6);
    expect(nth(to_clj(score), 0)).toBeCloseTo(-2 / (1 - Math.exp(-1)), 6);
    dispose([stateVariance, score]);
  });

  it('checks a closed-form continuous adjoint gradient for a linear ODE', () => {
    const gradient = linear_adjoint_rate_gradient(0.2, 1.5, 1, 1);
    const terminal = Math.exp(0.2 * 1.5);
    const direct = (terminal - 1) * terminal * 1.5;
    expect(to_clj(gradient)).toBeCloseTo(direct, 6);
    dispose(gradient);
  });
});
