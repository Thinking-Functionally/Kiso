import { readFile, writeFile } from 'node:fs/promises';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { HORIZONS, analyzeHorizon, analysisDocument } from './io.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');

// Reads each holdout ledger, lets the ClojureScript core analyse it, and writes analysis.json.
const horizons = [];
for (const [label, minutes] of HORIZONS) {
  horizons.push(analyzeHorizon(label, minutes, await readFile(`${root}/research-results/ledger/${label}.csv`, 'utf8')));
  console.error(`${label} analysed`);
}
await writeFile(`${root}/research-results/analysis.json`, `${JSON.stringify(analysisDocument(horizons), null, 2)}\n`);
console.log(`${root}/research-results/analysis.json`);
