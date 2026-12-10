import { readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { pathToFileURL } from 'node:url';
import { jsToClj } from '@thinking-functionally/kiso/runtime';
import { build, root } from './build.mjs';
import { inventory } from './inventory.mjs';

export async function updateReadme() {
  await build();
  const tool = await import(pathToFileURL(join(root, 'dist/puzzles/update_readme.js')).href);
  const path = join(root, 'README.md');
  const content = await readFile(path, 'utf8');
  const updated = tool.update_table(content, jsToClj(await inventory(), true));
  await writeFile(path, updated);
  console.log('Updated the local README table. The reference README was not modified.');
}
