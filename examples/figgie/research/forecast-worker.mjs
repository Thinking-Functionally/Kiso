import { readFile, writeFile } from 'node:fs/promises';
import { parentPort, workerData } from 'node:worker_threads';
import { deserialize } from 'node:v8';
import { closeMinutes, prepareFeatures, makeSamples, forecastHorizon, LEDGER_HEADER } from './io.mjs';

// One forecast horizon per worker: loads the minute cache, runs the ClojureScript forecast, writes its ledger.
const { cache, label, minutes, ledgerPath } = workerData;
const raw = deserialize(await readFile(cache));
if (raw.schemaVersion !== 1 || !Array.isArray(raw.points)) throw new Error('Invalid minute cache');
const data = closeMinutes(raw);
const start = Date.parse(data.dataset.start), end = Date.parse(data.dataset.end);
const lines = [LEDGER_HEADER];
const result = forecastHorizon(makeSamples(data.points, minutes, prepareFeatures(data.points)), label, minutes, start, end, line => lines.push(line));
await writeFile(ledgerPath, `${lines.join('\n')}\n`);
parentPort.postMessage(result);
