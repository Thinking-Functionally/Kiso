import { mkdir, writeFile } from 'node:fs/promises';
import { join, resolve } from 'node:path';
import { pathToFileURL } from 'node:url';
import { cljToJs } from '@thinking-functionally/kiso/runtime';
import { build, root } from './build.mjs';

export async function generateFigures() {
  await build();
  const { render } = await import(pathToFileURL(join(root, 'dist/puzzles/figures.js')).href);
  const figures = cljToJs(render());
  const directory = join(root, 'docs/figures');
  await mkdir(directory, { recursive: true });
  for (const [filename, svg] of Object.entries(figures)) {
    await writeFile(join(directory, filename), svg, 'utf8');
  }
  return Object.keys(figures);
}

if (process.argv[1] && pathToFileURL(resolve(process.argv[1])).href === import.meta.url) {
  console.log(JSON.stringify({ written: await generateFigures() }));
}
