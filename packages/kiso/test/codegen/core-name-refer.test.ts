import { describe, it, expect } from 'vitest';
import { compile } from '../../src/api/compiler.js';

describe('core names referred from another namespace', () => {
  it('aliases the runtime import so the referred name wins', () => {
    const { code } = compile('(ns a (:require [b :refer [filterv]]))\n(def x (filterv even? [1]))');
    expect(code).toMatch(/\bfilterv as _rt_filterv\b/);
    expect(code).toMatch(/filterv\(even_p/);
  });
});
