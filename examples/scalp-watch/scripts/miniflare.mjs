import { Miniflare } from 'miniflare';
import { readFile } from 'node:fs/promises';
import { spawnSync } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');

export function buildWorker() {
  const result = spawnSync(process.execPath, [resolve(root, 'scripts/build-worker.mjs')], {
    cwd: root,
    encoding: 'utf8',
  });
  if (result.status !== 0) throw new Error(result.stderr || result.stdout || 'worker build failed');
}

export async function loadDevBindings() {
  try {
    const source = await readFile(resolve(root, '.dev.vars'), 'utf8');
    return Object.fromEntries(source
      .split(/\r?\n/)
      .map((line) => line.trim())
      .filter((line) => line && !line.startsWith('#') && line.includes('='))
      .map((line) => {
        const index = line.indexOf('=');
        return [line.slice(0, index).trim(), line.slice(index + 1).trim().replace(/^(['"])(.*)\1$/, '$2')];
      }));
  } catch (error) {
    if (error?.code === 'ENOENT') return {};
    throw error;
  }
}

export async function startMiniflare({ bindings = {}, outboundService } = {}) {
  const source = await readFile(resolve(root, '.worker/worker.mjs'), 'utf8');
  const mf = new Miniflare({
    modules: [{ type: 'ESModule', path: 'worker.mjs', contents: source }],
    compatibilityDate: '2025-01-01',
    bindings,
    outboundService,
  });
  await mf.ready;
  return {
    dispatch: (url, init) => mf.dispatchFetch(url, init),
    close: () => mf.dispose(),
  };
}
