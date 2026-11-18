import { readFile } from 'node:fs/promises';
import { join } from 'node:path';
import { inventory, referenceSnapshot } from './inventory.mjs';
import { root, implementationDigest } from './build.mjs';

const entries = await inventory();
const puzzles = entries.filter((entry) => entry.kind === 'puzzle');
const evidence = JSON.parse(await readFile(join(root, 'docs/validation.json'), 'utf8'));
const previous = JSON.parse(await readFile(join(root, 'docs/reference-manifest.json'), 'utf8'));
const current = await referenceSnapshot();
const missing = entries.filter((entry) => entry.coverage === 'not-ported').map((entry) => entry.id);
const changedReference = [...new Set([...Object.keys(previous), ...Object.keys(current)])]
  .filter((name) => previous[name] !== current[name]).sort();
const successful = new Set(evidence.results.filter((result) =>
  ['solved', 'given-solution', 'approximate'].includes(result.status)).map((result) => result.id));
const unverified = puzzles.filter((entry) => !successful.has(entry.id)).map((entry) => entry.id);
const staleEvidence = evidence.implementationSha256 !== await implementationDigest();
const summary = { python: entries.length, puzzles: puzzles.length, missing, unverified, changedReference, staleEvidence };
console.log(JSON.stringify(summary, null, 2));
if (entries.length !== 81 || puzzles.length !== 78 || missing.length || unverified.length || changedReference.length || staleEvidence) {
  process.exitCode = 1;
}
