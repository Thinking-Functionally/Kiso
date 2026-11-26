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

export function selectPilotMarkets(rows, limit = 50) {
  return rows
    .filter((row) => Number.isFinite(row.dayNotionalVolume) && row.dayNotionalVolume >= 0)
    .sort((a, b) => b.dayNotionalVolume - a.dayNotionalVolume)
    .slice(0, limit);
}
