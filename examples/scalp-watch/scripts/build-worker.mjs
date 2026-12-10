import { build } from 'esbuild';
import { compile } from '@thinking-functionally/kiso/compiler';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { dirname, resolve } from 'node:path';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
const output = resolve(root, '.worker');
await mkdir(output, { recursive: true });

const source = await readFile(resolve(root, 'src/strategy.cljs'), 'utf8');
await writeFile(
  resolve(output, 'strategy.mjs'),
  compile(source, { filename: 'scalp-watch/strategy.cljs', target: 'js' }).code,
);

const monitorSource = await readFile(resolve(root, 'src/monitor.cljs'), 'utf8');
await writeFile(
  resolve(output, 'monitor.mjs'),
  compile(monitorSource, { filename: 'scalp-watch/monitor.cljs', target: 'js' }).code,
);
const dataSource = await readFile(resolve(root, 'src/data.cljs'), 'utf8');
await writeFile(
  resolve(output, 'data.mjs'),
  compile(dataSource, { filename: 'scalp-watch/data.cljs', target: 'js' }).code,
);
const shadowSource = await readFile(resolve(root, 'src/shadow_research.cljs'), 'utf8');
await writeFile(
  resolve(output, 'shadow-research.mjs'),
  compile(shadowSource, { filename: 'scalp-watch/shadow_research.cljs', target: 'js' }).code,
);

await build({
  entryPoints: [resolve(root, 'worker/worker.mjs')],
  outfile: resolve(output, 'worker.mjs'),
  bundle: true,
  format: 'esm',
  platform: 'neutral',
  target: 'es2022',
  alias: {
    'scalp-watch-strategy': resolve(output, 'strategy.mjs'),
    'scalp-watch-monitor': resolve(output, 'monitor.mjs'),
    'scalp-watch-shadow-research': resolve(output, 'shadow-research.mjs'),
  },
});

console.log('Built .worker/worker.mjs');
