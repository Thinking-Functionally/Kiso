import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { resolve, dirname, relative, isAbsolute } from 'node:path';
import { fileURLToPath } from 'node:url';
import { serialize, deserialize } from 'node:v8';
import { parseArgs } from 'node:util';
import { discoverFiles, scanFiles, closeMinutes } from './data.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
function insideRoot(path) {
  const absolute = resolve(path), rel = relative(root, absolute);
  if (rel === '..' || rel.startsWith('../') || isAbsolute(rel) || !rel) throw new Error('Outputs must be files inside examples/figgie');
  return absolute;
}

// Streams the L2 files once, writes the minute cache and a dataset audit (file hashes, gaps, stale arrivals).
async function main() {
  const { values } = parseArgs({
    options: {
      data: { type: 'string' }, start: { type: 'string' }, end: { type: 'string' },
      out: { type: 'string', default: `${root}/research-results/dataset.json` },
      cache: { type: 'string' }, 'from-cache': { type: 'string' },
      'audit-all': { type: 'boolean', default: false },
    },
  });
  const output = insideRoot(values.out);
  if (!values.data && !values['from-cache']) throw new Error('Supply --data DIRECTORY or --from-cache FILE');
  for (const key of ['start', 'end']) if (values[key] && !/^\d{8}$/.test(values[key])) throw new Error(`--${key} must be YYYYMMDD`);
  let data;
  if (values['from-cache']) {
    data = deserialize(await readFile(insideRoot(values['from-cache'])));
    if (data.schemaVersion !== 1 || !Array.isArray(data.points) || !data.dataset) throw new Error('Invalid minute cache');
    data = closeMinutes(data);
  } else {
    const names = await discoverFiles(values.data, values.start, values.end);
    data = await scanFiles(values.data, names, {
      auditAll: values['audit-all'],
      progress: p => {
        if (p.fileLate) console.error(`${p.file}: excluded ${p.fileLate} stale exchange-time arrivals`);
        if (p.completed === 1 || p.completed % 25 === 0 || p.completed === p.total) {
          console.error(`${p.completed}/${p.total} ${p.file}: ${p.snapshots.toLocaleString()} snapshots`);
        }
      },
    });
    if (values.cache) {
      const cache = insideRoot(values.cache);
      await mkdir(dirname(cache), { recursive: true });
      await writeFile(cache, serialize({ schemaVersion: 1, ...data }));
    }
  }
  const report = { formatVersion: 1, generatedAt: new Date().toISOString(), runtime: process.version, dataset: data.dataset };
  await mkdir(dirname(output), { recursive: true });
  await writeFile(output, `${JSON.stringify(report, null, 2)}\n`);
  console.log(output);
}

main().catch(error => { console.error(error.stack); process.exitCode = 1; });
