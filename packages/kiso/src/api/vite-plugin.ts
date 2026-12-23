// Vite Plugin — Transform .cljs/.cljc files to JavaScript.

import { compile } from './compiler.js';
import { CompileError } from './errors.js';
import type { CodegenHook } from '../codegen/emitter.js';
import { existsSync, readFileSync } from 'node:fs';
import { resolve, dirname, parse, relative, isAbsolute, sep } from 'node:path';

export type CljsPluginOptions = {
  codegenHooks?: Record<string, CodegenHook>;
};

type HotUpdateCtx = {
  file: string;
  modules: unknown[];
};

type ViteConfig = {
  resolve?: { alias?: Record<string, string> };
};

type VitePlugin = {
  name: string;
  config: () => ViteConfig;
  resolveId: (source: string, importer: string | undefined) => string | null;
  transform: (code: string, id: string) => { code: string; map?: unknown } | null;
  handleHotUpdate: (ctx: HotUpdateCtx) => unknown[] | undefined;
};

type PackageManifest = {
  dependencies?: Record<string, string>;
  devDependencies?: Record<string, string>;
  optionalDependencies?: Record<string, string>;
  peerDependencies?: Record<string, string>;
  kiso?: {
    namespaces?: string[];
    sourceRoot?: string;
  };
};

type PackageInfo = {
  root: string;
  manifest: PackageManifest;
};

function isCljsFile(id: string): boolean {
  return id.endsWith('.cljs') || id.endsWith('.cljc');
}

function readPackage(root: string): PackageInfo | null {
  const path = resolve(root, 'package.json');
  if (!existsSync(path)) return null;
  return {
    root,
    manifest: JSON.parse(readFileSync(path, 'utf8')) as PackageManifest,
  };
}

function nearestPackage(file: string): PackageInfo | null {
  let dir = dirname(file);
  while (true) {
    const found = readPackage(dir);
    if (found) return found;
    const parent = dirname(dir);
    if (parent === dir || parse(dir).root === dir) return null;
    dir = parent;
  }
}

function resolveCljs(root: string, base: string): string | null {
  for (const ext of ['.cljs', '.cljc']) {
    const p = resolve(root, base + ext);
    if (existsSync(p)) return p;
  }
  const hyphenated = base.replace(/_/g, '-');
  if (hyphenated !== base) {
    for (const ext of ['.cljs', '.cljc']) {
      const p = resolve(root, hyphenated + ext);
      if (existsSync(p)) return p;
    }
  }
  return null;
}

function resolvePackageSource(pkg: PackageInfo, base: string): string | null {
  const meta = pkg.manifest.kiso;
  if (!meta?.sourceRoot || !Array.isArray(meta.namespaces)) return null;
  const matches = meta.namespaces.some((namespace) => {
    const prefix = namespace.replace(/\./g, '/');
    return base === prefix || base.startsWith(`${prefix}/`);
  });
  if (!matches) return null;
  const sourceRoot = resolve(pkg.root, meta.sourceRoot);
  const cljs = resolveCljs(sourceRoot, base);
  if (cljs) return cljs;
  const javascript = resolve(sourceRoot, `${base}.js`);
  return existsSync(javascript) ? javascript : null;
}

function dependencyNames(pkg: PackageInfo): string[] {
  return [...new Set([
    ...Object.keys(pkg.manifest.dependencies ?? {}),
    ...Object.keys(pkg.manifest.devDependencies ?? {}),
    ...Object.keys(pkg.manifest.optionalDependencies ?? {}),
    ...Object.keys(pkg.manifest.peerDependencies ?? {}),
  ])];
}

function installedPackage(root: string, name: string): PackageInfo | null {
  let dir = root;
  while (true) {
    const found = readPackage(resolve(dir, 'node_modules', ...name.split('/')));
    if (found) return found;
    const parent = dirname(dir);
    if (parent === dir) return null;
    dir = parent;
  }
}

function resolveDependencySource(pkg: PackageInfo, base: string): string | null {
  const matches = dependencyNames(pkg)
    .map((name) => installedPackage(pkg.root, name))
    .filter((candidate): candidate is PackageInfo => candidate !== null)
    .map((candidate) => resolvePackageSource(candidate, base))
    .filter((target): target is string => target !== null);
  if (matches.length > 1 && matches.some((target) => target !== matches[0])) {
    throw new Error(`Ambiguous Kiso namespace "${base}" in dependencies of ${pkg.root}`);
  }
  return matches[0] ?? null;
}

function packageNamespaceBase(pkg: PackageInfo, importer: string, source: string, base: string): string {
  if (!source.startsWith('.') || !pkg.manifest.kiso?.sourceRoot) return base;
  const sourceRoot = resolve(pkg.root, pkg.manifest.kiso.sourceRoot);
  const target = resolve(dirname(importer), base);
  const namespaced = relative(sourceRoot, target);
  if (namespaced === '' || namespaced.startsWith('..') || isAbsolute(namespaced)) return base;
  return namespaced.split(sep).join('/');
}

/** Create a Vite plugin for compiling ClojureScript. */
export function cljs(options?: CljsPluginOptions): VitePlugin {
  return {
    name: 'vite-plugin-clojurescript',
    config() {
      return {
        resolve: {
          alias: {
            'su/core.js': '@thinking-functionally/su',
            'clojure/string.js': '@thinking-functionally/kiso/runtime/string',
            'clojure/set.js': '@thinking-functionally/kiso/runtime/set',
            'clojure/edn.js': '@thinking-functionally/kiso/runtime/edn',
            'clojure/walk.js': '@thinking-functionally/kiso/runtime/walk',
          },
        },
      };
    },
    resolveId(source: string, importer: string | undefined) {
      // Rewrite .js imports from codegen to .cljs/.cljc when the source file exists
      if (!source.endsWith('.js') || !importer || !isCljsFile(importer)) return null;
      const dir = dirname(importer);
      const base = source.replace(/\.js$/, '');
      return resolveCljs(dir, base)
        ?? (() => {
          const pkg = nearestPackage(importer);
          if (!pkg) return null;
          const packageBase = packageNamespaceBase(pkg, importer, source, base);
          return resolvePackageSource(pkg, packageBase) ?? resolveDependencySource(pkg, packageBase);
        })();
    },
    transform(code: string, id: string) {
      if (!isCljsFile(id)) return null;
      try {
        const result = compile(code, {
          filename: id,
          sourceMap: true,
          codegenHooks: options?.codegenHooks,
        });
        return { code: result.code, map: result.map };
      } catch (err) {
        if (err instanceof CompileError) {
          // Construct a Vite-compatible error with location info
          const viteErr = new Error(err.format()) as Error & {
            id?: string;
            loc?: { file?: string; line: number; column: number };
          };
          viteErr.id = id;
          if (err.line != null) {
            viteErr.loc = { file: id, line: err.line, column: err.col ?? 0 };
          }
          throw viteErr;
        }
        // Unknown error — still surface it with file context
        const msg = err instanceof Error ? err.message : String(err);
        const wrapped = new Error(`[kiso] ${id}: ${msg}`);
        throw wrapped;
      }
    },
    handleHotUpdate(ctx: HotUpdateCtx) {
      if (!isCljsFile(ctx.file)) return undefined;
      // Return affected modules to trigger re-transform
      return ctx.modules;
    },
  };
}
