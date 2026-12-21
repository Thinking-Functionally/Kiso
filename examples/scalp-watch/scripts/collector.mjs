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
  normalizeMicrostructure,
  selectPilotMarkets,
} from './collector-core.mjs';
import { RawEventStore } from './collector-event-store.mjs';
import { HyperliquidStreamCollector } from './collector-stream.mjs';

const gzipAsync = promisify(gzip);
const dataDir = resolve(process.env.COLLECTOR_DATA_DIR ?? '.data/collector');
const dbPath = join(dataDir, 'collector.sqlite');
const archiveDir = join(dataDir, 'archives');
const rawEventArchiveDir = join(dataDir, 'raw-events');
const universeDir = join(dataDir, 'universe');
const intervalMs = Number(process.env.COLLECTOR_INTERVAL_MS ?? 60_000);
const universeIntervalMs = Number(process.env.COLLECTOR_UNIVERSE_INTERVAL_MS ?? 900_000);
const marketLimit = Math.max(1, Number(process.env.COLLECTOR_MARKETS ?? 50));
const concurrency = Math.max(1, Number(process.env.COLLECTOR_CONCURRENCY ?? 4));
const defaultPinnedIndexMarkets = [
  'xyz:SP500',
  'xyz:XYZ100',
  'xyz:JP225',
  'xyz:KR200',
  'xyz:NIFTY',
  'xyz:DXY',
  'xyz:H100',
  'xyz:IBOV',
];
const pinnedMarkets = (process.env.COLLECTOR_PINNED_MARKETS ?? defaultPinnedIndexMarkets.join(','))
  .split(',')
  .map((value) => value.trim())
  .filter(Boolean);
const port = Number(process.env.COLLECTOR_PORT ?? 8080);
const apiUrl = process.env.HYPERLIQUID_API_URL ?? 'https://api.hyperliquid.xyz/info';
const wsUrl = process.env.HYPERLIQUID_WS_URL ?? 'wss://api.hyperliquid.xyz/ws';
const streamEnabled = process.env.COLLECTOR_STREAM_ENABLED !== 'false';
const streamSymbolAllowlist = new Set(
  (process.env.COLLECTOR_STREAM_SYMBOLS ?? '')
    .split(',')
    .map((value) => value.trim())
    .filter(Boolean),
);

await mkdir(dataDir, { recursive: true });
await mkdir(archiveDir, { recursive: true });
await mkdir(rawEventArchiveDir, { recursive: true });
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
  CREATE TABLE IF NOT EXISTS microstructure (
    provider_symbol TEXT NOT NULL,
    timestamp INTEGER NOT NULL,
    symbol TEXT NOT NULL,
    captured_at TEXT NOT NULL,
    mark_px REAL,
    oracle_px REAL,
    mid_px REAL,
    funding REAL,
    open_interest REAL,
    spread REAL,
    spread_bps REAL,
    depth_qty REAL,
    depth_notional REAL,
    best_bid REAL,
    best_ask REAL,
    micro_price REAL,
    micro_offset_bps REAL,
    book_json TEXT NOT NULL,
    PRIMARY KEY(provider_symbol, timestamp)
  );
  CREATE INDEX IF NOT EXISTS candles_hour ON candles(timestamp, archived);
  CREATE INDEX IF NOT EXISTS microstructure_symbol_time
    ON microstructure(provider_symbol, timestamp);
  CREATE TABLE IF NOT EXISTS collector_state (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
  );
`);
const rawEventStore = new RawEventStore({ db, archiveDir: rawEventArchiveDir });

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
const upsertMicrostructure = db.prepare(`
  INSERT INTO microstructure
    (provider_symbol, timestamp, symbol, captured_at, mark_px, oracle_px, mid_px,
     funding, open_interest, spread, spread_bps, depth_qty, depth_notional,
     best_bid, best_ask, micro_price, micro_offset_bps, book_json)
  VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
  ON CONFLICT(provider_symbol, timestamp) DO UPDATE SET
    captured_at=excluded.captured_at, mark_px=excluded.mark_px,
    oracle_px=excluded.oracle_px, mid_px=excluded.mid_px, funding=excluded.funding,
    open_interest=excluded.open_interest, spread=excluded.spread,
    spread_bps=excluded.spread_bps, depth_qty=excluded.depth_qty,
    depth_notional=excluded.depth_notional, best_bid=excluded.best_bid,
    best_ask=excluded.best_ask, micro_price=excluded.micro_price,
    micro_offset_bps=excluded.micro_offset_bps, book_json=excluded.book_json
`);

const metrics = {
  startedAt: Date.now(),
  cycles: 0,
  requests: 0,
  rateLimited: 0,
  errors: 0,
  insertedCandles: 0,
  missingCandles: 0,
  insertedMicrostructure: 0,
  microstructureErrors: 0,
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
  if (dex === 'xyz' && name === 'xyz:CL') return 'commodity-perp';
  if (dex === 'xyz') return defaultPinnedIndexMarkets.includes(name)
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
  const selected = selectPilotMarkets(rows, marketLimit, pinnedMarkets);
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

async function collectMicrostructure(markets) {
  const timestamp = closedCandleStart();
  const capturedAt = new Date().toISOString();
  const requested = markets.filter((market) => pinnedMarkets.includes(market.providerSymbol));
  if (!requested.length) return;
  const [meta, contexts] = await info({ type: 'metaAndAssetCtxs', dex: 'xyz' });
  const contextBySymbol = new Map(
    meta.universe.map((asset, index) => [asset.name, contexts[index]]),
  );
  await mapLimit(requested, Math.min(concurrency, 2), async (market) => {
    try {
      const levels = await info({ type: 'l2Book', coin: market.providerSymbol });
      const snapshot = normalizeMicrostructure(
        market.symbol,
        market.providerSymbol,
        timestamp,
        contextBySymbol.get(market.providerSymbol),
        levels,
      );
      upsertMicrostructure.run(
        snapshot.providerSymbol,
        snapshot.timestamp,
        snapshot.symbol,
        capturedAt,
        snapshot.markPx ?? null,
        snapshot.oraclePx ?? null,
        snapshot.midPx ?? null,
        snapshot.funding ?? null,
        snapshot.openInterest ?? null,
        snapshot.spread ?? null,
        snapshot.spreadBps ?? null,
        snapshot.depthQty ?? null,
        snapshot.depthNotional ?? null,
        snapshot.bestBid ?? null,
        snapshot.bestAsk ?? null,
        snapshot.microPrice ?? null,
        snapshot.microOffsetBps ?? null,
        JSON.stringify(snapshot.book),
      );
      metrics.insertedMicrostructure += 1;
    } catch {
      metrics.microstructureErrors += 1;
    }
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
const streamMarkets = () => streamSymbolAllowlist.size
  ? markets.filter((market) => streamSymbolAllowlist.has(market.providerSymbol))
  : markets;
const streamCollector = new HyperliquidStreamCollector({
  url: wsUrl,
  markets: streamMarkets(),
  onEvents(events) {
    for (const event of events) rawEventStore.enqueue(event);
  },
});

async function cycle() {
  metrics.cycles += 1;
  if (!metrics.lastUniverseAt || Date.now() - metrics.lastUniverseAt >= universeIntervalMs) {
    markets = await discoverMarkets();
    await collectUniverse();
    if (streamEnabled) streamCollector.setMarkets(streamMarkets());
  }
  await collectCandles(markets);
  await collectMicrostructure(markets);
  await archiveCompletedHours();
  await rawEventStore.archiveCompletedHours();
  metrics.lastCycleAt = Date.now();
}

await cycle();
if (streamEnabled) streamCollector.start();
const rawFlushTimer = setInterval(() => {
  try {
    rawEventStore.flush();
  } catch (error) {
    metrics.errors += 1;
    console.error('raw-event-flush-failed', error);
  }
}, 1000);
rawFlushTimer.unref();
const timer = setInterval(() => cycle().catch(() => { metrics.errors += 1; }), intervalMs);
timer.unref();

const server = createServer((request, response) => {
  response.setHeader('content-type', request.url === '/health' ? 'application/json' : 'text/plain');
  if (request.url === '/health') {
    response.end(JSON.stringify({
      ok: metrics.markets > 0 && metrics.lastCycleAt !== null,
      metrics,
      stream: streamCollector.metrics,
      rawEvents: {
        ...rawEventStore.metrics,
        pending: rawEventStore.pending.length,
      },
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
    clearInterval(rawFlushTimer);
    streamCollector.stop();
    try {
      rawEventStore.flush();
    } catch (error) {
      console.error('raw-event-shutdown-flush-failed', error);
    }
    server.close(() => {
      db.close();
      process.exit(0);
    });
  });
}
