import assert from 'node:assert/strict';
import { mkdir, mkdtemp, readFile, rm } from 'node:fs/promises';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { DatabaseSync } from 'node:sqlite';
import { gunzipSync } from 'node:zlib';
import { test } from 'node:test';
import { RawEventStore } from '../scripts/collector-event-store.mjs';
import { HyperliquidStreamCollector } from '../scripts/collector-stream.mjs';
import {
  MINUTE_MS,
  archivePath,
  buildStreamSubscriptions,
  closedCandleStart,
  normalizeCandle,
  normalizeMicrostructure,
  normalizeStreamEvents,
  selectPilotMarkets,
} from '../scripts/collector-core.mjs';

test('collector selects only top-volume markets in deterministic order', () => {
  const rows = [
    { symbol: 'LOW', dayNotionalVolume: 10 },
    { symbol: 'HIGH', dayNotionalVolume: 100 },
    { symbol: 'INVALID', dayNotionalVolume: Number.NaN },
    { symbol: 'MID', dayNotionalVolume: 50 },
  ];
  assert.deepEqual(selectPilotMarkets(rows, 2).map((row) => row.symbol), ['HIGH', 'MID']);
  assert.deepEqual(
    selectPilotMarkets([
      ...rows,
      { symbol: 'PINNED', providerSymbol: 'xyz:XYZ100', dayNotionalVolume: 1 },
    ], 2, ['xyz:XYZ100']).map((row) => row.symbol),
    ['HIGH', 'MID', 'PINNED'],
  );
  assert.equal(selectPilotMarkets([
    ...rows,
    ...['xyz:JP225', 'xyz:NIFTY', 'xyz:DXY', 'xyz:H100', 'xyz:IBOV'].map((providerSymbol) => ({
      symbol: providerSymbol.slice(4),
      providerSymbol,
      dayNotionalVolume: 1,
    })),
  ], 1, ['xyz:JP225', 'xyz:NIFTY', 'xyz:DXY', 'xyz:H100', 'xyz:IBOV']).length, 6);
});

test('collector canonicalizes pinned index microstructure snapshots', () => {
  const snapshot = normalizeMicrostructure(
    'XYZ100.US',
    'xyz:XYZ100',
    1_765_000_060_000,
    { markPx: '100', oraclePx: '99.9', midPx: '100', funding: '0.001', openInterest: '20' },
    { levels: [[{ px: '99.99', sz: '3' }], [{ px: '100.01', sz: '1' }]] },
  );
  assert.ok(Math.abs(snapshot.spread - 0.02) < 1e-9);
  assert.ok(Math.abs(snapshot.depthNotional - 399.98) < 1e-9);
  assert.ok(Math.abs(snapshot.microPrice - 100.005) < 1e-9);
  assert.ok(snapshot.microOffsetBps > 0);
});

test('collector invokes microstructure collection from top-level cycle scope', async () => {
  const source = await readFile(new URL('../scripts/collector.mjs', import.meta.url), 'utf8');
  assert.match(source, /async function collectMicrostructure\(markets\)/);
  const functionStart = source.indexOf('async function collectMicrostructure(markets)');
  const nextFunction = source.indexOf('async function archiveCompletedHours()', functionStart);
  assert.ok(functionStart >= 0 && nextFunction > functionStart);
  assert.match(source.slice(functionStart, nextFunction), /upsertMicrostructure/);
  assert.match(source, /await collectCandles\(markets\);\s+await collectMicrostructure\(markets\);/);
});

test('collector requests the last completed minute', () => {
  const now = 1_765_000_123_456;
  const start = closedCandleStart(now);
  assert.equal(start, Math.floor(now / MINUTE_MS) * MINUTE_MS - MINUTE_MS);
  assert.ok(start < now);
});

test('collector canonicalizes provider candle fields and archive names', () => {
  const candle = normalizeCandle('AAPL.US', 'xyz:AAPL', {
    t: 1_765_000_060_000,
    o: '100',
    h: '101',
    l: '99',
    c: '100.5',
    v: '5',
    n: '3',
  });
  assert.equal(candle.close, 100.5);
  assert.equal(candle.tradeCount, 3);
  assert.match(archivePath(candle.timestamp), /^\d{4}-\d{2}-\d{2}\/\d{2}\.jsonl\.gz$/);
});

test('collector prepares replayable raw stream rows without wallet identities', () => {
  assert.deepEqual(
    buildStreamSubscriptions([{ providerSymbol: 'xyz:AAPL' }]),
    [
      { type: 'l2', c: 'xyz:AAPL' },
      { type: 'trades', coin: 'xyz:AAPL' },
    ],
  );

  const [trade] = normalizeStreamEvents({
    channel: 'trades',
    data: [{
      coin: 'xyz:AAPL',
      side: 'B',
      px: '201.25',
      sz: '4',
      hash: '0xabc',
      time: 1_765_000_123_456,
      tid: 123,
      users: ['0x111', '0x222'],
    }],
  }, 1_765_000_123_500);

  assert.equal(trade.providerSymbol, 'xyz:AAPL');
  assert.equal(trade.eventTime, 1_765_000_123_456);
  assert.equal(trade.eventKey, 'xyz:AAPL:trades:1765000123456:123');
  assert.equal(trade.receivedAt, 1_765_000_123_500);
  assert.deepEqual(trade.payload, {
    coin: 'xyz:AAPL',
    side: 'B',
    px: '201.25',
    sz: '4',
    hash: '0xabc',
    time: 1_765_000_123_456,
    tid: 123,
  });
});

test('collector stream subscribes and forwards sanitized market events', async () => {
  class FakeWebSocket {
    static latest;
    readyState = 0;
    sent = [];

    constructor(url) {
      this.url = url;
      FakeWebSocket.latest = this;
      queueMicrotask(() => {
        this.readyState = 1;
        this.onopen?.({});
      });
    }

    send(payload) {
      this.sent.push(JSON.parse(payload));
    }

    close() {
      this.readyState = 3;
      this.onclose?.({});
    }
  }

  const received = [];
  const collector = new HyperliquidStreamCollector({
    url: 'wss://example.invalid',
    markets: [{ providerSymbol: 'xyz:AAPL' }],
    WebSocketImpl: FakeWebSocket,
    now: () => 1_765_000_123_500,
    onEvents: (events) => received.push(...events),
    reconnect: false,
  });
  collector.start();
  await new Promise((resolve) => queueMicrotask(resolve));

  assert.equal(FakeWebSocket.latest.url, 'wss://example.invalid');
  assert.deepEqual(FakeWebSocket.latest.sent, [
    {
      method: 'subscribe',
      subscription: { type: 'l2', c: 'xyz:AAPL' },
    },
    {
      method: 'subscribe',
      subscription: { type: 'trades', coin: 'xyz:AAPL' },
    },
  ]);

  FakeWebSocket.latest.onmessage({
    data: JSON.stringify({
      channel: 'trades',
      data: [{
        coin: 'xyz:AAPL',
        side: 'A',
        px: '200',
        sz: '1',
        hash: '0xdef',
        time: 1_765_000_123_456,
        tid: 7,
        users: ['0x111', '0x222'],
      }],
    }),
  });

  assert.equal(received.length, 1);
  assert.equal(received[0].payload.users, undefined);
  collector.stop();
});

test('collector persists and archives raw stream events without duplicates', async () => {
  const root = await mkdtemp(join(tmpdir(), 'scalp-collector-events-'));
  const db = new DatabaseSync(join(root, 'collector.sqlite'));
  const archiveDir = join(root, 'raw-events');
  await mkdir(archiveDir, { recursive: true });
  const store = new RawEventStore({ db, archiveDir });
  const event = {
    providerSymbol: 'xyz:AAPL',
    channel: 'trades',
    eventTime: Date.UTC(2026, 0, 1, 9, 30, 1),
    eventKey: 'xyz:AAPL:trades:old:1',
    receivedAt: Date.UTC(2026, 0, 1, 9, 30, 2),
    payload: { coin: 'xyz:AAPL', tid: 1 },
  };

  store.enqueue(event);
  store.enqueue(event);
  store.flush();
  const paths = await store.archiveCompletedHours(Date.UTC(2026, 0, 1, 11));

  assert.equal(paths.length, 1);
  const archived = gunzipSync(await readFile(paths[0])).toString('utf8')
    .trim().split('\n').map((line) => JSON.parse(line));
  assert.equal(archived.length, 1);
  assert.deepEqual(archived[0].payload, event.payload);
  assert.equal(db.prepare('SELECT COUNT(*) AS count FROM stream_events').get().count, 0);
  db.close();
  await rm(root, { recursive: true });
});

test('collector starts second-level capture with periodic flush and hourly archive', async () => {
  const source = await readFile(new URL('../scripts/collector.mjs', import.meta.url), 'utf8');
  assert.match(source, /new HyperliquidStreamCollector/);
  assert.match(source, /streamCollector\.start\(\)/);
  assert.match(source, /setInterval\([^;]+rawEventStore\.flush\(\)/s);
  assert.match(source, /await rawEventStore\.archiveCompletedHours\(\)/);
  assert.match(source, /streamCollector\.stop\(\)/);
});
