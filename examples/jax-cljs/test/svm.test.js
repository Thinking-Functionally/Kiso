import { afterAll, beforeAll, describe, expect, it } from 'vitest';
import { count, get, keyword, nth, pr_str } from '@thinking-functionally/kiso/runtime';
import { dispose, init, to_clj } from '../src/jax/core.cljs';
import { array, multiply } from '../src/jax/numpy.cljs';
import {
  decision,
  dual_intercept,
  kernel_decision,
  kernel_predict,
  predict,
  rbf_gram,
  extract_support_vectors,
  train_linear_svm,
  train_dual_svm,
  train_step,
} from '../src/jax/example/svm.cljs';

beforeAll(() => init('wasm'));

describe('linear SVM example', () => {
  it('matches the article worked primal gradient step', () => {
    const params = {
      w: array([1, 0]),
      b: array(0),
    };
    const x = array([[0.5, 1]]);
    const y = array([1]);

    const result = train_step(params, x, y, 0.1, 0.1);
    const nextParams = nth(result, 0);
    const loss = nth(result, 1);

    expect(pr_str(to_clj(get(nextParams, keyword('w'))))).toBe('[1.0399999618530273 0.10000000149011612]');
    expect(to_clj(get(nextParams, keyword('b')))).toBeCloseTo(0.1, 6);
    expect(to_clj(loss)).toBeCloseTo(0.55, 6);
    dispose([params, x, y, nextParams, loss]);
  });

  it('computes the RBF Gram matrix with the article values', () => {
    const samples = array([[0, 0], [1, 1], [3, 4]]);
    const gram = rbf_gram(samples, samples, 0.5);
    const values = to_clj(gram);

    expect(values.count).toBe(3);
    expect(nth(nth(values, 0), 0)).toBeCloseTo(1, 6);
    expect(nth(nth(values, 0), 1)).toBeCloseTo(Math.exp(-1), 6);
    expect(nth(nth(values, 0), 2)).toBeCloseTo(Math.exp(-12.5), 6);
    dispose([samples, gram]);
  });

  it('predicts RBF decisions from support-vector coefficients', () => {
    const x = array([[-2], [0], [2]]);
    const supportVectors = array([[-1], [1]]);
    const alphaY = array([-1, 1]);
    const intercept = array(0);

    const scores = kernel_decision(x, supportVectors, alphaY, intercept, 0.5);
    const labels = kernel_predict(x, supportVectors, alphaY, intercept, 0.5);

    expect(pr_str(to_clj(labels))).toBe('[-1 0 1]');
    const scoreValues = to_clj(scores);
    expect(nth(scoreValues, 0)).toBeLessThan(0);
    expect(nth(scoreValues, 2)).toBeGreaterThan(0);
    dispose([x, supportVectors, alphaY, intercept, scores, labels]);
  });

  it('trains a separable linear model while disposing generated history', () => {
    const params = {
      w: array([0, 0]),
      b: array(0),
    };
    const x = array([[-2, -1], [-1, -2], [1, 2], [2, 1]]);
    const y = array([-1, -1, 1, 1]);

    const result = train_linear_svm(params, x, y, 0.01, 0.2, 20);
    const finalParams = nth(result, 0);
    const finalLoss = nth(result, 1);
    const labels = predict(finalParams, x);

    expect(pr_str(to_clj(labels))).toBe('[-1 -1 1 1]');
    expect(to_clj(finalLoss)).toBeLessThan(0.2);
    expect(params.w.refCount).toBe(1);
    expect(params.b.refCount).toBe(1);
    expect(pr_str(to_clj(decision(finalParams, x))).length).toBeGreaterThan(0);
    dispose([params, x, y, finalParams, finalLoss, labels]);
  });

  it('trains the constrained RBF C-SVM dual on an XOR dataset', () => {
    const x = array([[-1, -1], [-1, 1], [1, -1], [1, 1]]);
    const y = array([1, -1, -1, 1]);
    const gram = rbf_gram(x, x, 1);
    const alpha = array([0, 0, 0, 0]);
    const result = train_dual_svm(alpha, gram, y, 10, 0.2, 400);
    const trainedAlpha = nth(result, 0);
    const objective = nth(result, 1);
    const coefficients = multiply(trainedAlpha, y);
    const intercept = dual_intercept(gram, trainedAlpha, y, 10);
    const scores = kernel_predict(x, x, coefficients, intercept, 1);

    const alphaValues = to_clj(trainedAlpha);
    for (let index = 0; index < 4; index += 1) {
      const value = nth(alphaValues, index);
      expect(value).toBeGreaterThanOrEqual(-1e-5);
      expect(value).toBeLessThanOrEqual(10.00001);
    }
    expect(Math.abs(
      nth(alphaValues, 0) - nth(alphaValues, 1)
      - nth(alphaValues, 2) + nth(alphaValues, 3),
    )).toBeLessThan(1e-3);
    expect(pr_str(to_clj(scores))).toBe('[1 -1 -1 1]');
    expect(to_clj(objective)).toBeGreaterThan(0);
    const support = extract_support_vectors(x, y, trainedAlpha, 1e-4);
    expect(count(get(support, keyword('indices')))).toBeGreaterThan(0);
    dispose([x, y, gram, alpha, trainedAlpha, objective, coefficients, intercept, scores, support]);
  });
});

afterAll(() => {});
