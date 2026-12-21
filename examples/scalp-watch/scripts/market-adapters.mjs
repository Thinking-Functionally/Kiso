/**
 * Exchange-neutral market-data domain contract.
 *
 * Adapters are I/O boundaries only. They normalize every venue into these shapes:
 *
 * - Dataset: { provider, symbol, providerSymbol, day, bars, metadata }
 * - Bar: OHLCV plus optional trade count, notional, spread and depth
 * - Snapshot: mark/oracle/mid/funding/open-interest plus point-in-time book metrics
 *
 * Strategy, UI and SQLite must depend on this contract rather than Yahoo/Futu/
 * Hyperliquid field names. A provider may omit optional liquidity fields; consumers
 * must not manufacture historical spread/depth from candles.
 */
const DAY_MS = 86400_000;

export const providerCatalog = Object.freeze({
  yahoo: {
    name: 'yahoo',
    kind: 'history',
    timezone: 'America/New_York',
    marketOpen: 570,
    marketClose: 960,
    preMinutes: 30,
    postMinutes: 30,
    auth: false,
  },
  hyperliquid: {
    name: 'hyperliquid',
    kind: 'perpetual',
    timezone: 'America/New_York',
    marketOpen: 570,
    marketClose: 960,
    preMinutes: 30,
    postMinutes: 30,
    auth: false,
  },
  futu: {
    name: 'futu',
    kind: 'broker',
    timezone: 'Asia/Taipei',
    marketOpen: 540,
    marketClose: 810,
    preMinutes: 30,
    postMinutes: 30,
    auth: true,
  },
});

/**
 * Classify HIP-3 products before ranking liquidity.
 *
 * Raw notional and ORB behavior are not comparable across equity perps,
 * indices, commodities, FX, leveraged ETFs and synthetic/pre-IPO products.
 * Unknown products remain research-only until explicitly classified.
 */
export function hyperliquidAssetClass(asset) {
  const symbol = String(asset?.name ?? asset ?? '').replace(/^xyz:/, '').toUpperCase();
  if (['EUR', 'GBP', 'JPY', 'KRW'].includes(symbol)) return 'fx-perp';
  if (['DXY', 'SP500', 'JP225', 'NIFTY', 'XYZ100', 'IBOV', 'KR200', 'H100', 'USA100', 'USA500'].includes(symbol)) return 'index-perp';
  if (['CL', 'GOLD', 'SILVER', 'COPPER', 'PALLADIUM', 'PLATINUM', 'ALUMINIUM', 'BRENTOIL', 'OIL', 'NATGAS', 'TTF', 'WHEAT', 'CORN', 'URANIUM'].includes(symbol)) return 'commodity-perp';
  if (['SPCX', 'SPACE', 'OPENAI', 'ANTHROPIC', 'UNITREE', 'ZHIPU', 'GIGADEV', 'MINIMAX', 'OURA', 'SHEIN', 'KIOXIA'].includes(symbol)) return 'synthetic-private';
  if (['MAGS', 'SMH', 'SOXL', 'SKHX', 'SKHY', 'TLT', 'EWJ', 'EWY', 'EWT', 'EWZ', 'XBI', 'XLE', 'URNM', 'MAG7', 'SEMIS'].includes(symbol)) return 'fund-etf-perp';
  return 'equity-perp';
}

export function hyperliquidInstrument(asset) {
  const assetClass = hyperliquidAssetClass(asset);
  const symbol = String(asset?.name ?? asset ?? '').replace(/^xyz:/, '').toUpperCase();
  return {
    assetClass,
    displayName: symbol === 'CL' ? 'WTI crude oil' : symbol,
  };
}

/** Convert one provider row into the canonical OHLCV/liquidity bar shape. */
export function canonicalBar(input) {
  return {
    time: String(input.time),
    minute: Number(input.minute),
    open: Number(input.open),
    high: Number(input.high),
    low: Number(input.low),
    close: Number(input.close),
    volume: Number(input.volume),
    tradeCount: input.tradeCount == null ? null : Number(input.tradeCount),
    notional: input.notional == null ? null : Number(input.notional),
    spread: input.spread == null ? null : Number(input.spread),
    depthQty: input.depthQty == null ? null : Number(input.depthQty),
  };
}

/** Return the inclusive local-minute context window around regular market hours. */
export function tradingContextWindow(provider, includePrePost = true) {
  const config = providerCatalog[provider];
  if (!config) throw new Error(`provider-not-supported:${provider}`);
  return {
    start: config.marketOpen - (includePrePost ? config.preMinutes : 0),
    end: config.marketClose + (includePrePost ? config.postMinutes : 0),
  };
}

/** Group bars into a strategy-ready trading session and retain venue provenance. */
export function canonicalDataset({ provider, symbol, providerSymbol, day, bars, metadata = {} }) {
  return {
    provider,
    symbol,
    providerSymbol: providerSymbol ?? symbol,
    day,
    bars: bars.map(canonicalBar),
    metadata,
  };
}

/** Normalize point-in-time market/book data separately from historical candles. */
export function canonicalSnapshot(input) {
  return {
    symbol: input.symbol,
    source: input.source,
    capturedAt: input.capturedAt ?? new Date().toISOString(),
    markPx: input.markPx ?? null,
    oraclePx: input.oraclePx ?? null,
    midPx: input.midPx ?? null,
    funding: input.funding ?? null,
    openInterest: input.openInterest ?? null,
    dayNotionalVolume: input.dayNotionalVolume ?? null,
    spread: input.spread ?? null,
    spreadBps: input.spreadBps ?? null,
    depthQty: input.depthQty ?? null,
    depthNotional: input.depthNotional ?? null,
    microPrice: input.microPrice ?? null,
    microOffsetBps: input.microOffsetBps ?? null,
    book: input.book ?? null,
  };
}

/** Bound history retrieval to the supported 1–29 day local backtest window. */
export function requestedWindow(days) {
  const end = Date.now();
  return { start: end - Math.min(Math.max(Number(days) || 1, 1), 29) * DAY_MS, end };
}

/**
 * Normalize user-facing Taiwan/US symbols and map them only to known venues.
 *
 * Examples:
 * - Yahoo: AAPL.US -> AAPL
 * - Hyperliquid: AAPL.US -> xyz:AAPL (HIP-3 perpetual, not Apple equity)
 * - Futu: AAPL.US -> US.AAPL, 2330.TW -> TW.2330
 *
 * Arbitrary provider strings/URLs are deliberately rejected.
 */
export function normalizeProviderSymbol(symbol, source) {
  const raw = String(symbol ?? '').trim().toUpperCase();
  const normalized = /^\d{4,6}$/.test(raw)
    ? `${raw}.TW`
    : /^\d{4,6}\.(TW|TWO)$/.test(raw)
      ? raw
      : /^[A-Z][A-Z0-9.-]{0,11}\.US$/.test(raw)
        ? raw
        : /^[A-Z][A-Z0-9.-]{0,11}$/.test(raw)
          ? `${raw}.US`
          : '';
  if (!normalized) return { symbol: '', providerSymbol: '' };
  if (source === 'hyperliquid') {
    return {
      symbol: normalized,
      providerSymbol: normalized.endsWith('.US') ? `xyz:${normalized.slice(0, -3)}` : '',
    };
  }
  if (source === 'yahoo') {
    return {
      symbol: normalized,
      providerSymbol: normalized.endsWith('.US') ? normalized.slice(0, -3) : normalized,
    };
  }
  if (source === 'futu') {
    return {
      symbol: normalized,
      providerSymbol: normalized.endsWith('.US')
        ? `US.${normalized.slice(0, -3)}`
        : `TW.${normalized.split('.')[0]}`,
    };
  }
  return { symbol: normalized, providerSymbol: normalized };
}

/** Convert a UTC timestamp to exchange-local day and minute-of-day. */
export function marketParts(timestamp, timeZone) {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date(timestamp));
  const value = (type) => parts.find((part) => part.type === type)?.value;
  return {
    day: `${value('year')}-${value('month')}-${value('day')}`,
    minute: Number(value('hour')) * 60 + Number(value('minute')),
  };
}

/**
 * Registry for provider I/O capabilities.
 *
 * A future IB adapter can implement the same optional capabilities (`history`,
 * `live`, `snapshot`, `orders`) without changing strategy/UI/cache code. Missing
 * required methods fail at startup rather than producing silent fallbacks.
 */
export function createAdapterRegistry(entries) {
  const adapters = new Map();
  for (const adapter of entries) {
    for (const capability of adapter.capabilities ?? []) {
      if (typeof adapter[capability] !== 'function') {
        throw new Error(`${adapter.name} missing ${capability}`);
      }
    }
    adapters.set(adapter.name, adapter);
  }
  return {
    get(name) {
      const adapter = adapters.get(name);
      if (!adapter) throw new Error(`provider-not-supported:${name}`);
      return adapter;
    },
    list: () => [...adapters.keys()],
  };
}
