import { mkdir, rename, writeFile } from 'node:fs/promises';
import { createServer } from 'node:http';
import { dirname, join, resolve } from 'node:path';
import { promisify } from 'node:util';
import { gzip } from 'node:zlib';
import { DatabaseSync } from 'node:sqlite';
import {
  MINUTE_MS,
  archivePath,
  closedCandleStart,
  hourKey,
  mapLimit,
  normalizeCandle,
  selectPilotMarkets,
} from './collector-core.mjs';

const gzipAsync = promisify(gzip);
const dataDir = resolve(process.env.COLLECTOR_DATA_DIR ?? '.data/collector');
const dbPath = join(dataDir, 'collector.sqlite');
const archiveDir = join(dataDir, 'archives');
const universeDir = join(dataDir, 'universe');
const intervalMs = Number(process.env.COLLECTOR_INTERVAL_MS ?? 60_000);
const universeIntervalMs = Number(process.env.COLLECTOR_UNIVERSE_INTERVAL_MS ?? 900_000);
const marketLimit = Math.max(1, Number(process.env.COLLECTOR_MARKETS ?? 50));
const concurrency = Math.max(1, Number(process.env.COLLECTOR_CONCURRENCY ?? 4));
const port = Number(process.env.COLLECTOR_PORT ?? 8080);
const apiUrl = process.env.HYPERLIQUID_API_URL ?? 'https://api.hyperliquid.xyz/info';

await mkdir(dataDir, { recursive: true });
await mkdir(archiveDir, { recursive: true });
await mkdir(universeDir, { recursive: true });

const db = new DatabaseSync(dbPath);
db.exec(`
  PRAGMA journal_mode = WAL;
  PRAGMA synchronous = NORMAL;
  CREATE TABLE IF NOT EXISTS markets (
    symbol TEXT PRIMARY KEY,
    provider_symbol TEXT NOT NULL,
    dex TEXT NOT NULL,
    market_kind TEXT NOT NULL,
    asset_class TEXT NOT NULL,
    day_notional_volume REAL,
    updated_at TEXT NOT NULL
  );
  CREATE TABLE IF NOT EXISTS candles (
    provider_symbol TEXT NOT NULL,
    timestamp INTEGER NOT NULL,
    symbol TEXT NOT NULL,
    open REAL NOT NULL,
    high REAL NOT NULL,
    low REAL NOT NULL,
    close REAL NOT NULL,
    volume REAL NOT NULL,
    trade_count INTEGER NOT NULL,
    archived INTEGER NOT NULL DEFAULT 0,
    PRIMARY KEY(provider_symbol, timestamp)
  );
  CREATE INDEX IF NOT EXISTS candles_hour ON candles(timestamp, archived);
  CREATE TABLE IF NOT EXISTS collector_state (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
  );
`);

const upsertMarket = db.prepare(`
  INSERT INTO markets
    (symbol, provider_symbol, dex, market_kind, asset_class, day_notional_volume, updated_at)
  VALUES (?, ?, ?, ?, ?, ?, ?)
  ON CONFLICT(symbol) DO UPDATE SET
    provider_symbol=excluded.provider_symbol,
    dex=excluded.dex,
    market_kind=excluded.market_kind,
    asset_class=excluded.asset_class,
    day_notional_volume=excluded.day_notional_volume,
    updated_at=excluded.updated_at
`);
const upsertCandle = db.prepare(`
  INSERT INTO candles
    (provider_symbol, timestamp, symbol, open, high, low, close, volume, trade_count)
  VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
  ON CONFLICT(provider_symbol, timestamp) DO UPDATE SET
    symbol=excluded.symbol, open=excluded.open, high=excluded.high, low=excluded.low,
    close=excluded.close, volume=excluded.volume, trade_count=excluded.trade_count
`);
const archiveClaim = db.prepare('UPDATE candles SET archived = 1 WHERE provider_symbol = ? AND timestamp = ?');

const metrics = {
  startedAt: Date.now(),
  cycles: 0,
  requests: 0,
  rateLimited: 0,
  errors: 0,
  insertedCandles: 0,
  missingCandles: 0,
  lastCycleAt: null,
  lastUniverseAt: null,
  lastArchivedHour: null,
  markets: 0,
};

async function info(body) {
  metrics.requests += 1;
  let lastError;
  for (let attempt = 0; attempt < 5; attempt += 1) {
    const response = await fetch(apiUrl, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify(body),
    });
    if (response.status === 429) {
      metrics.rateLimited += 1;
      lastError = new Error('hyperliquid-rate-limited');
    } else if (!response.ok) {
      lastError = new Error(`hyperliquid-http-${response.status}`);
    } else {
      return response.json();
    }
    await new Promise((resolve) => setTimeout(resolve, 1000 * 2 ** attempt));
  }
  throw lastError;
}

function classify(asset, dex) {
  const name = String(asset?.name ?? '');
  if (dex === 'xyz') return /^(SP500|JP225|H100|NIFTY|KR200|DXY|XYZ100)$/.test(name.slice(4))
    ? 'index-perp'
    : 'equity-perp';
  return dex ? 'hip3-perp' : 'crypto-perp';
}

async function discoverMarkets() {
  const [meta, contexts] = await info({ type: 'metaAndAssetCtxs', dex: 'xyz' });
  const rows = meta.universe.flatMap((asset, index) => {
    if (!String(asset.name).startsWith('xyz:')) return [];
    const context = contexts[index] ?? {};
    return [{
      symbol: `${asset.name.slice(4)}.US`,
      providerSymbol: asset.name,
      dex: 'xyz',
      marketKind: 'hip3-perp',
      assetClass: classify(asset, 'xyz'),
      dayNotionalVolume: Number(context.dayNtlVlm),
    }];
  });
  const selected = selectPilotMarkets(rows, marketLimit);
  const updatedAt = new Date().toISOString();
  for (const row of selected) {
    upsertMarket.run(
      row.symbol,
      row.providerSymbol,
      row.dex,
      row.marketKind,
      row.assetClass,
      row.dayNotionalVolume,
      updatedAt,
    );
  }
  metrics.markets = selected.length;
  metrics.lastUniverseAt = Date.now();
  return selected;
}

async function collectUniverse() {
  const [dexes, core, spot] = await Promise.all([
    info({ type: 'perpDexs' }),
    info({ type: 'metaAndAssetCtxs' }),
    info({ type: 'spotMetaAndAssetCtxs' }),
  ]);
  const rows = [];
  const add = (meta, contexts, dex) => {
    for (let index = 0; index < meta.universe.length; index += 1) {
      const asset = meta.universe[index];
      const context = contexts[index] ?? {};
      const providerSymbol = dex ? `${dex}:${asset.name.replace(`${dex}:`, '')}` : asset.name;
      rows.push({
        symbol: dex === 'xyz' ? `${asset.name.slice(4)}.US` : providerSymbol,
        providerSymbol,
        dex: dex || 'core',
        marketKind: dex ? 'hip3-perp' : 'perp',
        assetClass: dex === 'xyz' ? classify(asset, dex) : 'crypto-perp',
        dayNotionalVolume: Number(context.dayNtlVlm),
        dayBaseVolume: Number(context.dayBaseVlm),
        markPx: Number(context.markPx),
        oraclePx: Number(context.oraclePx),
        openInterest: Number(context.openInterest),
        funding: Number(context.funding),
      });
    }
  };
  add(core[0], core[1], '');
  for (const dex of dexes) {
    if (!dex) continue;
    const response = await info({ type: 'metaAndAssetCtxs', dex: dex.name });
    add(response[0], response[1], dex.name);
    await new Promise((resolve) => setTimeout(resolve, 100));
  }
  const [spotMeta, spotContexts] = spot;
  for (let index = 0; index < spotMeta.universe.length; index += 1) {
    const asset = spotMeta.universe[index];
    const context = spotContexts[index] ?? {};
    rows.push({
      symbol: asset.name,
      providerSymbol: asset.name,
      dex: 'spot',
      marketKind: 'spot',
      assetClass: 'spot',
      dayNotionalVolume: Number(context.dayNtlVlm),
      markPx: Number(context.markPx),
    });
  }
  const timestamp = Date.now();
  const payload = `${JSON.stringify({ capturedAt: new Date(timestamp).toISOString(), rows })}\n`;
  const compressed = await gzipAsync(payload);
  const path = join(universeDir, `${new Date(timestamp).toISOString().slice(0, 16).replace(':', '-')}.json.gz`);
  await writeFile(`${path}.tmp`, compressed);
  await rename(`${path}.tmp`, path);
  await writeFile(join(universeDir, 'latest.json.gz'), compressed);
}

async function collectCandles(markets) {
  const minute = closedCandleStart();
  const startTime = minute - MINUTE_MS;
  await mapLimit(markets, concurrency, async (market) => {
    try {
      const candles = await info({
        type: 'candleSnapshot',
        req: {
          coin: market.providerSymbol,
          interval: '1m',
          startTime,
          endTime: minute + MINUTE_MS,
        },
      });
      const candle = (candles ?? [])
        .map((row) => normalizeCandle(market.symbol, market.providerSymbol, row))
        .find((row) => row.timestamp === minute);
      if (!candle) {
        metrics.missingCandles += 1;
        return;
      }
      upsertCandle.run(
        candle.providerSymbol,
        candle.timestamp,
        candle.symbol,
        candle.open,
        candle.high,
        candle.low,
        candle.close,
        candle.volume,
        candle.tradeCount,
      );
      metrics.insertedCandles += 1;
    } catch {
      metrics.errors += 1;
    }
    await new Promise((resolve) => setTimeout(resolve, 100));
  });
}

async function archiveCompletedHours() {
  const cutoff = Math.floor(Date.now() / 3_600_000) * 3_600_000;
  const rows = db.prepare(`
    SELECT * FROM candles
    WHERE timestamp < ? AND archived = 0
    ORDER BY timestamp, provider_symbol
  `).all(cutoff);
  const groups = new Map();
  for (const row of rows) {
    const key = hourKey(row.timestamp);
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key).push(row);
  }
  for (const [key, hourRows] of groups) {
    const path = join(archiveDir, archivePath(hourRows[0].timestamp));
    await mkdir(dirname(path), { recursive: true });
    const body = `${hourRows.map((row) => JSON.stringify(row)).join('\n')}\n`;
    await writeFile(`${path}.tmp`, await gzipAsync(body));
    await rename(`${path}.tmp`, path);
    db.exec('BEGIN');
    try {
      for (const row of hourRows) archiveClaim.run(row.provider_symbol, row.timestamp);
      db.exec('COMMIT');
    } catch (error) {
      db.exec('ROLLBACK');
      throw error;
    }
    metrics.lastArchivedHour = key;
  }
}

let markets = await discoverMarkets();
await collectUniverse();

async function cycle() {
  metrics.cycles += 1;
  if (!metrics.lastUniverseAt || Date.now() - metrics.lastUniverseAt >= universeIntervalMs) {
    markets = await discoverMarkets();
    await collectUniverse();
  }
  await collectCandles(markets);
  await archiveCompletedHours();
  metrics.lastCycleAt = Date.now();
}

await cycle();
const timer = setInterval(() => cycle().catch(() => { metrics.errors += 1; }), intervalMs);
timer.unref();

const server = createServer((request, response) => {
  response.setHeader('content-type', request.url === '/health' ? 'application/json' : 'text/plain');
  if (request.url === '/health') {
    response.end(JSON.stringify({
      ok: metrics.markets > 0 && metrics.lastCycleAt !== null,
      metrics,
      dbBytes: DatabaseSync ? db.prepare('PRAGMA page_count').get().page_count * 4096 : 0,
    }));
    return;
  }
  if (request.url === '/metrics') {
    response.end(Object.entries(metrics)
      .map(([key, value]) => `scalp_collector_${key} ${Number(value) || 0}`)
      .join('\n'));
    return;
  }
  response.statusCode = 404;
  response.end('not-found');
});
server.listen(port, '0.0.0.0');

for (const signal of ['SIGINT', 'SIGTERM']) {
  process.on(signal, () => {
    clearInterval(timer);
    server.close(() => {
      db.close();
      process.exit(0);
    });
  });
}
