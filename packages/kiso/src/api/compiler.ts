// Public API — compile, read, analyze, generate.
//
// Single-entry-point for compiling ClojureScript to JavaScript.

import { setMacroTarget, setTestMacros } from '../analyzer/macros.js';
import { resolveAsyncNs } from '../analyzer/async-ns.js';
import { expandUserMacros } from '../analyzer/macro-expander.js';
import '../analyzer/test-macros.js';
import { linkModules, topLevelNames, type NsLoader } from '../codegen-as/modules.js';
import { injectPrelude } from '../codegen-as/prelude.js';
import { readStr, readAllStr } from '../reader/reader.js';
import { Analyzer } from '../analyzer/analyzer.js';
import { emit, emitModuleWithMappings, type CodegenHook } from '../codegen/emitter.js';
import { SourceMapBuilder, type SourceMapV3 } from '../codegen/sourcemap.js';
import type { Form } from '../reader/form.js';
import type { Node } from '../analyzer/node.js';
import { CompileError, wrapError } from './errors.js';
import { compileAs } from '../codegen-as/compile.js';

export type CompileOptions = {
  filename?: string;
  sourceMap?: boolean;
  codegenHooks?: Record<string, CodegenHook>;
  /** Backend to generate code with. Defaults to 'js'. */
  target?: 'js' | 'as';
  /** Reader-conditional features, most preferred first. Defaults: JS `['cljs']` for .cljc, AS `['as','cljs']`. */
  features?: string[];
  /** AS target only: resolves project-local `(:require ...)` namespaces by inlining them. */
  loadNs?: NsLoader;
  /** Enable the clojure.test subset macros (deftest/is/testing/are); used by the tests/clj harness. */
  testMacros?: boolean;
  /** AS target only: entry points that must be defined. */
  exports?: string[];
  /** AS target only: serverless handler def name (exported as `kiso_handle`). */
  worker?: string;
};

export type CompileResult = {
  code: string;
  map?: SourceMapV3;
};

const analyzer = new Analyzer();

/** Read a single form from source. */
export function read(source: string): Form | null {
  return readStr(source);
}

/** Read all forms from source. */
export function readAll(source: string): Form[] {
  return readAllStr(source);
}

/** Analyze a form into a Node. */
export function analyze(form: Form): Node {
  return analyzer.analyze(form);
}

/** Generate JavaScript from a Node. */
export function generate(node: Node): string {
  return emit(node);
}

/** Extract namespace name from the first (ns ...) form, if present. */
/** Names brought in by `(:require [lib :refer [...]])`. */
function referredNames(forms: Form[]): string[] {
  const out: string[] = [];
  const visit = (f: Form, referring: boolean): void => {
    if (f.data.type === 'symbol' && referring) out.push(f.data.name);
    if (f.data.type !== 'list' && f.data.type !== 'vector') return;
    let next = referring;
    for (const item of f.data.items) {
      visit(item, next);
      next = item.data.type === 'keyword' && item.data.name === 'refer';
    }
  };
  for (const f of forms) {
    if (f.data.type !== 'list') continue;
    const head = f.data.items[0]?.data;
    if (head?.type === 'symbol' && head.name === 'ns') visit(f, false);
  }
  return out;
}

function extractNsName(forms: Form[]): string | null {
  if (forms.length === 0) return null;
  const first = forms[0]!;
  if (first.data.type !== 'list' || first.data.items.length < 2) return null;
  const head = first.data.items[0]!;
  if (head.data.type !== 'symbol' || head.data.name !== 'ns') return null;
  const nameForm = first.data.items[1]!;
  if (nameForm.data.type !== 'symbol') return null;
  return nameForm.data.ns ? `${nameForm.data.ns}.${nameForm.data.name}` : nameForm.data.name;
}

/** Deep-walk forms, replacing keyword ns "__auto__" with the actual namespace. */
function resolveAutoKeywords(forms: Form[], nsName: string): Form[] {
  function walkForm(form: Form): Form {
    const d = form.data;
    if (d.type === 'keyword' && d.ns === '__auto__') {
      return { ...form, data: { type: 'keyword', ns: nsName, name: d.name } };
    }
    if (d.type === 'list' || d.type === 'vector' || d.type === 'set') {
      return { ...form, data: { ...d, items: d.items.map(walkForm) } };
    }
    if (d.type === 'map') {
      return { ...form, data: { ...d, items: d.items.map(walkForm) } };
    }
    if (d.type === 'tagged') {
      return { ...form, data: { ...d, form: walkForm(d.form) } };
    }
    return form;
  }
  return forms.map(walkForm);
}

/** Compile ClojureScript source to JavaScript. */
export function compile(source: string, options?: CompileOptions): CompileResult {
  const filename = options?.filename;

  let forms: Form[];
  try {
    const isCljc = filename?.endsWith('.cljc') ?? false;
    const features = options?.features ?? (options?.target === 'as' ? ['as', 'cljs'] : isCljc ? ['cljs'] : null);
    forms = resolveAsyncNs(readAllStr(source, features));
    if (options?.loadNs || options?.target === 'as') forms = linkModules(forms, options.loadNs ?? (() => null), features ?? [], options.target !== 'as');
    setMacroTarget(options?.target === 'as' ? 'as' : 'js');
    setTestMacros(options?.testMacros === true);
    forms = expandUserMacros(forms);
    if (options?.target === 'as') forms = injectPrelude(forms, new Set(topLevelNames(forms)));
  } catch (err) {
    setMacroTarget('js');
    setTestMacros(false);
    throw wrapError(err, 'read', filename);
  }

  const nsName = extractNsName(forms);
  if (nsName) {
    forms = resolveAutoKeywords(forms, nsName);
  }

  let nodes: Node[];
  setMacroTarget(options?.target === 'as' ? 'as' : 'js');
  setTestMacros(options?.testMacros === true);
  try {
    analyzer.moduleNames = new Set([...topLevelNames(forms), ...referredNames(forms)]);
    nodes = forms.map((f) => {
      try {
        return analyzer.analyze(f);
      } catch (err) {
        // Attach source location from the form being analyzed
        throw new CompileError(
          err instanceof Error ? err.message : String(err),
          'analyze',
          filename,
          f.line,
          f.col,
        );
      }
    });
  } catch (err) {
    if (err instanceof CompileError) throw err;
    throw wrapError(err, 'analyze', filename);
  } finally {
    setMacroTarget('js');
    setTestMacros(false);
  }

  if (options?.target === 'as') {
    return compileAs({ forms, nodes, filename, exports: options.exports, worker: options.worker });
  }

  let code: string;
  let mappings: { nodeIndex: number; genLine: number }[];
  try {
    const hooks = options?.codegenHooks ? new Map(Object.entries(options.codegenHooks)) : undefined;
    ({ code, mappings } = emitModuleWithMappings(nodes, hooks));
  } catch (err) {
    throw wrapError(err, 'codegen', filename);
  }

  let map: SourceMapV3 | undefined;
  if (options?.sourceMap) {
    const fname = filename ?? 'input.cljs';
    const builder = new SourceMapBuilder(fname.replace(/\.cljs$/, '.js'), fname, source);
    for (const m of mappings) {
      const form = forms[m.nodeIndex];
      if (form) {
        builder.addMapping(m.genLine, 0, form.line, form.col);
      }
    }
    map = builder.toJSON();
  }

  return { code, map };
}
