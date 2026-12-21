import { createServer as createHttpServer } from 'node:http';
import { execFile } from 'node:child_process';
import { promisify } from 'node:util';
import { buildWorker, loadDevBindings, startMiniflare } from './miniflare.mjs';
import { ScalpWatchCache } from './sqlite-cache.mjs';
import {
  canonicalDataset,
  canonicalSnapshot,
  createAdapterRegistry,
  hyperliquidAssetClass,
  hyperliquidInstrument,
  marketParts,
  normalizeProviderSymbol,
  requestedWindow,
  tradingContextWindow,
} from './market-adapters.mjs';
import { createServer as createViteServer } from 'vite';
import { resolve } from 'node:path';

await buildWorker();
const bindings = await loadDevBindings();
const execFileAsync = promisify(execFile);
const { dispatch, close } = await startMiniflare({ bindings });
const cache = new ScalpWatchCache(resolve('.data/scalp-watch.sqlite'));
const universeRefreshAttempts = new Map();
const universeWarmupAttempts = new Map();
const paperSettlementAttempts = new Set();

async function downloadYahooHistory(symbol, days) {
  const yahooSymbol = symbol.endsWith('.US') ? symbol.slice(0, -3) : symbol;
  const window = requestedWindow(days);
  const end = Math.floor(window.end / 1000);
  const start = Math.floor(window.start / 1000);
  const rows = [];
  let unavailableChunks = 0;
  for (let period = start; period < end; period += 7 * 86400) {
    const next = Math.min(period + 7 * 86400, end);
    const query = `period1=${period}&period2=${next}&interval=1m&includePrePost=false`;
    let response;
    let payload;
    for (let attempt = 0; attempt < 5; attempt += 1) {
      const host = 'query1.finance.yahoo.com';
      const url = `https://${host}/v8/finance/chart/${encodeURIComponent(yahooSymbol)}?${query}`;
      try {
        const result = await execFileAsync('curl', [
          '--silent',
          '--show-error',
          '--fail',
          '--max-time', '20',
          '--user-agent', 'Mozilla/5.0 scalp-watch/1.0',
          '--header', 'accept: application/json',
          url,
        ], { maxBuffer: 24 * 1024 * 1024 });
        response = { status: 200 };
        payload = JSON.parse(result.stdout);
        break;
      } catch {
        response = { status: 404 };
      }
      if (attempt < 4) await new Promise((resolve) => setTimeout(resolve, 1000 * (2 ** attempt)));
    }
    if (response?.status !== 200 || !payload) {
      unavailableChunks += 1;
      continue;
    }
    await new Promise((resolve) => setTimeout(resolve, 300));
    const result = payload?.chart?.result?.[0];
    const quote = result?.indicators?.quote?.[0];
    if (!result?.timestamp || !quote) continue;
    const timeZone = result.meta?.exchangeTimezoneName
      || (symbol.endsWith('.US') ? 'America/New_York' : 'Asia/Taipei');
    for (let index = 0; index < result.timestamp.length; index += 1) {
      const values = [quote.open[index], quote.high[index], quote.low[index], quote.close[index], quote.volume[index]];
      if (!values.every(Number.isFinite)) continue;
      const clock = marketParts(result.timestamp[index] * 1000, timeZone);
      rows.push({
        symbol,
        day: clock.day,
        minute: clock.minute,
        time: new Date(result.timestamp[index] * 1000).toISOString(),
        open: values[0],
        high: values[1],
        low: values[2],
        close: values[3],
        volume: values[4],
      });
    }
  }
  const unique = [...new Map(rows.map((bar) => [`${bar.day}:${bar.minute}`, bar])).values()]
    .sort((a, b) => a.day.localeCompare(b.day) || a.minute - b.minute);
  const grouped = new Map();
  const context = tradingContextWindow('yahoo', true);
  for (const bar of unique) {
    if (bar.minute < context.start || bar.minute > context.end) continue;
    if (!grouped.has(bar.day)) grouped.set(bar.day, []);
    grouped.get(bar.day).push(bar);
  }
  if (!unique.length) {
    throw new Error(`yahoo-history-unavailable:${unavailableChunks}`);
  }
  return [...grouped].map(([day, bars]) => canonicalDataset({
    provider: 'yahoo',
    symbol,
    day,
    bars: bars.map(({ symbol: ignored, day: ignoredDay, ...bar }) => bar),
  }));
}

function hyperliquidCoin(symbol) {
  return normalizeProviderSymbol(symbol, 'hyperliquid').providerSymbol;
}

async function hyperliquidInfo(body) {
  let lastError;
  for (let attempt = 0; attempt < 5; attempt += 1) {
    try {
      const result = await execFileAsync('curl', [
        '--silent',
        '--show-error',
        '--fail',
        '--max-time', '20',
        '--header', 'content-type: application/json',
        '--data', JSON.stringify(body),
        'https://api.hyperliquid.xyz/info',
      ], { maxBuffer: 24 * 1024 * 1024 });
      return JSON.parse(result.stdout);
    } catch (error) {
      lastError = error;
      if (attempt < 4) await new Promise((resolve) => setTimeout(resolve, 1000 * (2 ** attempt)));
    }
  }
  throw lastError;
}

async function downloadHyperliquidHistory(symbol, days) {
  // Hyperliquid's equity-like markets are HIP-3 perpetuals. `xyz:AAPL` is not
  // Apple common stock and its bars represent the perp market, not NASDAQ trades.
  // Six-hour chunks avoid oversized candleSnapshot responses and are deduplicated
  // by candle open time before storage.
  const coin = hyperliquidCoin(symbol);
  if (!coin) throw new Error('invalid-symbols');
  const { start, end } = requestedWindow(days);
  const chunk = 6 * 3600_000;
  const rows = [];
  for (let cursor = start; cursor < end; cursor += chunk) {
    const next = Math.min(cursor + chunk, end);
    const candles = await hyperliquidInfo({
      type: 'candleSnapshot',
      req: { coin, interval: '1m', startTime: cursor, endTime: next },
    });
    if (!Array.isArray(candles)) throw new Error('hyperliquid-invalid-history');
    for (const candle of candles) {
      rows.push({
        time: new Date(candle.t).toISOString(),
        timestamp: candle.t,
        open: Number(candle.o),
        high: Number(candle.h),
        low: Number(candle.l),
        close: Number(candle.c),
        volume: Number(candle.v),
        tradeCount: Number(candle.n),
        notional: Number(candle.v) * Number(candle.c),
      });
    }
    await new Promise((resolve) => setTimeout(resolve, 150));
  }
  const unique = [...new Map(rows.map((row) => [row.timestamp, row])).values()]
    .sort((a, b) => a.timestamp - b.timestamp);
  const grouped = new Map();
  const context = tradingContextWindow('hyperliquid', true);
  for (const row of unique) {
    const local = marketParts(row.timestamp, 'America/New_York');
    if (local.minute < context.start || local.minute > context.end) continue;
    const day = local.day;
    if (!grouped.has(day)) grouped.set(day, []);
    grouped.get(day).push({
      time: row.time,
      minute: local.minute,
      open: row.open,
      high: row.high,
      low: row.low,
      close: row.close,
      volume: row.volume,
      tradeCount: row.tradeCount,
      notional: row.notional,
    });
  }
  return [...grouped].map(([day, bars]) => canonicalDataset({
    provider: 'hyperliquid',
    symbol,
    providerSymbol: coin,
    day,
    bars,
  }));
}

async function fetchHyperliquidSnapshot(symbol) {
  const coin = hyperliquidCoin(symbol);
  const [[meta, contexts], levels] = await Promise.all([
    hyperliquidInfo({ type: 'metaAndAssetCtxs', dex: 'xyz' }),
    hyperliquidInfo({ type: 'l2Book', coin }),
  ]);
  const index = meta.universe.findIndex((asset) => asset.name === coin);
  if (index < 0 || !contexts[index]) throw new Error('hyperliquid-market-not-found');
  const context = contexts[index];
  const bids = levels?.levels?.[0] ?? [];
  const asks = levels?.levels?.[1] ?? [];
  const bestBid = Number(bids[0]?.px);
  const bestAsk = Number(asks[0]?.px);
  const spread = Number.isFinite(bestBid) && Number.isFinite(bestAsk) ? bestAsk - bestBid : null;
  const mid = Number(context.midPx) || ((bestBid + bestAsk) / 2);
  const bestBidSize = Number(bids[0]?.sz);
  const bestAskSize = Number(asks[0]?.sz);
  const microPrice = Number.isFinite(bestBid) && Number.isFinite(bestAsk)
    && Number.isFinite(bestBidSize) && Number.isFinite(bestAskSize)
    && bestBidSize + bestAskSize > 0
    ? ((bestBid * bestAskSize) + (bestAsk * bestBidSize)) / (bestBidSize + bestAskSize)
    : mid;
  // This is point-in-time depth for the first ten displayed levels, not historical
  // depth. quantity and notional are intentionally separate because contract size
  // and price differ across venues/assets.
  const depthQty = [...bids.slice(0, 10), ...asks.slice(0, 10)]
    .reduce((sum, level) => sum + Number(level.sz || 0), 0);
  const depthNotional = [...bids.slice(0, 10), ...asks.slice(0, 10)]
    .reduce((sum, level) => sum + Number(level.sz || 0) * Number(level.px || 0), 0);
  return canonicalSnapshot({
    symbol,
    source: 'hyperliquid',
    capturedAt: new Date().toISOString(),
    markPx: Number(context.markPx),
    oraclePx: Number(context.oraclePx),
    midPx: mid,
    funding: Number(context.funding),
    openInterest: Number(context.openInterest),
    dayNotionalVolume: Number(context.dayNtlVlm),
    spread,
    spreadBps: spread !== null && mid > 0 ? (spread / mid) * 10_000 : null,
    depthQty,
    depthNotional,
    microPrice,
    microOffsetBps: mid > 0 ? ((microPrice - mid) / mid) * 10_000 : null,
    book: { bids: bids.slice(0, 10), asks: asks.slice(0, 10) },
  });
}

async function fetchHyperliquidUniverse() {
  const [meta, contexts] = await hyperliquidInfo({ type: 'metaAndAssetCtxs', dex: 'xyz' });
  const rows = [];
  for (let index = 0; index < meta.universe.length; index += 1) {
    const asset = meta.universe[index];
    const context = contexts[index] ?? {};
    if (!asset.name.startsWith('xyz:')) continue;
    const symbol = `${asset.name.slice(4)}.US`;
    const mid = Number(context.midPx) || Number(context.markPx);
    rows.push({
      symbol,
      providerSymbol: asset.name,
      name: asset.name,
      assetClass: hyperliquidAssetClass(asset),
      latest: mid,
      changePct: Number(context.prevDayPx) > 0
        ? ((mid - Number(context.prevDayPx)) / Number(context.prevDayPx)) * 100
        : null,
      dayNotionalVolume: Number(context.dayNtlVlm),
      dayBaseVolume: Number(context.dayBaseVlm),
      openInterest: Number(context.openInterest),
      funding: Number(context.funding),
      markPx: Number(context.markPx),
      oraclePx: Number(context.oraclePx),
      midPx: mid,
      spread: null,
      spreadBps: null,
      depthQty: null,
      depthNotional: null,
      maxLeverage: Number(asset.maxLeverage),
    });
  }

  const candidates = rows
    .filter((row) => Number.isFinite(row.dayNotionalVolume) && row.dayNotionalVolume >= 100_000)
    .sort((a, b) => b.dayNotionalVolume - a.dayNotionalVolume);
  for (const row of candidates) {
    const book = await hyperliquidInfo({ type: 'l2Book', coin: row.providerSymbol });
    const bids = book?.levels?.[0] ?? [];
    const asks = book?.levels?.[1] ?? [];
    const bid = Number(bids[0]?.px);
    const ask = Number(asks[0]?.px);
    const depth = [...bids.slice(0, 10), ...asks.slice(0, 10)];
    row.spread = Number.isFinite(bid) && Number.isFinite(ask) ? ask - bid : null;
    row.spreadBps = row.spread !== null && row.midPx > 0 ? (row.spread / row.midPx) * 10_000 : null;
    row.depthQty = depth.reduce((sum, level) => sum + Number(level.sz || 0), 0);
    row.depthNotional = depth.reduce((sum, level) => sum + Number(level.sz || 0) * Number(level.px || 0), 0);
    await new Promise((resolve) => setTimeout(resolve, 150));
  }
  const ranked = candidates
    .filter((row) =>
      Number.isFinite(row.spreadBps)
      && row.depthNotional >= 10_000
      && row.spreadBps <= 25,
    )
    .map((row, index) => ({ ...row, eligible: true, rank: index + 1 }));
  const rankBySymbol = new Map(ranked.map((row) => [row.symbol, row]));
  const finalRows = rows.map((row) => rankBySymbol.get(row.symbol) ?? { ...row, eligible: false, rank: null });
  const day = marketParts(Date.now(), 'America/New_York').day;
  cache.storeUniverse(day, finalRows);
  return {
    day,
    total: finalRows.length,
    eligible: ranked.length,
    top20: ranked.slice(0, 20),
  };
}

async function fetchAllHyperliquidAssets(snapshotDay = marketParts(Date.now(), 'America/New_York').day) {
  const [dexes, core, spot] = await Promise.all([
    hyperliquidInfo({ type: 'perpDexs' }),
    hyperliquidInfo({ type: 'metaAndAssetCtxs' }),
    hyperliquidInfo({ type: 'spotMetaAndAssetCtxs' }),
  ]);
  const rows = [];
  const addPerps = (meta, contexts, dex) => {
    for (let index = 0; index < meta.universe.length; index += 1) {
      const asset = meta.universe[index];
      const context = contexts[index] ?? {};
      const providerSymbol = dex ? `${dex}:${asset.name.replace(`${dex}:`, '')}` : asset.name;
      const display = dex ? asset.name.replace(`${dex}:`, '') : asset.name;
      rows.push({
        symbol: dex === 'xyz' ? `${display}.US` : providerSymbol,
        providerSymbol,
        name: asset.name,
        dex: dex || 'core',
        marketKind: dex ? 'hip3-perp' : 'perp',
        assetClass: dex === 'xyz' ? hyperliquidAssetClass(asset) : 'crypto-perp',
        dayNotionalVolume: Number(context.dayNtlVlm),
        dayBaseVolume: Number(context.dayBaseVlm),
        openInterest: Number(context.openInterest),
        funding: Number(context.funding),
        markPx: Number(context.markPx),
        oraclePx: Number(context.oraclePx),
        midPx: Number(context.midPx),
        maxLeverage: Number(asset.maxLeverage),
        eligible: false,
        rank: null,
      });
    }
  };
  addPerps(core[0], core[1], '');
  for (const dex of dexes) {
    if (!dex) continue;
    const response = await hyperliquidInfo({ type: 'metaAndAssetCtxs', dex: dex.name });
    addPerps(response[0], response[1], dex.name);
  }
  const [spotMeta, spotContexts] = spot;
  for (let index = 0; index < spotMeta.universe.length; index += 1) {
    const asset = spotMeta.universe[index];
    const context = spotContexts[index] ?? {};
    rows.push({
      symbol: asset.name,
      providerSymbol: asset.name,
      name: asset.name,
      dex: 'spot',
      marketKind: 'spot',
      assetClass: 'spot',
      dayNotionalVolume: Number(context.dayNtlVlm),
      dayBaseVolume: Number(context.dayBaseVlm),
      openInterest: null,
      funding: null,
      markPx: Number(context.markPx),
      oraclePx: null,
      midPx: Number(context.midPx),
      maxLeverage: null,
      eligible: false,
      rank: null,
    });
  }
  const unique = [...new Map(rows.map((row) => [`${row.dex}:${row.providerSymbol}`, row])).values()];
  const day = snapshotDay;
  cache.storeUniverse(day, unique);
  return {
    day,
    total: unique.length,
    perps: unique.filter((row) => row.marketKind === 'perp').length,
    hip3Perps: unique.filter((row) => row.marketKind === 'hip3-perp').length,
    spot: unique.filter((row) => row.marketKind === 'spot').length,
    dexes: [...new Set(unique.map((row) => row.dex))],
  };
}

async function fetchHyperliquidLive(symbol) {
  const coin = hyperliquidCoin(symbol);
  const end = Date.now();
  const start = end - 12 * 3600_000;
  const candles = await hyperliquidInfo({
    type: 'candleSnapshot',
    req: { coin, interval: '1m', startTime: start, endTime: end },
  });
  const allRows = candles.map((candle) => {
    const local = marketParts(Number(candle.t), 'America/New_York');
    return {
      day: local.day,
      time: new Date(Number(candle.t)).toISOString(),
      minute: local.minute,
      open: Number(candle.o),
      high: Number(candle.h),
      low: Number(candle.l),
      close: Number(candle.c),
      volume: Number(candle.v),
      tradeCount: Number(candle.n),
      notional: Number(candle.v) * Number(candle.c),
    };
  });
  const sessionDay = allRows.at(-1)?.day ?? marketParts(Date.now(), 'America/New_York').day;
  const context = tradingContextWindow('hyperliquid', true);
  const rows = allRows
    .filter((bar) => bar.day === sessionDay
      && bar.minute >= context.start
      && bar.minute <= context.end)
    .map(({ day, ...bar }) => bar);
  const snapshot = await fetchHyperliquidSnapshot(symbol);
  cache.storeSnapshot(snapshot);
  const latest = rows.at(-1);
  const dataset = canonicalDataset({
    provider: 'hyperliquid',
    symbol,
    providerSymbol: coin,
    day: sessionDay,
    bars: rows,
    metadata: {
      instrument: hyperliquidInstrument(coin),
      markPx: snapshot.markPx,
      midPx: snapshot.midPx,
      spread: snapshot.spread,
      spreadBps: snapshot.spreadBps,
      oraclePx: snapshot.oraclePx,
      capturedAt: snapshot.capturedAt,
      funding: snapshot.funding,
      openInterest: snapshot.openInterest,
      depthNotional: snapshot.depthNotional,
      microPrice: snapshot.microPrice,
      microOffsetBps: snapshot.microOffsetBps,
      note: '24/7 HIP-3 perpetual; not exchange equity tape',
      session: 'New York 09:00-16:30; OR starts 09:30; closed bars only',
      execution: 'paper-only',
    },
  });
  cache.upsertDatasets([dataset], 'hyperliquid');
  return dataset;
}

async function fetchHyperliquidCandleSnapshot(symbol) {
  const coin = hyperliquidCoin(symbol);
  const end = Date.now();
  const candles = await hyperliquidInfo({
    type: 'candleSnapshot',
    req: { coin, interval: '1m', startTime: end - 12 * 3600_000, endTime: end },
  });
  const allRows = candles.map((candle) => {
    const local = marketParts(Number(candle.t), 'America/New_York');
    return {
      day: local.day,
      time: new Date(Number(candle.t)).toISOString(),
      minute: local.minute,
      open: Number(candle.o),
      high: Number(candle.h),
      low: Number(candle.l),
      close: Number(candle.c),
      volume: Number(candle.v),
      tradeCount: Number(candle.n),
      notional: Number(candle.v) * Number(candle.c),
    };
  });
  const sessionDay = allRows.at(-1)?.day ?? marketParts(end, 'America/New_York').day;
  const context = tradingContextWindow('hyperliquid', true);
  const dataset = canonicalDataset({
    provider: 'hyperliquid',
    symbol,
    providerSymbol: coin,
    day: sessionDay,
    bars: allRows
      .filter((bar) => bar.day === sessionDay
        && bar.minute >= context.start
        && bar.minute <= context.end)
      .map(({ day, ...bar }) => bar),
    metadata: {
      instrument: hyperliquidInstrument(coin),
      note: '24/7 HIP-3 perpetual; not exchange equity tape',
      execution: 'paper-only',
    },
  });
  cache.upsertDatasets([dataset], 'hyperliquid');
  return dataset;
}

async function warmHyperliquidCandidates(symbols, concurrency = 2) {
  let index = 0;
  const failed = [];
  const worker = async () => {
    while (index < symbols.length) {
      const symbol = symbols[index];
      index += 1;
      try {
        await fetchHyperliquidLive(symbol);
      } catch (error) {
        failed.push({ symbol, error: error instanceof Error ? error.message : 'warmup-failed' });
      }
      await new Promise((resolve) => setTimeout(resolve, 150));
    }
  };
  await Promise.all(Array.from({ length: Math.min(concurrency, symbols.length) }, worker));
  return failed;
}

function paperTradesForPayload(payload) {
  const results = [];
  for (const dataset of payload.datasets ?? []) {
    const day = dataset.day;
    const latest = dataset.bars.at(-1);
    if (!latest) continue;
    for (const trade of cache.openPaperTrades(day)) {
      if (trade.symbol !== dataset.symbol) continue;
      const exit = [...dataset.bars]
        .filter((bar) => bar.minute > trade.signal_minute && bar.minute < 960)
        .map((bar) => {
          const stop = trade.side === 'long' ? bar.low <= trade.stop : bar.high >= trade.stop;
          const target = trade.side === 'long' ? bar.high >= trade.target : bar.low <= trade.target;
          return stop
            ? { price: trade.stop, minute: bar.minute, reason: 'stop' }
            : target
              ? { price: trade.target, minute: bar.minute, reason: 'target' }
              : null;
        })
        .find(Boolean);
      if (exit) {
        cache.closePaperTrade(trade.id, exit);
      } else {
        results.push({
          id: trade.id,
          symbol: trade.symbol,
          side: trade.side,
          entry: trade.entry,
          mark: latest.close,
          stop: trade.stop,
          target: trade.target,
        });
      }
    }
  }
  return results;
}

function settleCachedPaperTrades() {
  for (const trade of cache.openPaperTrades()) {
    const last = cache.closingCachedBar(trade.symbol, 'hyperliquid', trade.day);
    if (last) {
      cache.closePaperTrade(trade.id, {
        price: last.close,
        minute: last.minute,
        reason: 'close',
      });
    }
  }
}

const adapters = createAdapterRegistry([
  {
    name: 'yahoo',
    capabilities: ['history'],
    history: downloadYahooHistory,
  },
  {
    name: 'hyperliquid',
    capabilities: ['history', 'snapshot'],
    history: downloadHyperliquidHistory,
    snapshot: fetchHyperliquidSnapshot,
  },
]);

function responseJson(value, response) {
  response.statusCode = 200;
  response.setHeader('content-type', 'application/json; charset=utf-8');
  response.end(JSON.stringify(value));
}

async function cachedBacktest(input) {
  // One cache adapter serves all historical providers. Venue-specific download
  // functions are selected through capabilities; the strategy always receives the
  // same canonical CSV-like dataset contract.
  const adapter = adapters.get(input.source);
  const fallbackSymbols = ['NVDA.US', 'TSLA.US', 'AAPL.US'];
  const symbols = (input.symbols ?? fallbackSymbols)
    .map((symbol) => normalizeProviderSymbol(symbol, input.source).symbol)
    .filter(Boolean);
  const stale = symbols.filter((symbol) => !cache.isFresh(symbol, input.source));
  if (stale.length) {
    const datasets = [];
    for (const symbol of stale) {
      datasets.push(...await adapter.history(symbol, Math.min(input.days ?? 29, 29)));
    }
    cache.upsertDatasets(datasets, input.source);
  }

  if (adapter.snapshot) {
    for (const symbol of symbols) cache.storeSnapshot(await adapter.snapshot(symbol));
  }
  const cutoff = new Date(Date.now() - Math.min(input.days ?? 29, 29) * 86400_000).toISOString().slice(0, 10);
  const datasets = cache.datasets(symbols, input.source, cutoff);
  if (!datasets.length) throw new Error(`${input.source}-history-empty`);
  const snapshotsBySymbol = new Map();
  for (const snapshot of cache.snapshotsForSymbols(symbols, input.source, cutoff)) {
    if (!snapshotsBySymbol.has(snapshot.symbol)) snapshotsBySymbol.set(snapshot.symbol, []);
    snapshotsBySymbol.get(snapshot.symbol).push(snapshot);
  }
  for (const dataset of datasets) {
    const capturedDay = dataset.day;
    dataset.snapshots = (snapshotsBySymbol.get(dataset.symbol) ?? [])
      .filter((snapshot) => snapshot.capturedAt.slice(0, 10) === capturedDay);
  }
  const result = await dispatch('http://127.0.0.1:8787/api/backtest', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ ...input, source: 'csv', datasets }),
  });
  const payload = await result.json();
  if (!result.ok || !payload.ok) {
    console.error('[scalp-watch backtest]', result.status, JSON.stringify({
      error: payload.error,
      source: input.source,
      symbols: symbols.slice(0, 3),
      datasetCount: datasets.length,
      bars: datasets.reduce((sum, dataset) => sum + dataset.bars.length, 0),
    }));
    throw new Error(payload.error || 'backtest-failed');
  }
  cache.recordRun(input, payload);
  return {
    ...payload,
    source: input.source,
    cache: { database: '.data/scalp-watch.sqlite', refreshed: stale.length > 0 },
  };
}

async function universeBacktest(input) {
  const asOfDay = String(input.asOfDay || new Date().toISOString().slice(0, 10));
  const query = {
    assetClass: input.assetClass ?? 'equity-perp',
    marketKind: input.marketKind ?? 'hip3-perp',
    limit: input.limit == null || Number(input.limit) === 0
      ? null
      : Math.max(1, Math.min(Number(input.limit), 920)),
    minVolume: Number(input.minVolume) || 100_000,
    maxSpreadBps: Number(input.maxSpreadBps) || 25,
    minDepthNotional: Number(input.minDepthNotional) || 10_000,
  };
  let candidates = cache.candidateUniverse(asOfDay, query);
  if (!candidates.length) {
    await fetchAllHyperliquidAssets(day);
    await fetchHyperliquidUniverse();
    candidates = cache.candidateUniverse(asOfDay, query);
  }

  const runs = [];
  for (const candidate of candidates) {
    const run = await cachedBacktest({
      ...input,
      source: 'hyperliquid',
      symbols: [candidate.symbol],
    });
    runs.push(run);
  }
  const positions = runs.flatMap((run) => run.positions ?? []);
  const totalR = runs.reduce((sum, run) => sum + Number(run.totalR ?? run['total-r'] ?? 0), 0);
  const signals = runs.reduce((sum, run) => sum + Number(run.signals ?? 0), 0);
  const result = {
    ok: runs.every((run) => run.ok),
    positions,
    days: Math.max(0, ...runs.map((run) => Number(run.days ?? 0))),
    signals,
    totalR,
    averageR: signals ? totalR / signals : 0,
    wins: runs.reduce((sum, run) => sum + Number(run.wins ?? 0), 0),
    winRate: signals
      ? (runs.reduce((sum, run) => sum + Number(run.wins ?? 0), 0) / signals) * 100
      : 0,
    cache: { database: '.data/scalp-watch.sqlite', refreshed: runs.some((run) => run.cache?.refreshed) },
    source: 'hyperliquid',
  };
  const bySymbol = new Map();
  for (const position of result.positions ?? []) {
    const symbol = position.signal?.symbol;
    if (!symbol) continue;
    if (!bySymbol.has(symbol)) bySymbol.set(symbol, []);
    bySymbol.get(symbol).push(position);
  }
  return {
    ...result,
    asOfDay,
    researchOnly: true,
    note: 'Current universe eligibility is applied to retained history; production use requires frozen prior-day membership.',
    universe: {
      assetClass: query.assetClass,
      marketKind: query.marketKind,
      candidates: candidates.map((candidate) => ({
        ...candidate,
        signals: bySymbol.get(candidate.symbol)?.length ?? 0,
      })),
      candidateCount: candidates.length,
      signalCount: bySymbol.size,
    },
  };
}

async function downloadUsEquityUniverse(input = {}) {
  const asOfDay = String(input.asOfDay || new Date().toISOString().slice(0, 10));
  const days = Math.max(1, Math.min(Number(input.days) || 7, 29));
  const classes = input.assetClasses ?? ['equity-perp', 'index-perp'];
  const candidates = classes.flatMap((assetClass) => cache.candidateUniverse(asOfDay, {
    assetClass,
    marketKind: 'hip3-perp',
    limit: null,
    minVolume: Number(input.minVolume) || 0,
    maxSpreadBps: Number(input.maxSpreadBps) || 10_000,
    minDepthNotional: Number(input.minDepthNotional) || 0,
  }));
  const results = [];
  const workers = 2;
  let cursor = 0;
  async function worker() {
    while (cursor < candidates.length) {
      const candidate = candidates[cursor++];
      try {
        const cached = cache.isFresh(candidate.symbol, 'hyperliquid');
        if (!cached || input.force === true) {
          const datasets = await downloadHyperliquidHistory(candidate.symbol, days);
          cache.upsertDatasets(datasets, 'hyperliquid');
        }
        const stored = cache.datasets([candidate.symbol], 'hyperliquid',
          new Date(Date.now() - days * 86400_000).toISOString().slice(0, 10));
        results.push({
          symbol: candidate.symbol,
          ok: stored.length > 0,
          cached,
          sessions: stored.length,
          bars: stored.reduce((sum, item) => sum + item.bars.length, 0),
        });
      } catch (error) {
        results.push({
          symbol: candidate.symbol,
          ok: false,
          cached: false,
          error: error instanceof Error ? error.message : 'download-failed',
        });
      }
      await new Promise((resolve) => setTimeout(resolve, 250));
    }
  }
  await Promise.all(Array.from({ length: workers }, worker));
  return {
    ok: true,
    asOfDay,
    days,
    candidates: candidates.length,
    downloaded: results.filter((item) => item.ok).length,
    failed: results.filter((item) => !item.ok).length,
    classes,
    candidatesByClass: Object.fromEntries(
      classes.map((assetClass) => [
        assetClass,
        candidates.filter((candidate) => candidate.asset_class === assetClass).length,
      ]),
    ),
    results,
  };
}

const api = createHttpServer(async (request, response) => {
  try {
    const chunks = [];
    for await (const chunk of request) chunks.push(chunk);
    const init = {
      method: request.method,
      headers: request.headers,
      body: request.method === 'GET' || request.method === 'HEAD' ? undefined : Buffer.concat(chunks),
    };
    if (request.url === '/api/backtest' && request.method === 'POST') {
      const input = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      if (adapters.list().includes(input.source)) {
        return responseJson(await cachedBacktest(input), response);
      }
      const result = await dispatch('http://127.0.0.1:8787/api/backtest', init);
      const payload = await result.json();
      if (result.ok && payload.ok) cache.recordRun(input, payload);
      response.statusCode = result.status;
      response.setHeader('content-type', 'application/json; charset=utf-8');
      response.end(JSON.stringify(payload));
      return;
    }
    if (request.url === '/api/backtest/universe' && request.method === 'POST') {
      const input = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      return responseJson(await universeBacktest(input), response);
    }
    if (request.url.startsWith('/api/backtest/shadow-history') && request.method === 'GET') {
      const query = new URL(request.url, 'http://127.0.0.1');
      return responseJson({ ok: true, runs: cache.shadowResearchRuns(query.searchParams.get('limit')) }, response);
    }
    if (request.url === '/api/history/hyperliquid/us-equities' && request.method === 'POST') {
      const input = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      return responseJson(await downloadUsEquityUniverse(input), response);
    }
    if (request.url === '/api/market' && request.method === 'POST') {
      const input = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      if (input.provider === 'hyperliquid') {
        const symbols = (input.symbols ?? ['NVDA.US', 'TSLA.US', 'AAPL.US'])
          .map((symbol) => normalizeProviderSymbol(symbol, 'hyperliquid').symbol)
          .filter(Boolean);
        const datasets = [];
        const failedSymbols = [];
        let cursor = 0;
        const fetchWorker = async () => {
          while (cursor < symbols.length) {
            const symbol = symbols[cursor];
            cursor += 1;
            try {
              datasets.push(await (input.orRefresh
                ? fetchHyperliquidCandleSnapshot(symbol)
                : fetchHyperliquidLive(symbol)));
            } catch (error) {
              failedSymbols.push({
                symbol,
                error: error instanceof Error ? error.message : 'market-fetch-failed',
              });
            }
          }
        };
        await Promise.all(Array.from({ length: Math.min(4, symbols.length) }, fetchWorker));
        const clock = marketParts(Date.now(), 'America/New_York');
        const settlementKey = clock.day;
        if (clock.minute >= 965 && !paperSettlementAttempts.has(settlementKey)) {
          paperSettlementAttempts.add(settlementKey);
          const openSymbols = [...new Set(cache.openPaperTrades(clock.day).map((trade) => trade.symbol))];
          await warmHyperliquidCandidates(openSymbols);
          settleCachedPaperTrades();
        }
        const payload = {
          ok: datasets.length > 0,
          source: 'hyperliquid',
          delayed: false,
          paperOnly: true,
          datasets,
          failedSymbols,
        };
        payload.paper = {
          open: paperTradesForPayload(payload),
          closed: cache.closedPaperTrades(clock.day),
          summaries: {
            baseline: cache.paperSummary(clock.day, 'baseline'),
            shadow: cache.paperSummary(clock.day, 'shadow'),
            oracle: cache.paperSummary(clock.day, 'shadow-oracle'),
            book: cache.paperSummary(clock.day, 'shadow-book'),
            combined: cache.paperSummary(clock.day, 'shadow-combined'),
          },
          summary: cache.paperSummary(clock.day),
        };
        return responseJson(payload, response);
      }
    }
    if (request.url === '/api/paper/open' && request.method === 'POST') {
      const input = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      cache.openPaperTrade(input);
      return responseJson({
        ok: true,
        open: cache.openPaperTrades(input.day),
        summaries: {
          baseline: cache.paperSummary(input.day, 'baseline'),
          shadow: cache.paperSummary(input.day, 'shadow'),
          oracle: cache.paperSummary(input.day, 'shadow-oracle'),
          book: cache.paperSummary(input.day, 'shadow-book'),
          combined: cache.paperSummary(input.day, 'shadow-combined'),
        },
        summary: cache.paperSummary(input.day),
      }, response);
    }
    if (request.url === '/api/paper' && request.method === 'GET') {
      settleCachedPaperTrades();
      return responseJson({
        ok: true,
        open: cache.openPaperTrades(),
        summaries: {
          baseline: cache.paperSummary(null, 'baseline'),
          shadow: cache.paperSummary(null, 'shadow'),
          oracle: cache.paperSummary(null, 'shadow-oracle'),
          book: cache.paperSummary(null, 'shadow-book'),
          combined: cache.paperSummary(null, 'shadow-combined'),
        },
        summary: cache.paperSummary(),
      }, response);
    }
    if (request.url === '/api/gates' && request.method === 'POST') {
      const input = JSON.parse(Buffer.concat(chunks).toString('utf8'));
      cache.recordShadowGate(input);
      return responseJson({ ok: true, summary: cache.shadowGateSummary(input.day) }, response);
    }
    if (request.url === '/api/gates' && request.method === 'GET') {
      const day = marketParts(Date.now(), 'America/New_York').day;
      return responseJson({ ok: true, day, summary: cache.shadowGateSummary(day) }, response);
    }
    if (request.url === '/api/universe/hyperliquid' && request.method === 'GET') {
      return responseJson(await fetchHyperliquidUniverse(), response);
    }
    if (request.url.startsWith('/api/universe/hyperliquid?') && request.method === 'GET') {
      const query = new URL(request.url, 'http://127.0.0.1');
      if (query.searchParams.get('scope') === 'all') {
        return responseJson(await fetchAllHyperliquidAssets(), response);
      }
      return responseJson(await fetchHyperliquidUniverse(), response);
    }
    if (request.url === '/api/candidates/live' && request.method === 'GET') {
      const clock = marketParts(Date.now(), 'America/New_York');
      const day = clock.day;
      const queryCandidates = (snapshotDay) => ['equity-perp', 'index-perp'].flatMap((assetClass) =>
        cache.candidateUniverse(snapshotDay, {
          assetClass,
          marketKind: 'hip3-perp',
          limit: 50,
          minVolume: 100_000,
          maxSpreadBps: 25,
          minDepthNotional: 10_000,
        }),
      );
      let snapshotDay = day;
      let candidates = queryCandidates(day);
      let refreshed = false;
      const attempts = universeRefreshAttempts.get(day) ?? [];
      const shouldRefresh = clock.minute >= 545
        && (attempts.length === 0 || (clock.minute >= 565 && attempts.length < 2));
      if (!candidates.length && shouldRefresh) {
        universeRefreshAttempts.set(day, [...attempts, clock.minute]);
        try {
          await fetchHyperliquidUniverse();
          candidates = queryCandidates(day);
          refreshed = candidates.length > 0;
        } catch (error) {
          console.warn('[scalp-watch universe]', error);
        }
      }
      if (!candidates.length) {
        snapshotDay = new Date(`${day}T12:00:00Z`).getTime() - 86400_000;
        snapshotDay = new Date(snapshotDay).toISOString().slice(0, 10);
        candidates = queryCandidates(snapshotDay);
      }
      const warmAttempts = universeWarmupAttempts.get(day) ?? [];
      const readyBeforeWarmup = cache.readyDatasetCount(
        candidates.map(({ symbol }) => symbol),
        'hyperliquid',
        day,
      );
      const shouldWarm = clock.minute >= 545
        && readyBeforeWarmup < candidates.length
        && (warmAttempts.length === 0 || (clock.minute >= 565 && warmAttempts.length < 2));
      let warmupFailures = [];
      if (shouldWarm) {
        universeWarmupAttempts.set(day, [...warmAttempts, clock.minute]);
        warmupFailures = await warmHyperliquidCandidates(candidates.map(({ symbol }) => symbol));
      }
      let ready = cache.readyDatasetCount(
        candidates.map(({ symbol }) => symbol),
        'hyperliquid',
        day,
      );
      const cutoff = new Date(Date.now() - 7 * 86400_000).toISOString().slice(0, 10);
      const cached = candidates.map((candidate) => {
        const providerSymbol = candidate.providerSymbol ?? candidate.provider_symbol
          ?? `xyz:${candidate.symbol.replace(/\.US$/, '')}`;
        const sessions = cache.datasets([candidate.symbol], 'hyperliquid', cutoff);
        const session = sessions.find((item) => item.day === day)
          ?? { symbol: candidate.symbol, day, bars: [] };
        return {
          ...session,
          provider: 'hyperliquid',
          providerSymbol,
          metadata: {
            instrument: hyperliquidInstrument(providerSymbol),
            assetClass: candidate.assetClass ?? candidate.asset_class,
          },
        };
      });
      if (shouldWarm || warmAttempts.length > 0) ready = candidates.length - warmupFailures.length;
      return responseJson({
        ok: true,
        day,
        snapshotDay,
        refreshed,
        ready,
        warmupFailures,
        symbols: candidates.map((candidate) => candidate.symbol),
        candidates,
        datasets: cached,
      }, response);
    }
    const result = await dispatch(`http://127.0.0.1:8787${request.url}`, init);
    response.statusCode = result.status;
    result.headers.forEach((value, key) => response.setHeader(key, value));
    response.end(Buffer.from(await result.arrayBuffer()));
  } catch (error) {
    console.error('[scalp-watch api]', error);
    response.statusCode = 500;
    response.end(JSON.stringify({ ok: false, error: 'api-adapter-failed' }));
  }
});

await new Promise((resolve) => api.listen(8787, '127.0.0.1', resolve));
const vite = await createViteServer({ server: { host: '127.0.0.1', port: 5173 } });
await vite.listen();
vite.printUrls();

let closing = false;
async function shutdown() {
  if (closing) return;
  closing = true;
  await vite.close();
  api.close();
  await close();
  cache.close();
  process.exit(0);
}

process.on('SIGINT', shutdown);
process.on('SIGTERM', shutdown);
