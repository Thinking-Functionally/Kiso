import { describe, it, expect } from 'vitest';
import { compile } from '../../src/api/compiler.js';

const js = (src: string) => compile(src, { target: 'js' }).code;

describe('unimplemented clojure.core names', () => {
  it('are compile errors, as functions, values or macros', () => {
    for (const src of ['(volatile! 0)', '(map update-vals [1])', '(amap a i r 0)', '(cljs.core/volatile! 0)']) {
      expect(() => js(src), src).toThrow(/is a clojure\.core name that Kiso does not implement/);
    }
  });

  it('do not claim names the module binds itself, or host names', () => {
    for (const src of [
      '(defn volatile! [x] x) (volatile! 0)',
      '(declare update-vals) (defn f [] (update-vals 1)) (defn update-vals [x] x)',
      '(defn f [amap] (amap 1))',
      '(let [volatile! inc] (volatile! 0))',
      '(ns p (:require [a.b :refer [volatile!]])) (volatile! 0)',
      '(js/eval "1")',
    ]) {
      expect(() => js(src), src).not.toThrow();
    }
  });
});
