export const MINUTE_MS = 60_000;

export function closedCandleStart(now = Date.now()) {
  return Math.floor(now / MINUTE_MS) * MINUTE_MS - MINUTE_MS;
}

export function mapLimit(items, limit, mapper) {
  let cursor = 0;
  const worker = async () => {
    while (cursor < items.length) {
      const index = cursor;
      cursor += 1;
      await mapper(items[index], index);
    }
  };
  return Promise.all(Array.from({ length: Math.min(limit, items.length) }, worker));
}

export function normalizeCandle(symbol, providerSymbol, candle) {
  return {
    symbol,
    providerSymbol,
    timestamp: Number(candle.t),
    open: Number(candle.o),
    high: Number(candle.h),
    low: Number(candle.l),
    close: Number(candle.c),
    volume: Number(candle.v),
    tradeCount: Number(candle.n),
  };
}

export function hourKey(timestamp) {
  return new Date(timestamp).toISOString().slice(0, 13);
}

export function archivePath(timestamp) {
  const hour = hourKey(timestamp);
  return `${hour.slice(0, 10)}/${hour.slice(11)}.jsonl.gz`;
}

export function selectPilotMarkets(rows, limit = 50, pinnedProviderSymbols = []) {
  const pinned = new Set(pinnedProviderSymbols);
  const sorted = rows
    .filter((row) => Number.isFinite(row.dayNotionalVolume) && row.dayNotionalVolume >= 0)
    .sort((a, b) => b.dayNotionalVolume - a.dayNotionalVolume);
  const selected = sorted.slice(0, limit);
  const selectedSymbols = new Set(selected.map((row) => row.providerSymbol));
  for (const row of sorted) {
    if (pinned.has(row.providerSymbol) && !selectedSymbols.has(row.providerSymbol)) {
      selected.push(row);
      selectedSymbols.add(row.providerSymbol);
    }
  }
  return selected;
}

export function normalizeMicrostructure(symbol, providerSymbol, timestamp, context, levels) {
  const bids = levels?.levels?.[0] ?? [];
  const asks = levels?.levels?.[1] ?? [];
  const bestBid = Number(bids[0]?.px);
  const bestAsk = Number(asks[0]?.px);
  const bestBidSize = Number(bids[0]?.sz);
  const bestAskSize = Number(asks[0]?.sz);
  const mid = Number(context?.midPx) || ((bestBid + bestAsk) / 2);
  const spread = Number.isFinite(bestBid) && Number.isFinite(bestAsk) ? bestAsk - bestBid : null;
  const depth = [...bids.slice(0, 10), ...asks.slice(0, 10)];
  const microPrice = Number.isFinite(bestBid) && Number.isFinite(bestAsk)
    && Number.isFinite(bestBidSize) && Number.isFinite(bestAskSize)
    && bestBidSize + bestAskSize > 0
    ? ((bestBid * bestAskSize) + (bestAsk * bestBidSize)) / (bestBidSize + bestAskSize)
    : mid;
  return {
    symbol,
    providerSymbol,
    timestamp,
    markPx: Number(context?.markPx),
    oraclePx: Number(context?.oraclePx),
    midPx: mid,
    funding: Number(context?.funding),
    openInterest: Number(context?.openInterest),
    spread,
    spreadBps: spread !== null && mid > 0 ? (spread / mid) * 10_000 : null,
    depthQty: depth.reduce((sum, level) => sum + Number(level.sz || 0), 0),
    depthNotional: depth.reduce(
      (sum, level) => sum + Number(level.sz || 0) * Number(level.px || 0),
      0,
    ),
    microPrice,
    microOffsetBps: mid > 0 ? ((microPrice - mid) / mid) * 10_000 : null,
    bestBid: Number.isFinite(bestBid) ? bestBid : null,
    bestAsk: Number.isFinite(bestAsk) ? bestAsk : null,
    book: { bids: bids.slice(0, 10), asks: asks.slice(0, 10) },
  };
}
