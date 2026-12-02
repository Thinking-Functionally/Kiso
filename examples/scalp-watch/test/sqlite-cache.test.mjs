import assert from 'node:assert/strict';
import { mkdtemp, rm } from 'node:fs/promises';
import { join } from 'node:path';
import { tmpdir } from 'node:os';
import { test } from 'node:test';
import { ScalpWatchCache } from '../scripts/sqlite-cache.mjs';

test('SQLite cache upserts bars, groups sessions, and records backtest runs', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'scalp-watch-cache-'));
  const cache = new ScalpWatchCache(join(directory, 'market.sqlite'));
  try {
    const dataset = {
      symbol: 'AAPL.US',
      day: '2026-11-18',
      bars: [{
        time: '2026-11-18T09:30:00-05:00',
        minute: 570,
        open: 270,
        high: 271,
        low: 269,
        close: 270.5,
        volume: 1000,
        tradeCount: 24,
        notional: 270_500,
        spread: 0.01,
        depthQty: 400,
      }],
    };
    cache.upsertDatasets([dataset], 'yahoo');
    cache.upsertDatasets([{ ...dataset, bars: [{ ...dataset.bars[0], close: 270.75 }] }], 'yahoo');
    assert.equal(cache.isFresh('AAPL.US', 'yahoo'), true);
    const stored = cache.datasets(['AAPL.US'], 'yahoo', '2026-11-01');
    assert.equal(stored.length, 1);
    assert.equal(stored[0].bars.length, 1);
    assert.equal(stored[0].bars[0].close, 270.75);
    assert.equal(stored[0].bars[0].tradeCount, 24);
    assert.equal(stored[0].bars[0].minuteRole, 'regular');
    assert.equal(cache.readyDatasetCount(['AAPL.US'], 'yahoo', '2026-11-18'), 1);
    assert.equal(cache.readyDatasetCount(['AAPL.US'], 'yahoo', '2026-11-19'), 0);
    assert.equal(cache.closingCachedBar('AAPL.US', 'yahoo', '2026-11-18').minute, 570);
    cache.upsertDatasets([{
      ...dataset,
      bars: [
        ...dataset.bars,
        { ...dataset.bars[0], minute: 959, close: 269.5 },
        { ...dataset.bars[0], minute: 990, close: 272 },
      ],
    }], 'yahoo');
    const closingBar = cache.closingCachedBar('AAPL.US', 'yahoo', '2026-11-18');
    assert.equal(closingBar.close, 269.5);
    assert.equal(closingBar.minute, 959);
    assert.equal(cache.db.prepare('PRAGMA table_info(market_bars)').all().some((row) => row.name === 'minute_role'), true);
    cache.recordRun(
      { source: 'yahoo', symbols: ['AAPL.US'], options: { volFactor: 1.5 } },
      {
        days: 1,
        signals: 1,
        winRate: 100,
        totalR: 2,
        averageR: 2,
        shadow: { enabled: { parity: true }, parity: { ok: true, checked: 1 } },
      },
    );
    assert.equal(cache.db.prepare('SELECT COUNT(*) AS n FROM backtest_runs').get().n, 1);
    const shadowRuns = cache.shadowResearchRuns();
    assert.equal(shadowRuns.length, 1);
    assert.equal(shadowRuns[0].result.parity.ok, true);
    cache.storeSnapshot({
      symbol: 'AAPL.US',
      source: 'hyperliquid',
      capturedAt: new Date().toISOString(),
      midPx: 270.5,
      spread: 0.02,
      depthQty: 400,
      book: { bids: [], asks: [] },
    });
    assert.equal(cache.db.prepare('SELECT COUNT(*) AS n FROM market_snapshots').get().n, 1);
    assert.equal(cache.snapshotsForSymbols(['AAPL.US'], 'hyperliquid', '2026-11-01').length, 1);
    cache.storeUniverse('2026-11-19', [{
      symbol: 'AAPL.US',
      providerSymbol: 'xyz:AAPL',
      dayNotionalVolume: 35_000_000,
      depthNotional: 100_000,
      spreadBps: 0.6,
      eligible: true,
      rank: 1,
    }]);
    assert.equal(cache.universe('2026-11-19', 20)[0].symbol, 'AAPL.US');
    cache.openPaperTrade({
      day: '2026-11-19',
      symbol: 'AAPL.US',
      side: 'long',
      signalMinute: 570,
      entry: 100,
      stop: 98,
      target: 104,
      quantity: 1,
    });
    cache.openPaperTrade({
      portfolio: 'shadow',
      day: '2026-11-19',
      symbol: 'AAPL.US',
      side: 'long',
      signalMinute: 570,
      entry: 100,
      stop: 97.5,
      target: 106.25,
      quantity: 1,
    });
    const open = cache.openPaperTrades('2026-11-19');
    assert.equal(open.length, 2);
    assert.deepEqual(open.map((trade) => trade.portfolio).sort(), ['baseline', 'shadow']);
    assert.equal(cache.closePaperTrade(open[0].id, { price: 104, minute: 575, reason: 'target' }), true);
    assert.equal(cache.closedPaperTrades('2026-11-19').length, 1);
    assert.equal(cache.paperSummary('2026-11-19').total_r, 2);
    const candidates = cache.candidateUniverse('2026-11-19', {
      assetClass: 'equity-perp',
      marketKind: 'hip3-perp',
    });
    assert.equal(candidates.length, 0);
    assert.equal(cache.candidateUniverse('2026-11-19', { limit: 0 }).length, 0);
  } finally {
    cache.close();
    await rm(directory, { recursive: true, force: true });
  }
});
