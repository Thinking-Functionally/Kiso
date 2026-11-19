import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { build, root, implementationDigest } from './build.mjs';
import { inventory } from './inventory.mjs';
import { runModule, runModuleWithRecovery } from './runner.mjs';

const [command = 'help', selection, ...flags] = process.argv.slice(2);
const entries = await inventory();
const HEAVY_SOLVERS = new Set([
  '2014-01-sum-of-squares',
  '2018-12-block-party-2',
  '2019-06-hooks-5',
  '2022-01-hooks-8',
  '2022-04-almost-magic',
  '2024-03-hooks-10',
  '2025-05-number-cross-5',
  '2025-09-hooks-11',
  '2025-11-shut-the-box',
]);

if (command === 'list') {
  for (const entry of entries) console.log(`${entry.id}\t${entry.kind}\t${entry.coverage}`);
} else if (command === 'solve') {
  if (!selection) throw new Error('Usage: npm run solve -- <YYYY-MM|full-id|all|all-parallel|trading> [--timeout-ms N] [--concurrency N]');
  let timeout = 35000;
  let concurrency = 8;
  let heavyConcurrency = 1;
  for (let index = 0; index < flags.length; index += 2) {
    const value = flags[index + 1];
    if (!/^[1-9]\d*$/.test(value ?? '')) throw new Error(`${flags[index]} requires a positive integer.`);
    if (flags[index] === '--timeout-ms') timeout = Number(value);
    else if (flags[index] === '--concurrency') concurrency = Number(value);
    else if (flags[index] === '--heavy-concurrency') heavyConcurrency = Number(value);
    else throw new Error('Only --timeout-ms and --concurrency are supported.');
    if (!Number.isSafeInteger(Number(value))) throw new Error('Flag value is out of range.');
  }
  if (timeout > 2147483647) throw new Error('Timeout is out of range.');
  if (concurrency > 8) throw new Error('Concurrency is capped at eight worker processes.');
  if (heavyConcurrency > concurrency / 2) {
    throw new Error('Heavy concurrency cannot exceed half of total concurrency.');
  }
  const selected = selection === 'trading' ? [{ id: 'trading', module: 'src/puzzles/trading.cljs' }] :
    entries.filter((entry) => entry.kind === 'puzzle' &&
      (selection === 'all' || selection === 'all-parallel' || entry.id === selection || entry.id.slice(0, 7) === selection));
  if (!selected.length) throw new Error(`No executable puzzle matches ${selection}.`);
  if (!['all', 'all-parallel'].includes(selection) && selected.length > 1) throw new Error('Selection is ambiguous.');
  await build();
  const solveEntry = async (entry) => {
    const moduleName = entry.module.split('/').at(-1).replace(/\.cljs$/, '');
    return { id: entry.id, ...(entry.coverage === 'not-ported' ?
      { status: 'not-ported', error: `No ClojureScript implementation exists at ${entry.module}.` } :
      ['all', 'all-parallel'].includes(selection) ? await runModuleWithRecovery(moduleName, timeout, 3)
        : await runModule(moduleName, timeout)) };
  };
  const solveLanes = async () => {
    const { runBounded } = await import('./batch.mjs');
    const heavy = selected.filter((entry) => HEAVY_SOLVERS.has(entry.id));
    const light = selected.filter((entry) => !HEAVY_SOLVERS.has(entry.id));
    const lightConcurrency = Math.max(1, concurrency - heavyConcurrency);
    let active = 0;
    let maximum = 0;
    const started = (lane) => (entry) => {
      active++;
      maximum = Math.max(maximum, active);
      console.error(JSON.stringify({ event: 'start', lane, id: entry.id, active, maximum }));
    };
    const [heavyResults, lightResults] = await Promise.all([
      runBounded(heavy, heavyConcurrency, solveEntry, (result) => {
        active--;
        console.log(JSON.stringify(result));
      }, started('heavy')),
      runBounded(light, lightConcurrency, solveEntry, (result) => {
        active--;
        console.log(JSON.stringify(result));
      }, started('light')),
    ]);
    const byId = new Map([...heavyResults, ...lightResults].map((result) => [result.id, result]));
    return selected.map((entry) => byId.get(entry.id));
  };
  const results = selection === 'all-parallel' ?
    await solveLanes() :
    await (async () => {
      const completed = [];
      for (const entry of selected) {
        const result = await solveEntry(entry);
        completed.push(result);
        console.log(JSON.stringify(result));
      }
      return completed;
    })();
  if (['all', 'all-parallel'].includes(selection)) {
    await writeFile(join(root, 'docs/validation.json'), `${JSON.stringify({
      note: 'Execution evidence, not an optimality certificate. Timeouts and errors are not successful ports.',
      implementationSha256: await implementationDigest(),
      timeoutMs: timeout,
      ...(selection === 'all-parallel' ? { concurrency, heavyConcurrency } : {}),
      results,
    }, null, 2)}\n`);
  }
  if (results.some((result) => !['solved', 'given-solution', 'approximate'].includes(result.status))) process.exitCode = 1;
} else if (command === 'update-readme') {
  const { updateReadme } = await import('./update-readme.mjs');
  await updateReadme();
} else if (command === 'help') {
  console.log('list | solve <YYYY-MM|full-id|all|all-parallel|trading> [--timeout-ms N] [--concurrency N] | update-readme');
} else {
  throw new Error(`Unknown command: ${command}`);
}
