import assert from 'node:assert/strict';
import { before, after, test } from 'node:test';
import { buildWorker, startMiniflare } from '../scripts/miniflare.mjs';

let runtime;
const outbound = [];

before(async () => {
  buildWorker();
  runtime = await startMiniflare({
    bindings: {
      NTFY_TOPIC: 'private-test-topic',
      NTFY_TOKEN: 'secret-token',
      TELEGRAM_BOT_TOKEN: 'bot-secret',
      TELEGRAM_CHAT_ID: '1234',
      ADMIN_TOKEN: 'admin-secret',
      FUTU_UPSTREAM_URL: 'https://market.example.test/v1/bars',
      FUTU_UPSTREAM_TOKEN: 'market-secret',
    },
    outboundService: async (request) => {
      outbound.push({ url: request.url, authorization: request.headers.get('authorization'), body: await request.clone().text() });
      if (new URL(request.url).hostname === 'market.example.test') {
        const input = JSON.parse(outbound.at(-1).body);
        const datasets = input.symbols.map((symbol) => ({
          symbol,
          bars: Array.from({ length: 16 }, (_, index) => ({
            time: `2026-01-05T09:${String(index).padStart(2, '0')}:00`,
            minute: 540 + index,
            open: 100,
            high: index === 15 ? 104 : 101,
            low: 99,
            close: index === 15 ? 103 : 100,
            volume: index === 15 ? 500 : 100,
          })),
        }));
        return Response.json({ datasets });
      }
      return new Response('ok', { status: 200 });
    },
  });
});

after(async () => runtime?.close());

test('health proves the worker runs inside Miniflare workerd', async () => {
  const response = await runtime.dispatch('http://x/api/health');
  assert.deepEqual(await response.json(), { ok: true, runtime: 'workerd/miniflare', strategy: 'kiso-js', version: '1.0.0' });
});

test('demo data is synthetic and independent of copied reference fixtures', async () => {
  const response = await runtime.dispatch('http://x/api/demo?seed=7');
  const payload = await response.json();
  assert.equal(payload.source, 'synthetic');
  assert.equal(payload.datasets.length, 3);
  assert.deepEqual(payload.datasets.map((item) => item.symbol), ['NVDA.US', 'TSLA.US', 'AAPL.US']);
  assert.equal(payload.datasets[0].bars.length, 271);
  assert.equal(payload.datasets[0].bars[0].minute, 570);
  assert.equal(payload.datasets[0].bars[0].time, '09:30');
});

test('analyze validates request bodies and still executes Kiso strategy code', async () => {
  const demo = await (await runtime.dispatch('http://x/api/demo?seed=7')).json();
  const response = await runtime.dispatch('http://x/api/analyze', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ bars: demo.datasets[0].bars, options: { symbol: demo.datasets[0].symbol } }),
  });
  const result = await response.json();
  assert.equal(result.ok, true);
  assert.ok(result.latest);
  assert.ok(Array.isArray(result.positions));
});

test('invalid JSON and oversized option values return stable errors', async () => {
  const badJson = await runtime.dispatch('http://x/api/analyze', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: '{',
  });
  assert.deepEqual(await badJson.json(), { ok: false, error: 'invalid-json' });

  const badOptions = await runtime.dispatch('http://x/api/backtest', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ options: { openMins: 0 } }),
  });
  assert.deepEqual(await badOptions.json(), { ok: false, error: 'invalid-open-mins' });
});

test('shadow research modules are independently switchable without changing baseline fields', async () => {
  const response = await runtime.dispatch('http://x/api/backtest', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({
      days: 1,
      source: 'fake',
      symbols: ['NVDA.US'],
      options: {
        shadowResearch: {
          parity: false,
          costs: true,
          referenceOrb: false,
          statistics: false,
          earlyClose: false,
        },
      },
    }),
  });
  const result = await response.json();
  assert.equal(result.ok, true);
  assert.equal(result.source, 'fake');
  assert.equal(result.shadow.enabled.costs, true);
  assert.equal(result.shadow.enabled.parity, false);
  assert.ok(Array.isArray(result.shadow.costs));
  assert.ok(result.shadow.costs.every((run) => Number.isFinite(run.summary.averageR)));
  assert.equal(result.shadow.referenceOrb, undefined);
  assert.equal(result.shadow.statistics, undefined);
  assert.equal(result.shadow.earlyClose, undefined);
  const isolatedResponse = await runtime.dispatch('http://x/api/backtest', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({
      days: 1,
      source: 'fake',
      symbols: ['NVDA.US'],
      options: {
        shadowResearch: {
          parity: false,
          costs: false,
          referenceOrb: false,
          statistics: false,
          earlyClose: false,
        },
      },
    }),
  });
  const isolated = await isolatedResponse.json();
  assert.deepEqual(
    ['days', 'signals', 'wins', 'win-rate', 'total-r', 'average-r'].map((key) => result[key]),
    ['days', 'signals', 'wins', 'win-rate', 'total-r', 'average-r'].map((key) => isolated[key]),
  );
});

test('notification secrets never appear in config and test delivery succeeds', async () => {
  const config = await (await runtime.dispatch('http://x/api/config')).json();
  assert.deepEqual(config.notifyChannels, ['ntfy', 'telegram']);
  assert.equal(JSON.stringify(config).includes('secret-token'), false);
  const denied = await runtime.dispatch('http://x/api/notify', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ channels: ['ntfy'], title: 'Breakout', message: 'Synthetic alert' }),
  });
  assert.equal(denied.status, 401);
  const response = await runtime.dispatch('http://x/api/notify', {
    method: 'POST',
    headers: { 'content-type': 'application/json', authorization: 'Bearer admin-secret' },
    body: JSON.stringify({ channels: ['ntfy'], title: 'Breakout', message: 'Synthetic alert' }),
  });
  assert.equal((await response.json()).ok, true);
  assert.equal(outbound.at(-1).url, 'https://ntfy.sh/');
  assert.equal(outbound.at(-1).authorization, 'Bearer secret-token');
  assert.deepEqual(JSON.parse(outbound.at(-1).body), {
    topic: 'private-test-topic',
    title: 'Breakout',
    message: 'Synthetic alert',
    priority: 3,
  });
});

test('live market symbols are restricted to Taiwan Yahoo symbols', async () => {
  const response = await runtime.dispatch('http://x/api/market', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ provider: 'yahoo', symbols: ['https://169.254.169.254/latest'] }),
  });
  assert.equal(response.status, 422);
  assert.deepEqual(await response.json(), { ok: false, error: 'invalid-symbols' });
});

test('market API accepts US symbols for Yahoo and Futu normalization', async () => {
  const response = await runtime.dispatch('http://x/api/market', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ provider: 'futu', symbols: ['aapl'] }),
  });

  test('config advertises Hyperliquid as an abstracted read-only provider', async () => {
    const config = await (await runtime.dispatch('http://x/api/config')).json();
    assert.ok(config.providers.includes('hyperliquid'));
  });

  test('analyze allows symbol-less options and defaults to the Taiwan session clock', async () => {
    const demo = await (await runtime.dispatch('http://x/api/demo?seed=42')).json();
    const response = await runtime.dispatch('http://x/api/analyze', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ bars: demo.datasets[0].bars, options: {} }),
    });
    assert.equal(response.status, 200);
    assert.equal((await response.json()).ok, true);
  });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).datasets[0].symbol, 'AAPL.US');
  assert.equal(JSON.parse(outbound.at(-1).body).symbols[0], 'AAPL.US');
});

test('the authenticated Futu bridge supplies 1-minute bars without exposing its URL or token', async () => {
  const config = await (await runtime.dispatch('http://x/api/config')).json();
  assert.deepEqual(config.providers, ['yahoo', 'hyperliquid', 'futu', 'fake', 'demo']);
  const response = await runtime.dispatch('http://x/api/market', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ provider: 'futu', symbols: ['2330.TW'] }),
  });
  assert.equal(response.status, 200);
  assert.equal((await response.json()).datasets[0].symbol, '2330.TW');
  assert.equal(outbound.at(-1).authorization, 'Bearer market-secret');
  assert.equal(JSON.stringify(config).includes('market-secret'), false);
});

test('Futu loopback HTTP requires an explicit local-development flag', async () => {
  const local = await startMiniflare({
    bindings: {
      FUTU_UPSTREAM_URL: 'http://127.0.0.1:8799/v1/bars',
      FUTU_UPSTREAM_TOKEN: 'local-secret',
      FUTU_ALLOW_LOCAL_HTTP: 'true',
    },
    outboundService: async () => Response.json({ datasets: [] }),
  });
  const response = await local.dispatch('http://x/api/market', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ provider: 'futu', symbols: ['2330.TW'] }),
  });
  assert.equal((await response.json()).error, 'market-empty');
  await local.close();
});

test('fake scenarios cover breakout, breakdown, failed breakout, and range behavior', async () => {
  const results = {};
  for (const scenario of ['breakout_up', 'breakdown', 'fake_up', 'fake_down', 'range']) {
    const fake = await (await runtime.dispatch(`http://x/api/fake?seed=1&scenario=${scenario}`)).json();
    assert.equal(fake.source, 'fake');
    const dataset = fake.datasets[0];
    const response = await runtime.dispatch('http://x/api/analyze', {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ bars: dataset.bars, options: { symbol: dataset.symbol } }),
    });
    results[scenario] = await response.json();
  }
  assert.equal(results.breakout_up.signals[0].side, 'long');
  assert.notEqual(results.breakout_up.positions[0].reason, 'stop');
  assert.equal(results.breakdown.signals[0].side, 'short');
  assert.notEqual(results.breakdown.positions[0].reason, 'stop');
  assert.equal(results.fake_up.signals[0].side, 'long');
  assert.equal(results.fake_up.positions[0].reason, 'stop');
  assert.equal(results.fake_down.signals[0].side, 'short');
  assert.equal(results.fake_down.positions[0].reason, 'stop');
  assert.deepEqual(results.range.signals, []);
});
