import { describe, it, expect } from 'vitest';
import { compile } from '../../src/api/compiler.js';

const js = (src: string) => compile(src, { target: 'js' }).code;

describe('unimplemented clojure.core names', () => {
  it('are compile errors, as functions, values or macros', () => {
    for (const src of ['(array-iter 0)', '(map m3-fmix [1])', '(specify! a b)', '(cljs.core/array-iter 0)']) {
      expect(() => js(src), src).toThrow(/is a clojure\.core name that Kiso does not implement/);
    }
  });

  it('do not claim names the module binds itself, or host names', () => {
    for (const src of [
      '(defn array-iter [x] x) (array-iter 0)',
      '(declare m3-fmix) (defn f [] (m3-fmix 1)) (defn m3-fmix [x] x)',
      '(defn f [specify!] (specify! 1))',
      '(let [array-iter inc] (array-iter 0))',
      '(ns p (:require [a.b :refer [array-iter]])) (array-iter 0)',
      '(js/eval "1")',
    ]) {
      expect(() => js(src), src).not.toThrow();
    }
  });

  it('lets the module redefine or rebind the names of added macros', () => {
    for (const src of [
      '(defn delay [ms] ms) (delay 100)',
      '(defn f [delay] (delay 100))',
      '(let [vswap! vector] (vswap! 1 2))',
      '(ns p (:require [a.b :refer [amap]])) (amap 1)',
    ]) {
      expect(js(src), src).not.toMatch(/make_delay|vreset_m|alength/);
    }
    expect(js('(delay 100)')).toMatch(/make_delay/);
  });
});
