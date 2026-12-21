import assert from 'node:assert/strict';
import { test } from 'node:test';
import {
  canonicalBar,
  canonicalDataset,
  canonicalSnapshot,
  createAdapterRegistry,
  hyperliquidAssetClass,
  hyperliquidInstrument,
  normalizeProviderSymbol,
  providerCatalog,
  tradingContextWindow,
} from '../scripts/market-adapters.mjs';

test('canonical market-data schema is exchange-neutral', () => {
  const bar = canonicalBar({
    time: '2026-11-19T14:30:00Z',
    minute: 570,
    open: '100',
    high: '101',
    low: '99',
    close: '100.5',
    volume: '25',
    tradeCount: '8',
  });
  assert.deepEqual(Object.keys(bar), [
    'time', 'minute', 'open', 'high', 'low', 'close', 'volume',
    'tradeCount', 'notional', 'spread', 'depthQty',
  ]);
  assert.equal(bar.tradeCount, 8);
  const dataset = canonicalDataset({
    provider: 'hyperliquid',
    symbol: 'AAPL.US',
    providerSymbol: 'xyz:AAPL',
    day: '2026-11-19',
    bars: [bar],
  });
  assert.equal(dataset.providerSymbol, 'xyz:AAPL');
});

test('adapter registry validates capabilities for future IB integration', () => {
  const registry = createAdapterRegistry([
    { name: 'futu', capabilities: ['history', 'snapshot'], history() {}, snapshot() {} },
    { name: 'hyperliquid', capabilities: ['history', 'snapshot'], history() {}, snapshot() {} },
  ]);
  assert.deepEqual(registry.list(), ['futu', 'hyperliquid']);
  assert.throws(() => registry.get('ib'), /provider-not-supported:ib/);
  assert.throws(
    () => createAdapterRegistry([{ name: 'broken', capabilities: ['history'] }]),
    /missing history/,
  );
});

test('provider catalog keeps exchange-specific session metadata separate', () => {
  assert.equal(providerCatalog.hyperliquid.kind, 'perpetual');
  assert.equal(providerCatalog.hyperliquid.marketOpen, 570);
  assert.deepEqual(tradingContextWindow('hyperliquid', true), { start: 540, end: 990 });
  assert.equal(providerCatalog.futu.timezone, 'Asia/Taipei');
  const snapshot = canonicalSnapshot({ symbol: 'AAPL.US', source: 'hyperliquid', spread: 0.02 });
  assert.equal(snapshot.spread, 0.02);
  assert.equal(canonicalSnapshot({
    symbol: 'AAPL.US',
    source: 'hyperliquid',
    microPrice: 100.02,
    microOffsetBps: 2,
  }).microOffsetBps, 2);
  assert.equal(hyperliquidAssetClass('xyz:AAPL'), 'equity-perp');
  assert.equal(hyperliquidAssetClass('xyz:GOLD'), 'commodity-perp');
  assert.deepEqual(hyperliquidInstrument('xyz:CL'), {
    assetClass: 'commodity-perp',
    displayName: 'WTI crude oil',
  });
  assert.equal(hyperliquidAssetClass('xyz:SP500'), 'index-perp');
  assert.equal(hyperliquidAssetClass('xyz:EUR'), 'fx-perp');
  assert.equal(providerCatalog.hyperliquid.marketOpen, 570);
  assert.equal(providerCatalog.hyperliquid.marketClose, 960);
  assert.deepEqual(normalizeProviderSymbol('AAPL.US', 'hyperliquid'), {
    symbol: 'AAPL.US',
    providerSymbol: 'xyz:AAPL',
  });
  assert.deepEqual(normalizeProviderSymbol('AAPL', 'futu'), {
    symbol: 'AAPL.US',
    providerSymbol: 'US.AAPL',
  });
});
