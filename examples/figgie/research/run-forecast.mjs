import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { createWriteStream } from 'node:fs';
import { once } from 'node:events';
import { resolve, dirname, relative, isAbsolute } from 'node:path';
import { fileURLToPath } from 'node:url';
import { deserialize } from 'node:v8';
import { parseArgs } from 'node:util';
import { closeMinutes, prepareFeatures, makeSamples, HORIZONS } from './data.mjs';
import { forecastHorizon, LEDGER_HEADER, HOLDOUT_FRACTION, FLAT_QUANTILE, LAMBDAS } from './forecast.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
function insideRoot(path) {
  const absolute = resolve(path), rel = relative(root, absolute);
  if (rel === '..' || rel.startsWith('../') || isAbsolute(rel) || !rel) throw new Error('Outputs must be files inside examples/figgie');
  return absolute;
}

async function main() {
  const { values } = parseArgs({ options: {
    'from-cache': { type: 'string' }, out: { type: 'string', default: `${root}/research-results/forecast.json` },
    ledger: { type: 'string', default: `${root}/research-results/ledger` },
  } });
  if (!values['from-cache']) throw new Error('Supply --from-cache FILE (built by research/run.mjs --cache)');
  const output = insideRoot(values.out), ledgerDir = insideRoot(`${values.ledger}/x`).replace(/\/x$/, '');
  const raw = deserialize(await readFile(insideRoot(values['from-cache'])));
  if (raw.schemaVersion !== 1 || !Array.isArray(raw.points)) throw new Error('Invalid minute cache');
  const data = closeMinutes(raw), prepared = prepareFeatures(data.points);
  const start = Date.parse(data.dataset.start), end = Date.parse(data.dataset.end);
  await mkdir(ledgerDir, { recursive: true });
  const horizons = [];
  for (const [label, minutes] of HORIZONS) {
    const samples = makeSamples(data.points, minutes, prepared);
    const path = `${ledgerDir}/${label}.csv`, stream = createWriteStream(path);
    stream.write(`${LEDGER_HEADER}\n`);
    const result = forecastHorizon(samples, label, minutes, start, end, { onLedger: line => stream.write(`${line}\n`) });
    stream.end(); await once(stream, 'finish');
    horizons.push(result);
    console.error(`${label}: ${result.status}${result.status === 'ok' ? ` holdout n=${result.holdout.testN} best-dev=${result.devBestByLogLoss}` : ''}`);
  }
  const report = {
    formatVersion: 2, generatedAt: new Date().toISOString(), runtime: process.version, dataset: data.dataset,
    protocol: {
      holdout: `Final ${HOLDOUT_FRACTION * 100}% of calendar time, scored once after ridge strength was chosen on development folds only; train labels end before holdout start`,
      classes: `down/flat/up with symmetric threshold at the training ${(FLAT_QUANTILE * 100).toFixed(1)}th percentile of |return| (flat prior about 1/3)`,
      models: 'prior (Laplace class frequencies), price-only, L2-only, combined; multinomial logistic regression with ridge strength chosen per variant from ' + JSON.stringify(LAMBDAS),
      uncertainty: 'Calendar-block bootstrap (blocks >= max(1 day, horizon), 1000 draws, deterministic seed), 95% percentile intervals',
      ledger: 'research-results/ledger/<horizon>.csv has one row per holdout decision with all variants probabilities and expected return',
    },
    horizons,
  };
  await writeFile(output, `${JSON.stringify(report, null, 2)}\n`);
  console.log(output);
}

main().catch(error => { console.error(error.stack); process.exitCode = 1; });
