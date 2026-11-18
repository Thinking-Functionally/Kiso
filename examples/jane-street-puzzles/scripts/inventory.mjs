import { createHash } from 'node:crypto';
import { readdir, readFile, mkdir, writeFile, access } from 'node:fs/promises';
import { join, basename } from 'node:path';
import { fileURLToPath } from 'node:url';

export const root = fileURLToPath(new URL('../', import.meta.url));
export const reference = join(root, 'docs/reference/jane-street-puzzles');

export async function referenceSnapshot() {
  const files = {};
  async function visit(relative) {
    const directory = join(reference, relative);
    for (const entry of (await readdir(directory, { withFileTypes: true }))
      .sort((a, b) => a.name.localeCompare(b.name, 'en'))) {
      const path = relative ? `${relative}/${entry.name}` : entry.name;
      if (entry.isDirectory()) await visit(path);
      else if (entry.isFile()) {
        files[path] = createHash('sha256').update(await readFile(join(reference, path))).digest('hex');
      } else {
        throw new Error(`Unsupported reference entry: ${path}`);
      }
    }
  }
  await visit('');
  return files;
}

async function exists(path) {
  try {
    await access(path);
    return true;
  } catch (error) {
    if (error.code === 'ENOENT') return false;
    throw error;
  }
}

export async function inventory() {
  const entries = [];
  for (const year of (await readdir(reference)).filter((name) => /^\d{4}$/.test(name)).sort()) {
    for (const name of (await readdir(join(reference, year))).filter((name) => name.endsWith('.py')).sort()) {
      const source = await readFile(join(reference, year, name), 'utf8');
      const id = name.replace(/\.py$/, '');
      const module = `src/puzzles/y${year}m${id.slice(5, 7)}.cljs`;
      const dependencies = [...new Set([...source.matchAll(/^(?:from|import)\s+([A-Za-z_]\w*)/gm)]
        .map((match) => match[1]))].sort();
      entries.push({
        id,
        kind: source.trim() ? 'puzzle' : 'empty-placeholder',
        source: `docs/reference/jane-street-puzzles/${year}/${name}`,
        sha256: createHash('sha256').update(source).digest('hex'),
        lines: source ? source.split('\n').length - Number(source.endsWith('\n')) : 0,
        imports: source.split('\n').filter((line) => /^(?:from |import )/.test(line)).map((line) => line.trim()),
        dependencies,
        capabilities: {
          constraintSolver: dependencies.some((name) => ['z3', 'ortools', 'cpmpy', 'pysmt'].includes(name)),
          symbolicMath: dependencies.includes('sympy'),
          numericalMath: dependencies.some((name) => ['numpy', 'scipy'].includes(name)),
          plotting: dependencies.some((name) => ['matplotlib', 'seaborn'].includes(name)),
          externalFileIO: /\bopen\s*\(|read_csv\s*\(|read_text\s*\(/.test(source),
        },
        module: source.trim() ? module : null,
        coverage: source.trim() ? await exists(join(root, module)) ? 'module-present' : 'not-ported' : 'not-applicable',
      });
    }
  }
  const toolSource = 'utils/update_readme.py';
  const source = await readFile(join(reference, toolSource), 'utf8');
  entries.push({
    id: 'update-readme', kind: 'tool',
    source: `docs/reference/jane-street-puzzles/${toolSource}`,
    sha256: createHash('sha256').update(source).digest('hex'),
    module: 'src/puzzles/update_readme.cljs',
    coverage: await exists(join(root, 'src/puzzles/update_readme.cljs')) ? 'module-present' : 'not-ported',
  });
  return entries;
}

export async function writeInventory() {
  const entries = await inventory();
  await mkdir(join(root, 'docs'), { recursive: true });
  await writeFile(join(root, 'docs/inventory.json'), `${JSON.stringify({
    schemaVersion: 1,
    note: 'module-present records source coverage, not successful execution or optimality; see validation results.',
    counts: {
      python: entries.length,
      puzzles: entries.filter((entry) => entry.kind === 'puzzle').length,
      placeholders: entries.filter((entry) => entry.kind === 'empty-placeholder').length,
      tools: entries.filter((entry) => entry.kind === 'tool').length,
      modulesPresent: entries.filter((entry) => entry.coverage === 'module-present').length,
    },
    entries,
  }, null, 2)}\n`);
  return entries;
}

if (process.argv[1] && basename(process.argv[1]) === 'inventory.mjs') {
  const entries = await writeInventory();
  console.log(`${entries.length} Python sources; ${entries.filter((entry) => entry.coverage === 'module-present').length} ClojureScript modules present.`);
}
