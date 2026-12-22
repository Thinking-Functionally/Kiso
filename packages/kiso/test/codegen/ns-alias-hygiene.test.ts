import { describe, it, expect } from 'vitest';
import { compile } from '../../src/api/compiler.js';

const header = '(ns t (:require [clojure.string :as str]))\n';

describe('bindings that reuse a namespace alias', () => {
  it('does not let a param shadow the imported namespace', async () => {
    const { code } = compile(`${header}(defn f [str] (str/trim str))`);
    const ns = /import \* as (\S+) from 'clojure\/string\.js'/.exec(code)![1]!;
    expect(ns).not.toBe('str');
    expect(code).toContain(`return ${ns}.trim(str);`);
  });

  it('keeps the plain alias when nothing reuses it', () => {
    const { code } = compile(`${header}(defn f [s] (str/trim s))`);
    expect(code).toContain("import * as str from 'clojure/string.js';");
    expect(code).toContain('str.trim(s)');
  });
});

describe('a def that reuses a namespace alias', () => {
  it('does not redeclare the namespace import', () => {
    const { code } = compile(`${header}(def str "a ")\n(def x (str/trim str))`);
    expect(code).toContain("import * as _ns_str from 'clojure/string.js';");
    expect(code).toContain('_ns_str.trim(str)');
  });
});
