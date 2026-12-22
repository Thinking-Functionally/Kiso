import { describe, it, expect } from 'vitest';
import { compile } from '../../src/api/compiler.js';

const use = (template: string) => () => compile(`(ns t)\n(defmacro m [] \`${template})\n(m)`);

describe('binding a plain name inside syntax-quote', () => {
  it.each(['(let [a 1] a)', '(fn [a] a)', '(loop [a 1] a)', '(letfn [(f [] 1)] (f))', '(try 1 (catch :default e 2))'])(
    'is rejected like ClojureScript: %s',
    (template) => {
      for (const target of ['js'] as const) expect(use(template)).toThrow(/name#|~'/);
    },
  );
});

describe('assertions written in a macro template', () => {
  it('still report expected and actual for =', () => {
    const { code } = compile('(ns t)\n(defmacro c [x] `(is (= 1 ~x)))\n(c (foo))', { testMacros: true });
    expect(code).toContain('actual:');
  });
});
