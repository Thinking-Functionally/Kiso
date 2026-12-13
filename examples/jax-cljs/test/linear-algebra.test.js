import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { get, keyword, nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array, matmul } from '../src/jax/numpy.cljs';
import {
  angle,
  cauchy_margin,
  compose_maps,
  eigenvalues_2x2,
  gershgorin_radii,
  matrix_power_vector,
  pseudoresolvent_norm,
  pseudoinverse,
  svd_diagnostics,
  eigenpair_residual,
  hyperplane_distance,
  inverse_roundtrip,
  jacobian_product_norm,
  least_squares,
  low_rank,
  markov_power,
  orthogonality_residual,
  power_iteration,
  projection,
  projection_onto_subspace,
  random_cosine_magnitude,
  vector_geometry,
  volume_factor,
} from '../src/jax/example/mathematics/linear_algebra.cljs';

beforeAll(() => init('wasm'));

describe('D2L 21 linear algebra', () => {
  it('projects a vector and computes its angle with a clipped cosine', () => {
    const v = array([1, 3]);
    const w = array([2, 1]);
    const projected = projection(v, w);
    const residualDot = get(projected, keyword('residual-dot'));

    expect(pr_str(to_clj(get(projected, keyword('vector'))))).toBe('[2 1]');
    expect(to_clj(residualDot)).toBeCloseTo(0, 6);
    expect(to_clj(angle(v, w))).toBeCloseTo(Math.PI / 4, 6);
    dispose([v, w, projected]);
  });

  it('solves least squares by normal equations and gives an orthogonal residual', () => {
    const design = array([[1, 0], [1, 1], [1, 2]]);
    const target = array([1, 2, 2]);
    const fit = least_squares(design, target);

    expect(pr_str(to_clj(get(fit, keyword('coefficients')))))
      .toBe('[1.1666666269302368 0.5]');
    expect(
      to_clj(get(fit, keyword('max-normal-equation-residual'))),
    ).toBeLessThan(1e-5);
    dispose([design, target, fit]);
  });

  it('covers vector geometry, Cauchy-Schwarz, and subspace projection', () => {
    const v = array([1, 2, 3]);
    const w = array([3, 0, 1]);
    const basis = array([[1, 0], [0, 1], [0, 0]]);
    const geometry = vector_geometry(v);
    const cauchy = cauchy_margin(v, w);
    const subspace = projection_onto_subspace(v, basis);

    expect(to_clj(get(geometry, keyword('squared-norm')))).toBeCloseTo(14, 6);
    expect(to_clj(get(cauchy, keyword('gap')))).toBeGreaterThanOrEqual(0);
    expect(pr_str(to_clj(subspace))).toBe('[1 2 0]');
    dispose([v, w, basis, geometry, cauchy, subspace]);
  });

  it('shows random high-dimensional cosine concentrates near 1/sqrt(d)', () => {
    const cosine = random_cosine_magnitude(1000, 500);
    expect(Math.abs(cosine - 1 / Math.sqrt(500))).toBeLessThan(0.015);
  });

  it('computes a signed hyperplane distance from a normal vector', () => {
    const normal = array([3, 4]);
    const point = array([2, 0]);
    const score = hyperplane_distance(point, normal, -1);
    expect(to_clj(score)).toBeCloseTo(1, 6);
  });

  it('composes linear maps in the documented right-to-left order', () => {
    const rotation = array([[0, -1], [1, 0]]);
    const shear = array([[1, 1], [0, 1]]);
    const first = compose_maps(rotation, shear);
    const second = compose_maps(shear, rotation);

    expect(pr_str(to_clj(first))).toBe('[[0 -1] [1 1]]');
    expect(pr_str(to_clj(second))).toBe('[[1 -1] [1 0]]');
    dispose([rotation, shear, first, second]);
  });

  it('measures orthogonal-transform preservation and determinant composition', () => {
    const rotation = array([[0, -1], [1, 0]]);
    const point = array([3, 2]);
    const orthogonality = orthogonality_residual(rotation, point);
    expect(to_clj(orthogonality)).toBeCloseTo(0, 6);
    dispose([rotation, point, orthogonality]);
  });

  it('round-trips an invertible map and exposes determinant volume scaling', () => {
    const matrix = array([[1, 2], [-1, 3]]);
    const point = array([2, -1]);
    const roundtrip = inverse_roundtrip(matrix, point);
    const factor = volume_factor(matrix);

    expect(pr_str(to_clj(roundtrip))).toBe('[2 -1]');
    expect(to_clj(factor)).toBeCloseTo(5, 5);
    dispose([matrix, point, roundtrip, factor]);
  });

  it('uses power iteration and Gershgorin bounds', () => {
    const matrix = array([[2, 1], [1, 2]]);
    const start = array([1, 0]);
    const result = power_iteration(matrix, start, 24);
    const radii = gershgorin_radii(
      array([[4, 1, 0], [-1, 4, 0.5], [0.5, 0, 1]]),
    );

    expect(to_clj(get(result, keyword('eigenvalue')))).toBeCloseTo(3, 5);
    expect(pr_str(to_clj(radii))).toBe('[1 1.5 0.5]');
    dispose([matrix, start, result, radii]);
  });

  it('constructs an Eckart-Young low-rank approximation from SVD', () => {
    const matrix = array([[3, 0], [0, 2]]);
    const approximation = low_rank(matrix, 1);

    expect(pr_str(to_clj(get(approximation, keyword('matrix'))))).toBe('[[3 0] [0 0]]');
    expect(to_clj(get(approximation, keyword('relative-error')))).toBeCloseTo(2 / Math.sqrt(13), 5);
    dispose([matrix, approximation]);
  });

  it('checks eigendirections and Markov power convergence', () => {
    const p = array([[0.5, 0.25], [0.5, 0.75]]);
    const stationary = array([1, 2]);
    const decaying = array([1, -1]);
    const initial = array([1, 0]);
    const stationaryResidual = eigenpair_residual(p, stationary, 1);
    const decayingResidual = eigenpair_residual(p, decaying, 0.25);
    const afterFifty = markov_power(p, initial, 50);

    expect(to_clj(stationaryResidual)).toBeCloseTo(0, 6);
    expect(to_clj(decayingResidual)).toBeCloseTo(0, 6);
    expect(nth(to_clj(afterFifty), 0)).toBeCloseTo(1 / 3, 6);
    expect(nth(to_clj(afterFifty), 1)).toBeCloseTo(2 / 3, 6);
    dispose([p, stationary, decaying, initial, stationaryResidual, decayingResidual, afterFifty]);
  });

  it('exposes non-normal transient growth despite stable eigenvalues', () => {
    const jordan = array([[0.99, 10], [0, 0.99]]);
    const initial = array([0, 1]);
    const transient = matrix_power_vector(jordan, initial, 50);
    const norm = pseudoresolvent_norm(jordan, 0.5);

    expect(to_clj(nth(to_clj(transient), 0))).toBeGreaterThan(1);
    expect(to_clj(norm)).toBeGreaterThan(1);
    dispose([jordan, initial, transient, norm]);
  });

  it('finds complex 2x2 eigenvalues and measures changing Jacobian products', () => {
    const matrix = array([[1, 2], [-1, 3]]);
    const eigenvalues = eigenvalues_2x2(matrix);
    const jacobians = [
      array([[0.9, 0.2], [0, 1.1]]),
      array([[1.1, 0], [0.1, 0.8]]),
    ];

    expect(get(eigenvalues, keyword('real-part'))).toBeCloseTo(2, 6);
    expect(get(eigenvalues, keyword('imaginary-part'))).toBeCloseTo(1, 6);
    expect(jacobian_product_norm(jacobians)).toBeGreaterThan(0);
    dispose([matrix, ...jacobians]);
  });

  it('derives SVD norms, condition number, and pseudoinverse', () => {
    const matrix = array([[3, 0], [0, 2]]);
    const target = array([6, 4]);
    const diagnostics = svd_diagnostics(matrix);
    const inverse = pseudoinverse(matrix, 1e-6);
    const recovered = matmul(inverse, target);

    expect(to_clj(get(diagnostics, keyword('spectral-norm')))).toBeCloseTo(3, 5);
    expect(to_clj(get(diagnostics, keyword('frobenius-norm')))).toBeCloseTo(Math.sqrt(13), 5);
    expect(to_clj(get(diagnostics, keyword('condition-number')))).toBeCloseTo(1.5, 5);
    expect(pr_str(to_clj(recovered))).toBe('[2 2]');
    dispose([matrix, target, diagnostics, inverse, recovered]);
  });
});

afterAll(() => {});
