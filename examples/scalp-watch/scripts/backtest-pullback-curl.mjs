import { mkdir, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { dirname, join, resolve } from 'node:path';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { DatabaseSync } from 'node:sqlite';
import { compile } from '@thinking-functionally/kiso/compiler';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');

export function readHistoricalDatasets(
  dbPath,
  minimumBars = 390,
  source = 'hyperliquid',
) {
  const db = new DatabaseSync(dbPath, { readOnly: true });
  try {
    const rows = db.prepare(`
      SELECT symbol, day, minute, time, open, high, low, close, volume
      FROM market_bars
      WHERE source = ?
        AND minute_role = 'regular'
        AND minute >= 570
        AND minute < 960
      ORDER BY symbol, day, minute
    `).all(source);
    const grouped = new Map();
    for (const row of rows) {
      const key = `${row.symbol}\u0000${row.day}`;
      if (!grouped.has(key)) {
        grouped.set(key, {
          symbol: row.symbol,
          day: row.day,
          bars: [],
        });
      }
      grouped.get(key).bars.push({
        minute: row.minute,
        time: row.time,
        open: row.open,
        high: row.high,
        low: row.low,
        close: row.close,
        volume: row.volume,
      });
    }
    return [...grouped.values()].filter((dataset) => dataset.bars.length >= minimumBars);
  } finally {
    db.close();
  }
}

async function loadPullbackCurlModule() {
  const directory = await mkdtemp(join(root, '.pullback-curl-run-'));
  const source = await readFile(join(root, 'src/pullback_curl.cljs'), 'utf8');
  await writeFile(
    join(directory, 'pullback-curl.mjs'),
    compile(source, { filename: 'scalp-watch/pullback_curl.cljs' }).code,
  );
  return {
    directory,
    module: await import(`${pathToFileURL(join(directory, 'pullback-curl.mjs')).href}?${Date.now()}`),
  };
}

export async function runPullbackCurlBacktest({
  dbPath = join(root, '.data/scalp-watch.sqlite'),
  outputPath = join(root, '.data/pullback-curl-backtest.json'),
  minimumBars = 390,
  source = 'hyperliquid',
  options = {},
} = {}) {
  const datasets = readHistoricalDatasets(dbPath, minimumBars, source);
  if (!datasets.length) {
    throw new Error(`no-complete-historical-sessions:${source}`);
  }
  const loaded = await loadPullbackCurlModule();
  try {
    const result = JSON.parse(loaded.module.backtest_json(JSON.stringify({
      datasets,
      options: {
        strategy: {
          impulsePct: 0.5,
          pullbackPct: 0.1,
          volumeMultiple: 1.5,
          candleStrength: 0.7,
        },
        targetRs: [0.5, 1, 1.5],
        maxBars: [3, 5, 10],
        costBps: [0, 2, 5, 10],
        ...options,
      },
    })));
    const report = {
      generatedAt: new Date().toISOString(),
      source,
      minimumBars,
      bars: datasets.reduce((sum, dataset) => sum + dataset.bars.length, 0),
      sessions: datasets.length,
      symbols: [...new Set(datasets.map((dataset) => dataset.symbol))].sort(),
      ...result,
    };
    await mkdir(dirname(outputPath), { recursive: true });
    await writeFile(outputPath, `${JSON.stringify(report, null, 2)}\n`);
    return { outputPath, report };
  } finally {
    await rm(loaded.directory, { recursive: true, force: true });
  }
}

const isMain = process.argv[1]
  && resolve(process.argv[1]) === fileURLToPath(import.meta.url);
if (isMain) {
  const { outputPath, report } = await runPullbackCurlBacktest();
  const best = [...report.variants]
    .sort((left, right) => right.net.averageR - left.net.averageR)[0];
  console.log(JSON.stringify({
    outputPath,
    sessions: report.sessions,
    bars: report.bars,
    period: report.period,
    best: best && {
      name: best.name,
      trades: best.net.trades,
      averageR: best.net.averageR,
      totalR: best.net.totalR,
      winRate: best.net.winRate,
      maximumDrawdownR: best.net.maximumDrawdownR,
      validation: best.walkForward.validation,
    },
  }, null, 2));
}
