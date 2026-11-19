import { createServer as createHttpServer } from 'node:http';
import { get as httpsGet } from 'node:https';
import { buildWorker, loadDevBindings, startMiniflare } from './miniflare.mjs';
import { ScalpWatchCache } from './sqlite-cache.mjs';
import { createServer as createViteServer } from 'vite';
import { resolve } from 'node:path';

await buildWorker();
const bindings = await loadDevBindings();
const { dispatch, close } = await startMiniflare({ bindings });
const cache = new ScalpWatchCache(resolve('.data/scalp-watch.sqlite'));

function marketParts(timestamp, timeZone) {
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

async function downloadYahooHistory(symbol, days) {
  const yahooSymbol = symbol.endsWith('.US') ? symbol.slice(0, -3) : symbol;
  const end = Math.floor(Date.now() / 1000);
  const start = end - Math.min(days, 29) * 86400;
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
      response = await new Promise((resolve, reject) => {
        const request = httpsGet(url, {
          headers: {
            accept: 'application/json',
            'user-agent': 'Mozilla/5.0 scalp-watch/1.0',
          },
        }, (incoming) => {
          const chunks = [];
          incoming.on('data', (chunk) => chunks.push(chunk));
          incoming.on('end', () => resolve({
            status: incoming.statusCode,
            body: Buffer.concat(chunks).toString('utf8'),
          }));
        });
        request.setTimeout(15_000, () => request.destroy(new Error('yahoo-timeout')));
        request.on('error', reject);
      });
      if (response.status === 200) {
        payload = JSON.parse(response.body);
        break;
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
  for (const bar of unique) {
    if (!grouped.has(bar.day)) grouped.set(bar.day, []);
    grouped.get(bar.day).push(bar);
  }
  if (!unique.length) {
    throw new Error(`yahoo-history-unavailable:${unavailableChunks}`);
  }
  return [...grouped].map(([day, bars]) => ({
    symbol,
    day,
    bars: bars.map(({ symbol: ignored, day: ignoredDay, ...bar }) => bar),
  }));
}

function responseJson(value, response) {
  response.statusCode = 200;
  response.setHeader('content-type', 'application/json; charset=utf-8');
  response.end(JSON.stringify(value));
}

async function cachedYahooBacktest(input) {
  const symbols = (input.symbols ?? ['2330.TW', '2317.TW']).map((symbol) => {
    const raw = String(symbol).trim().toUpperCase();
    if (/^\d{4,6}$/.test(raw)) return `${raw}.TW`;
    if (/^[A-Z][A-Z0-9.-]{0,11}$/.test(raw)) return `${raw}.US`;
    return raw;
  });
  const stale = symbols.filter((symbol) => !cache.isFresh(symbol, 'yahoo'));
  if (stale.length) {
    const datasets = (await Promise.all(
      stale.map((symbol) => downloadYahooHistory(symbol, Math.min(input.days ?? 29, 29))),
    )).flat();
    cache.upsertDatasets(datasets, 'yahoo');
  }
  const cutoff = new Date(Date.now() - Math.min(input.days ?? 29, 29) * 86400_000).toISOString().slice(0, 10);
  const datasets = cache.datasets(symbols, 'yahoo', cutoff);
  if (!datasets.length) throw new Error('history-empty');
  const result = await dispatch('http://127.0.0.1:8787/api/backtest', {
    method: 'POST',
    headers: { 'content-type': 'application/json' },
    body: JSON.stringify({ ...input, source: 'csv', datasets }),
  });
  const payload = await result.json();
  if (!result.ok || !payload.ok) throw new Error(payload.error || 'backtest-failed');
  cache.recordRun(input, payload);
  return { ...payload, source: 'yahoo', cache: { database: '.data/scalp-watch.sqlite', refreshed: stale.length > 0 } };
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
      if (input.source === 'yahoo') {
        return responseJson(await cachedYahooBacktest(input), response);
      }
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
