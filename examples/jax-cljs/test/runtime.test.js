import { describe, expect, it } from 'vitest';
import { get, hashMap, keyword, nth, pr_str, vector } from '@thinking-functionally/kiso/runtime';
import {
  add,
  array,
  dispose,
  grad,
  init,
  hessian,
  jit,
  jacfwd,
  jvp,
  multiply,
  ref_count as refCount,
  scoped,
  sum,
  square,
  to_clj as toClj,
  vmap,
  vjp,
} from '../src/jax/runtime.cljs';

// Correctness baseline for the move-semantics boundary. These tests verify that
// wrapper calls retain caller inputs, transforms lower/lift pytrees, and
// scope/compiled-function disposal preserve ownership on WASM deterministically.
await init('wasm');

describe('jax runtime ownership', () => {
  it('keeps caller inputs alive and transfers only the scoped result', () => {
    const x = array([1, 2]);
    const result = scoped(() => add(x, 2));

    expect(refCount(x)).toBe(1);
    expect(pr_str(toClj(result))).toBe('[3 4]');
    dispose(result);
    dispose(x);
  });

  it('lifts gradients over a params tree without consuming caller arrays', () => {
    const params = { w: array([1, 2]) };
    const loss = (tree) => sum(square(get(tree, keyword('w'))));

    const gradient = grad(loss)(params);

    expect(refCount(params.w)).toBe(1);
    expect(pr_str(toClj(gradient))).toBe('{:w [2 4]}');
    dispose(gradient);
    dispose(params);
  });

  it('keeps inputs alive through jit and vmap', () => {
    const x = array([1, 2, 3]);
    const compiled = jit((value) => add(square(value), 1));
    const vectorized = vmap((value) => add(square(value), 1));
    const compiledResult = compiled(x);
    const vectorizedResult = vectorized(x);

    expect(pr_str(toClj(compiledResult))).toBe('[2 5 10]');
    expect(pr_str(toClj(vectorizedResult))).toBe('[2 5 10]');
    expect(refCount(x)).toBe(1);
    compiled.dispose();
    dispose([x, compiledResult, vectorizedResult]);
  });

  it('camel-cases kebab transform options', () => {
    let staticType;
    const compiled = jit(
      (x, n) => {
        staticType = typeof n;
        return add(x, n);
      },
      hashMap(keyword('static-argnums'), vector(1)),
    );
    const x = array([1, 2]);
    const result = compiled(x, 7);

    expect(staticType).toBe('number');
    expect(pr_str(toClj(result))).toBe('[8 9]');
    compiled.dispose();
    dispose([x, result]);
  });

  it('computes a jvp over primals and tangent trees', () => {
    const x = array([2, 3]);
    const tangent = array([1, 4]);
    const result = jvp(
      (value) => multiply(value, value),
      [x],
      [tangent],
    );

    expect(pr_str(toClj(nth(result, 0)))).toBe('[4 9]');
    expect(pr_str(toClj(nth(result, 1)))).toBe('[4 24]');
    expect(x.refCount).toBe(1);
    expect(tangent.refCount).toBe(1);
    dispose([x, tangent, result]);
  });

  it('wraps vjp pullbacks as ownership-safe Clojure callables', () => {
    const x = array([2, 3]);
    const cotangent = array(1);
    const result = vjp((value) => sum(square(value)), [x]);
    const output = nth(result, 0);
    const pullback = nth(result, 1);
    const gradient = pullback(cotangent);

    expect(pr_str(toClj(gradient))).toBe('[[4 6]]');
    pullback.dispose();
    expect(x.refCount).toBe(1);
    expect(cotangent.refCount).toBe(1);
    dispose([x, cotangent, output, gradient]);
  });

  it('exposes Jacobian and Hessian transforms', () => {
    const x = array([2, 3]);
    const jacobian = jacfwd((value) => multiply(value, value))(x);
    const h = hessian((value) => sum(square(value)))(x);

    expect(pr_str(toClj(jacobian))).toBe('[[4 0] [0 6]]');
    expect(pr_str(toClj(h))).toBe('[[2 0] [0 2]]');
    expect(x.refCount).toBe(1);
    dispose([x, jacobian, h]);
  });
});
