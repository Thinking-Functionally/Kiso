import { mkdir, readdir, readFile, writeFile, unlink } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { join, basename } from 'node:path';
import { compile } from '@thinking-functionally/kiso/compiler';
import { createHash } from 'node:crypto';

export const root = fileURLToPath(new URL('../', import.meta.url));
export const sourceDirectory = join(root, 'src/puzzles');
export const outputDirectory = join(root, 'dist/puzzles');

export async function implementationDigest() {
  const hash = createHash('sha256');
  async function includeDirectory(relative) {
    for (const entry of (await readdir(join(root, relative), { withFileTypes: true }))
      .sort((a, b) => a.name.localeCompare(b.name, 'en'))) {
      const path = `${relative}/${entry.name}`;
      if (entry.isDirectory()) await includeDirectory(path);
      else if (entry.isFile()) hash.update(path).update('\0').update(await readFile(join(root, path))).update('\0');
      else throw new Error(`Unsupported implementation input: ${path}`);
    }
  }
  await includeDirectory('src/puzzles');
  await includeDirectory('data');
  await includeDirectory('scripts');
  await includeDirectory('deploy/src');
  await includeDirectory('deploy/wit');
  await includeDirectory('deploy/adapter');
  await includeDirectory('deploy/scripts');
  await includeDirectory('deploy/test');
  hash.update('package-lock.json\0').update(await readFile(join(root, 'package-lock.json'))).update('\0');
  return hash.digest('hex');
}

export async function build() {
  await mkdir(outputDirectory, { recursive: true });
  const names = await readdir(sourceDirectory);
  if (names.some((name) => name.endsWith('.js'))) {
    throw new Error('Puzzle implementations and interop adapters must be ClojureScript, not JavaScript.');
  }
  const entries = names.filter((name) => name.endsWith('.cljs')).sort();
  const outputs = new Set(entries.map((name) => name.replace(/\.cljs$/, '.js')));
  for (const name of await readdir(outputDirectory)) {
    if (name.endsWith('.js') && !outputs.has(name)) await unlink(join(outputDirectory, name));
  }
  for (const name of entries) {
    const target = join(outputDirectory, name.replace(/\.cljs$/, '.js'));
    const source = await readFile(join(sourceDirectory, name), 'utf8');
    const result = compile(source, { filename: `puzzles/${name}`, target: 'js' });
    await writeFile(target, `${result.code}\n`);
  }
  return entries.filter((name) => name.endsWith('.cljs')).length;
}

if (process.argv[1] && basename(process.argv[1]) === 'build.mjs') {
  console.log(`Compiled ${await build()} ClojureScript modules.`);
}
