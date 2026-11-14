import { readFile, writeFile, mkdir } from 'node:fs/promises';
import { availableParallelism } from 'node:os';
import { Worker } from 'node:worker_threads';
import { resolve, dirname, relative, isAbsolute } from 'node:path';
import { fileURLToPath } from 'node:url';
import { deserialize } from 'node:v8';
import { parseArgs } from 'node:util';
import { closeMinutes, HORIZONS, HOLDOUT_FRACTION, FLAT_QUANTILE, LAMBDAS } from './io.mjs';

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
    jobs: { type: 'string', default: String(Math.min(HORIZONS.length, availableParallelism())) },
  } });
  const jobs = Number(values.jobs);
  if (!Number.isInteger(jobs) || jobs < 1) throw new Error('--jobs must be a positive integer');
  if (!values['from-cache']) throw new Error('Supply --from-cache FILE (built by research/run.mjs --cache)');
  const output = insideRoot(values.out), ledgerDir = insideRoot(`${values.ledger}/x`).replace(/\/x$/, '');
  const cache = insideRoot(values['from-cache']);
  const raw = deserialize(await readFile(cache));
  if (raw.schemaVersion !== 1 || !Array.isArray(raw.points)) throw new Error('Invalid minute cache');
  const { dataset } = closeMinutes(raw);
  await mkdir(ledgerDir, { recursive: true });
  // Horizons are independent, so each runs in its own worker thread; results keep HORIZONS order.
  const horizons = new Array(HORIZONS.length);
  let next = 0;
  const lane = async () => {
    while (next < HORIZONS.length) {
      const index = next++, [label, minutes] = HORIZONS[index];
      const result = await new Promise((done, fail) => {
        const worker = new Worker(new URL('./forecast-worker.mjs', import.meta.url), {
          workerData: { cache, label, minutes, ledgerPath: `${ledgerDir}/${label}.csv` },
          resourceLimits: { maxOldGenerationSizeMb: 8192 },
        });
        worker.once('message', done); worker.once('error', fail);
        worker.once('exit', code => code && fail(new Error(`${label} worker exited with code ${code}`)));
      });
      horizons[index] = result;
      console.error(`${label}: ${result.status}${result.status === 'ok' ? ` holdout n=${result.holdout.testN} best-dev=${result.devBestByLogLoss}` : ''}`);
    }
  };
  await Promise.all(Array.from({ length: Math.min(jobs, HORIZONS.length) }, lane));
  const report = {
    formatVersion: 2, generatedAt: new Date().toISOString(), runtime: process.version, dataset,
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
