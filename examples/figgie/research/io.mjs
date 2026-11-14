// Node I/O shell: streams and hashes the L2 files; every number is computed by the ClojureScript core.
import { createReadStream } from 'node:fs';
import { readdir, stat } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { Transform } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import { createGunzip } from 'node:zlib';

let core;
try {
  const load = name => import(`../dist-research/${name}.mjs`);
  core = {
    stats: await load('stats'), book: await load('book'), samples: await load('samples'),
    forecast: await load('forecast'), dispatch: await load('dispatch'), analyze: await load('analyze'), text: await load('text'),
  };
} catch (error) {
  if (error.code !== 'ERR_MODULE_NOT_FOUND') throw error;
  throw new Error('ClojureScript research core is not built; run `npm run build:research` first');
}

export const { MINUTE } = core.stats;
export const { HORIZONS, book_point: bookPoint, close_minutes: closeMinutes } = core.book;
export const { prepare_features: prepareFeatures, make_samples: makeSamples } = core.samples;
export const { classify, solve, fit, quantile } = core.stats;
export const {
  forecast_horizon: forecastHorizon, fit_softmax: fitSoftmax, label_samples: labelSamples,
  block_bootstrap: blockBootstrap, score_rows: scoreRows, LEDGER_HEADER, HOLDOUT_FRACTION, FLAT_QUANTILE, LAMBDAS,
} = core.forecast;
export const {
  parse_ledger: parseLedger, trades, backtest, direction_difference: directionDifference, reliability,
  analyze_horizon: analyzeHorizon, analysis_document: analysisDocument, COSTS_BPS, MARGINS,
} = core.analyze;
export const runHorizons = core.dispatch.run_horizons;
export const reportMarkdown = core.text.report_markdown;

export async function discoverFiles(directory, start, end) {
  const names = await readdir(directory);
  const selected = new Map();
  for (const name of names.sort()) {
    const match = /^(\d{8})\.json(\.gz)?$/.exec(name);
    if (!match || (start && match[1] < start) || (end && match[1] > end)) continue;
    if (!selected.has(match[1]) || !match[2]) selected.set(match[1], name);
  }
  if (!selected.size) throw new Error('No dated JSON/JSON.GZ files in requested range');
  return [...selected.values()];
}

export async function scanFiles(directory, names, { auditAll = false, progress = () => {} } = {}) {
  const scanner = core.book.make_scanner(auditAll), files = [];
  for (const [fileIndex, name] of names.entries()) {
    const path = `${directory}/${name}`, hash = createHash('sha256');
    const info = await stat(path);
    let tail = '';
    scanner.beginFile(name);
    const hasher = new Transform({
      transform(chunk, _encoding, callback) { hash.update(chunk); callback(null, chunk); },
    });
    await pipeline(
      createReadStream(path), hasher, ...(name.endsWith('.gz') ? [createGunzip()] : []),
      async source => {
        for await (const chunk of source) {
          tail += chunk.toString('utf8');
          let offset = 0, next;
          while ((next = tail.indexOf('\n', offset)) !== -1) {
            scanner.consume(tail.slice(offset, next));
            offset = next + 1;
          }
          tail = tail.slice(offset);
          if (tail.length > 10_000_000) throw new Error(`${name}: unexpected oversized JSONL record`);
        }
        if (tail.trim()) scanner.consume(tail);
      },
    );
    const counts = scanner.fileStats();
    files.push({ name, bytes: info.size, sha256: hash.digest('hex'), snapshots: counts.snapshots, lateSnapshots: counts.lateSnapshots });
    progress({ file: name, completed: fileIndex + 1, total: names.length, snapshots: counts.totalSnapshots, fileLate: counts.lateSnapshots });
  }
  return scanner.finish(files);
}
