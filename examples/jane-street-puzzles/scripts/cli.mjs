import { writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { build, root, implementationDigest } from './build.mjs';
import { inventory } from './inventory.mjs';
import { runModule, runModuleWithRecovery } from './runner.mjs';

const [command = 'help', selection, ...flags] = process.argv.slice(2);
const entries = await inventory();

if (command === 'list') {
  for (const entry of entries) console.log(`${entry.id}\t${entry.kind}\t${entry.coverage}`);
} else if (command === 'solve') {
  if (!selection) throw new Error('Usage: npm run solve -- <YYYY-MM|full-id|all|trading> [--timeout-ms N]');
  let timeout = 35000;
  for (let index = 0; index < flags.length; index += 2) {
    if (flags[index] !== '--timeout-ms' || !/^[1-9]\d*$/.test(flags[index + 1] ?? '')) {
      throw new Error('Only --timeout-ms <positive integer> is supported.');
    }
    timeout = Number(flags[index + 1]);
    if (!Number.isSafeInteger(timeout) || timeout > 2147483647) throw new Error('Timeout is out of range.');
  }
  const selected = selection === 'trading' ? [{ id: 'trading', module: 'src/puzzles/trading.cljs' }] :
    entries.filter((entry) => entry.kind === 'puzzle' && (selection === 'all' || entry.id === selection || entry.id.slice(0, 7) === selection));
  if (!selected.length) throw new Error(`No executable puzzle matches ${selection}.`);
  if (selection !== 'all' && selected.length > 1) throw new Error('Selection is ambiguous.');
  await build();
  const results = [];
  for (const entry of selected) {
    const moduleName = entry.module.split('/').at(-1).replace(/\.cljs$/, '');
    const result = { id: entry.id, ...(entry.coverage === 'not-ported' ?
      { status: 'not-ported', error: `No ClojureScript implementation exists at ${entry.module}.` } :
      selection === 'all' ? await runModuleWithRecovery(moduleName, timeout, 3)
        : await runModule(moduleName, timeout)) };
    results.push(result);
    console.log(JSON.stringify(result));
  }
  if (selection === 'all') {
    await writeFile(join(root, 'docs/validation.json'), `${JSON.stringify({
      note: 'Execution evidence, not an optimality certificate. Timeouts and errors are not successful ports.',
      implementationSha256: await implementationDigest(),
      timeoutMs: timeout, results,
    }, null, 2)}\n`);
  }
  if (results.some((result) => !['solved', 'given-solution', 'approximate'].includes(result.status))) process.exitCode = 1;
} else if (command === 'update-readme') {
  const { updateReadme } = await import('./update-readme.mjs');
  await updateReadme();
} else if (command === 'help') {
  console.log('list | solve <YYYY-MM|full-id|all|trading> [--timeout-ms N] | update-readme');
} else {
  throw new Error(`Unknown command: ${command}`);
}
