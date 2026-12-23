import { describe, it, expect } from 'vitest';
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { cljs } from '../../src/api/vite-plugin.js';

describe('vite-plugin-cljs', () => {
  it('creates a plugin with correct name', () => {
    const plugin = cljs();
    expect(plugin.name).toBe('vite-plugin-clojurescript');
  });

  it('transforms .cljs files', () => {
    const plugin = cljs();
    const transform = plugin.transform as (code: string, id: string) => { code: string; map?: unknown } | null;
    const result = transform('(def x 42)', '/app/src/core.cljs');
    expect(result).not.toBeNull();
    expect(result!.code).toContain('x');
    expect(result!.code).toContain('42');
  });

  it('ignores non-cljs files', () => {
    const plugin = cljs();
    const transform = plugin.transform as (code: string, id: string) => unknown | null;
    const result = transform('const x = 42;', '/app/src/core.ts');
    expect(result).toBeNull();
  });

  it('resolves a bare Clojure namespace from the package kiso metadata', () => {
    const root = mkdtempSync(join(tmpdir(), 'kiso-vite-'));
    try {
      const importer = join(root, 'src', 'demo', 'main.cljs');
      const target = join(root, 'src', 'demo', 'core.cljs');
      mkdirSync(join(root, 'src', 'demo'), { recursive: true });
      writeFileSync(join(root, 'package.json'), JSON.stringify({
        name: 'demo-package',
        kiso: { namespaces: ['demo'], sourceRoot: 'src' },
      }));
      writeFileSync(importer, '(ns demo.main)');
      writeFileSync(target, '(ns demo.core)');

      expect(cljs().resolveId('demo/core.js', importer)).toBe(target);
    } finally {
      rmSync(root, { recursive: true, force: true });
    }
  });

  it('resolves a namespace from a declared package dependency', () => {
    const root = mkdtempSync(join(tmpdir(), 'kiso-vite-dep-'));
    try {
      const importer = join(root, 'src', 'app.cljs');
      const dependency = join(root, 'node_modules', '@scope', 'stats');
      const target = join(dependency, 'src', 'acme', 'math', 'core.cljs');
      mkdirSync(join(root, 'src'), { recursive: true });
      mkdirSync(join(dependency, 'src', 'acme', 'math'), { recursive: true });
      writeFileSync(join(root, 'package.json'), JSON.stringify({
        name: 'app',
        dependencies: { '@scope/stats': '1.0.0' },
      }));
      writeFileSync(join(dependency, 'package.json'), JSON.stringify({
        name: '@scope/stats',
        kiso: { namespaces: ['acme.math'], sourceRoot: 'src' },
      }));
      writeFileSync(importer, '(ns app)');
      writeFileSync(target, '(ns acme.math.core)');

      expect(cljs().resolveId('acme/math/core.js', importer)).toBe(target);
    } finally {
      rmSync(root, { recursive: true, force: true });
    }
  });

  it('rejects ambiguous namespace providers', () => {
    const root = mkdtempSync(join(tmpdir(), 'kiso-vite-ambiguous-'));
    try {
      const importer = join(root, 'src', 'app.cljs');
      mkdirSync(join(root, 'src'), { recursive: true });
      writeFileSync(join(root, 'package.json'), JSON.stringify({
        name: 'app',
        dependencies: { 'pkg-a': '1.0.0', 'pkg-b': '1.0.0' },
      }));
      writeFileSync(importer, '(ns app)');
      for (const name of ['pkg-a', 'pkg-b']) {
        const dependency = join(root, 'node_modules', name);
        const target = join(dependency, 'src', 'demo', 'core.cljs');
        mkdirSync(join(dependency, 'src', 'demo'), { recursive: true });
        writeFileSync(join(dependency, 'package.json'), JSON.stringify({
          name,
          kiso: { namespaces: ['demo'], sourceRoot: 'src' },
        }));
        writeFileSync(target, `(ns demo.core)`);
      }

      expect(() => cljs().resolveId('demo/core.js', importer))
        .toThrow(/Ambiguous Kiso namespace/);
    } finally {
      rmSync(root, { recursive: true, force: true });
    }
  });

  it('resolves a relative cross-package import in a shared namespace root', () => {
    const root = mkdtempSync(join(tmpdir(), 'kiso-vite-relative-dep-'));
    try {
      const importer = join(root, 'src', 'stats', 'econometrics', 'covariance.cljs');
      const dependency = join(root, 'node_modules', '@scope', 'stats');
      const target = join(dependency, 'src', 'stats', 'model.cljs');
      mkdirSync(join(root, 'src', 'stats', 'econometrics'), { recursive: true });
      mkdirSync(join(dependency, 'src', 'stats'), { recursive: true });
      writeFileSync(join(root, 'package.json'), JSON.stringify({
        name: '@scope/stats-econometrics',
        dependencies: { '@scope/stats': '1.0.0' },
        kiso: { namespaces: ['stats.econometrics'], sourceRoot: 'src' },
      }));
      writeFileSync(join(dependency, 'package.json'), JSON.stringify({
        name: '@scope/stats',
        kiso: { namespaces: ['stats'], sourceRoot: 'src' },
      }));
      writeFileSync(importer, '(ns stats.econometrics.covariance)');
      writeFileSync(target, '(ns stats.model)');

      expect(cljs().resolveId('../model.js', importer)).toBe(target);
    } finally {
      rmSync(root, { recursive: true, force: true });
    }
  });

  it('resolves package-owned JavaScript bridge modules', () => {
    const root = mkdtempSync(join(tmpdir(), 'kiso-vite-js-dep-'));
    try {
      const importer = join(root, 'src', 'stats', 'model.cljs');
      const dependency = join(root, 'node_modules', 'native-stats');
      const target = join(dependency, 'src', 'stats', 'bridge.js');
      mkdirSync(join(root, 'src', 'stats'), { recursive: true });
      mkdirSync(join(dependency, 'src', 'stats'), { recursive: true });
      writeFileSync(join(root, 'package.json'), JSON.stringify({
        name: 'stats-app',
        dependencies: { 'native-stats': '1.0.0' },
        kiso: { namespaces: ['stats'], sourceRoot: 'src' },
      }));
      writeFileSync(join(dependency, 'package.json'), JSON.stringify({
        name: 'native-stats',
        kiso: { namespaces: ['stats'], sourceRoot: 'src' },
      }));
      writeFileSync(importer, '(ns stats.model)');
      writeFileSync(target, 'export const value = 1;');

      expect(cljs().resolveId('./bridge.js', importer)).toBe(target);
    } finally {
      rmSync(root, { recursive: true, force: true });
    }
  });

  it('transforms .cljc files', () => {
    const plugin = cljs();
    const transform = plugin.transform as (code: string, id: string) => { code: string } | null;
    const result = transform('(def y 10)', '/app/src/shared.cljc');
    expect(result).not.toBeNull();
    expect(result!.code).toContain('y');
  });

  it('includes source map', () => {
    const plugin = cljs();
    const transform = plugin.transform as (code: string, id: string) => { code: string; map?: unknown } | null;
    const result = transform('(def x 42)', '/app/src/core.cljs');
    expect(result).not.toBeNull();
    expect(result!.map).toBeDefined();
  });

  it('has handleHotUpdate for cljs files', () => {
    const plugin = cljs();
    expect(plugin.handleHotUpdate).toBeDefined();
  });

  it('handleHotUpdate returns affected modules for cljs files', () => {
    const plugin = cljs();
    const mockModule = { file: '/app/src/core.cljs', type: 'js' };
    const mockCtx = {
      file: '/app/src/core.cljs',
      modules: [mockModule],
    };
    const result = (plugin.handleHotUpdate as (ctx: typeof mockCtx) => unknown)(mockCtx);
    expect(result).toEqual([mockModule]);
  });

  it('handleHotUpdate ignores non-cljs files', () => {
    const plugin = cljs();
    const mockCtx = {
      file: '/app/src/core.ts',
      modules: [{ file: '/app/src/core.ts' }],
    };
    const result = (plugin.handleHotUpdate as (ctx: typeof mockCtx) => unknown)(mockCtx);
    expect(result).toBeUndefined();
  });
});
