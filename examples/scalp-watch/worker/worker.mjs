import { analyze_json as analyzeJson, backtest_json as backtestJson } from 'scalp-watch-strategy';
import {
  transition_json as monitorTransitionJson,
  apply_results_json as monitorApplyResultsJson,
  completed_bars_json as completedBarsJson,
  summary_json as monitorSummaryJson,
  market_phase_json as marketPhaseJson,
} from 'scalp-watch-monitor';
import {
  normalize_json as normalizeShadowResearchJson,
  research_json as shadowResearchJson,
} from 'scalp-watch-shadow-research';

const MAX_BODY_BYTES = 8 * 1024 * 1024;
const MAX_BARS = 2000;
const MAX_SYMBOLS = 8;
const MAX_MONITOR_SYMBOLS = 128;
const requestWindows = new Map();

const SECURITY_HEADERS = {
  'cache-control': 'no-store',
  'x-content-type-options': 'nosniff',
  'referrer-policy': 'no-referrer',
  'cross-origin-resource-policy': 'same-origin',
  'x-frame-options': 'DENY',
};

const CHANNELS = {
  ntfy: ['NTFY_TOPIC'],
  telegram: ['TELEGRAM_BOT_TOKEN', 'TELEGRAM_CHAT_ID'],
  discord: ['DISCORD_WEBHOOK_URL'],
  slack: ['SLACK_WEBHOOK_URL'],
  line: ['LINE_CHANNEL_ACCESS_TOKEN', 'LINE_TO'],
  pushover: ['PUSHOVER_TOKEN', 'PUSHOVER_USER'],
  webhook: ['WEBHOOK_URL', 'WEBHOOK_ALLOWLIST'],
  email: ['EMAIL_UPSTREAM_URL', 'EMAIL_UPSTREAM_TOKEN', 'EMAIL_TO'],
};

function json(body, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...SECURITY_HEADERS, 'content-type': 'application/json; charset=utf-8' },
  });
}

function fail(error, status = 400) {
  return json({ ok: false, error }, status);
}

function text(value, max = 500) {
  return typeof value === 'string' ? value.slice(0, max) : '';
}

function normalizeSymbol(value) {
  const raw = String(value ?? '').trim().toUpperCase();
  if (!raw) return '';
  if (/^\d{4,6}$/.test(raw)) return `${raw}.TW`;
  if (/^\d{4,6}\.(TW|TWO)$/.test(raw)) return raw;
  if (/^[A-Z][A-Z0-9.-]{0,11}\.US$/.test(raw)) return raw;
  if (/^[A-Z][A-Z0-9.-]{0,11}$/.test(raw)) return `${raw}.US`;
  return '';
}

function yahooSymbol(symbol) {
  return symbol.endsWith('.US') ? symbol.slice(0, -3) : symbol;
}

function marketOpenMinute(symbol) {
  return String(symbol ?? '').endsWith('.US') ? 570 : 540;
}

function allowedOrigin(request, env) {
  const origin = request.headers.get('origin');
  if (!origin) return true;
  const configured = text(env.ALLOWED_ORIGIN, 200);
  return origin === `http://127.0.0.1:5173`
    || origin === 'http://localhost:5173'
    || (configured !== '' && origin === configured);
}

function rateLimit(request) {
  const key = request.headers.get('cf-connecting-ip') || request.headers.get('x-forwarded-for') || 'local';
  const now = Date.now();
  const current = requestWindows.get(key);
  if (!current || now - current.start >= 60_000) {
    requestWindows.set(key, { start: now, count: 1 });
    return true;
  }
  current.count += 1;
  return current.count <= 120;
}

async function bodyJson(request) {
  if (!request.headers.get('content-type')?.toLowerCase().startsWith('application/json')) {
    throw new Error('content-type-must-be-json');
  }
  const length = Number(request.headers.get('content-length') || 0);
  if (length > MAX_BODY_BYTES) throw new Error('payload-too-large');
  const body = await request.text();
  if (new TextEncoder().encode(body).byteLength > MAX_BODY_BYTES) throw new Error('payload-too-large');
  try {
    return JSON.parse(body);
  } catch {
    throw new Error('invalid-json');
  }
}

function validateOptions(options = {}) {
  const openMins = Number(options.openMins ?? options['open-mins'] ?? 15);
  const volume = Number(options.volFactor ?? options['vol-factor'] ?? 1.5);
  const target = Number(options.targetR ?? options['target-r'] ?? 2);
  const stop = Number(options.stopR ?? options['stop-r'] ?? 1);
  const stopMode = options.stopMode ?? options['stop-mode'] ?? 'range';
  const maxSignalAge = Number(options.maxSignalAge ?? options['max-signal-age'] ?? 5);
  if (!Number.isInteger(openMins) || openMins < 1 || openMins > 60) throw new Error('invalid-open-mins');
  if (!Number.isFinite(volume) || volume < 0.1 || volume > 20) throw new Error('invalid-volume-factor');
  if (!Number.isFinite(target) || target < 0.1 || target > 20) throw new Error('invalid-target-r');
  if (!Number.isFinite(stop) || stop < 0.1 || stop > 20) throw new Error('invalid-stop-r');
  if (!['range', 'mid'].includes(stopMode)) throw new Error('invalid-stop-mode');
  if (!Number.isInteger(maxSignalAge) || maxSignalAge < 0 || maxSignalAge > 1440) {
    throw new Error('invalid-max-signal-age');
  }
  return {
    symbol: text(options.symbol, 20),
    marketOpen: marketOpenMinute(options.symbol),
    openMins,
    volFactor: volume,
    stopMode,
    stopR: stop,
    targetR: target,
    everyBar: options.everyBar === true || options['every-bar'] === true,
    maxSignalAge,
    shadowResearch: JSON.parse(normalizeShadowResearchJson(JSON.stringify(options))),
  };
}

function toStrategyOptions(options) {
  return {
    symbol: options.symbol,
    'market-open': options.marketOpen,
    'open-mins': options.openMins,
    'vol-factor': options.volFactor,
    'stop-mode': options.stopMode,
    'stop-r': options.stopR,
    'target-r': options.targetR,
    'every-bar': options.everyBar,
    'max-signal-age': options.maxSignalAge,
  };
}

function validBars(bars) {
  if (!Array.isArray(bars) || bars.length === 0 || bars.length > MAX_BARS) return false;
  return bars.every((bar) => {
    if (!bar || typeof bar !== 'object') return false;
    const minute = Number(bar.minute);
    const open = Number(bar.open);
    const high = Number(bar.high);
    const low = Number(bar.low);
    const close = Number(bar.close);
    const volume = Number(bar.volume);
    return Number.isInteger(minute)
      && [open, high, low, close, volume].every(Number.isFinite)
      && high >= low
      && close >= low
      && close <= high
      && volume >= 0
      && text(bar.time, 64) !== '';
  });
}

function random(seed) {
  let state = seed >>> 0;
  return () => {
    state = (1664525 * state + 1013904223) >>> 0;
    return state / 0x100000000;
  };
}

function symbolSeed(symbol, seed) {
  let hash = seed >>> 0;
  for (const char of symbol) hash = ((hash << 5) - hash + char.charCodeAt(0)) >>> 0;
  return hash;
}

export function syntheticDay(symbol, seed = 1, options = {}) {
  const rng = random(symbolSeed(symbol, seed));
  const center = 80 + (symbolSeed(symbol, 1) % 720);
  const band = center * (0.005 + rng() * 0.006);
  const scenario = options.scenario || (seed % 3 === 0 ? 'breakdown' : 'breakout_up');
  const direction = ['breakdown', 'fake_down'].includes(scenario) ? -1 : 1;
  const breakoutAt = 18 + Math.floor(rng() * 42);
  const openMins = options.openMins ?? 15;
  const marketOpen = symbol.endsWith('.US') ? 570 : 540;
  const bars = [];
  let close = center;

  for (let index = 0; index < 271; index += 1) {
    const minute = marketOpen + index;
    const open = close;
    let target = center + band * 0.65 * Math.sin(index / 5 + seed);
    if (scenario !== 'range' && index >= breakoutAt) {
      const elapsed = index - breakoutAt;
      if (scenario.startsWith('fake') && elapsed >= 7) {
        target -= direction * band * Math.min(0.28 * (elapsed - 6), 4);
      } else {
        target += direction * band * Math.min(0.02 * (elapsed + 2), 4);
      }
    }
    close += 0.32 * (target - close) + (rng() - 0.5) * band * 0.24;
    if (index < openMins) close = Math.max(center - band, Math.min(center + band, close));
    if (scenario === 'range' && index >= openMins) {
      close = center + band * 0.3 * Math.sin(index / 4 + seed);
    }
    if (index === breakoutAt && scenario !== 'range') close = center + direction * band * 1.25;
    if (['breakout_up', 'breakdown'].includes(scenario) && index > breakoutAt) {
      close = direction > 0
        ? Math.max(close, center + band * 1.1)
        : Math.min(close, center - band * 1.1);
    }
    const wick = band * (0.06 + rng() * 0.16);
    const volumeBase = 500 + rng() * 700;
    let volume = volumeBase * (0.75 + 1.5 * (1 - index / 270) ** 7 + 0.8 * (index / 270) ** 8);
    if (index === breakoutAt && scenario !== 'range') volume *= 4.5 + rng() * 1.5;
    bars.push({
      time: `${String(Math.floor(minute / 60)).padStart(2, '0')}:${String(minute % 60).padStart(2, '0')}`,
      minute,
      open: Number(open.toFixed(2)),
      high: Number((Math.max(open, close) + wick).toFixed(2)),
      low: Number((Math.min(open, close) - wick).toFixed(2)),
      close: Number(close.toFixed(2)),
      volume: Math.round(volume),
    });
  }
  return bars;
}

function syntheticDataset(seed = 42, symbols = ['NVDA.US', 'TSLA.US', 'AAPL.US'], options = {}) {
  return symbols.map((symbol) => {
    const bars = syntheticDay(symbol, seed, options);
    return {
      symbol,
      day: 'synthetic-session',
      prevClose: bars[0].close * (0.995 + (symbolSeed(symbol, seed) % 11) / 1000),
      scenario: options.scenario ?? null,
      bars,
    };
  });
}

async function analyze(input) {
  if (!validBars(input.bars)) throw new Error('invalid-bars');
  const options = validateOptions(input.options);
  return JSON.parse(analyzeJson(JSON.stringify({ bars: input.bars, options: toStrategyOptions(options) })));
}

function signalNotification(position) {
  const signal = position.signal;
  const long = signal.side === 'long';
  const volumeRatio = Number(signal.volRatio ?? signal['vol-ratio'] ?? 0);
  const title = `${signal.symbol} ${long ? '多頭突破' : '空頭跌破'} ${signal.price.toFixed(2)}`;
  const stopPct = ((signal.stop - signal.price) / signal.price) * 100;
  const targetPct = ((signal.target - signal.price) / signal.price) * 100;
  const message = [
    `${long ? '做多' : '做空'} ${signal.price.toFixed(2)}（${signal.time}）`,
    `停損 ${signal.stop.toFixed(2)}（${stopPct >= 0 ? '+' : ''}${stopPct.toFixed(1)}%）`,
    `目標 ${signal.target.toFixed(2)}（${Math.abs((signal.target - signal.price) / signal.risk).toFixed(0)}R，${targetPct >= 0 ? '+' : ''}${targetPct.toFixed(1)}%）`,
    `ORH ${signal.orh.toFixed(2)} / ORL ${signal.orl.toFixed(2)} ｜ VWAP ${signal.vwap.toFixed(2)} ｜ 量 ${volumeRatio.toFixed(1)}x`,
  ].join('\n');
  return {
    title,
    message,
    tags: long ? ['red_circle', 'chart_with_upwards_trend'] : ['green_circle', 'chart_with_downwards_trend'],
    priority: 4,
    click: signal.symbol.endsWith('.US')
      ? `https://finance.yahoo.com/quote/${yahooSymbol(signal.symbol)}/chart/`
      : `https://tw.stock.yahoo.com/quote/${signal.symbol}/technical-analysis`,
  };
}

function monitorTick(input) {
  const options = validateOptions(input.options);
  const nowMinute = Number(input.nowMinute);
  if (!Number.isInteger(nowMinute) || nowMinute < 0 || nowMinute > 1439) throw new Error('invalid-now-minute');
  if (!Array.isArray(input.datasets) || input.datasets.length > MAX_MONITOR_SYMBOLS) throw new Error('invalid-datasets');
  const analyses = input.datasets.map((dataset) => {
    if (!validBars(dataset.bars)) throw new Error('invalid-bars');
    const done = JSON.parse(completedBarsJson(JSON.stringify({ bars: dataset.bars, 'now-minute': nowMinute })));
    return JSON.parse(analyzeJson(JSON.stringify({
      bars: done,
      options: toStrategyOptions({ ...options, symbol: text(dataset.symbol, 20), marketOpen: marketOpenMinute(dataset.symbol) }),
    })));
  });
  const transition = JSON.parse(monitorTransitionJson(JSON.stringify({
    state: input.state ?? {},
    day: text(input.day, 32),
    analyses,
    channels: Array.isArray(input.channels) ? input.channels.slice(0, Object.keys(CHANNELS).length) : [],
    'now-minute': nowMinute,
    'max-signal-age': options.maxSignalAge,
  })));
  transition.notifications = transition.notifications.map((item) => ({
    ...item,
    payload: signalNotification(item.position),
  }));
  const date = new Date(`${text(input.day, 32)}T00:00:00Z`);
  const weekend = date.getUTCDay() === 0 || date.getUTCDay() === 6;
  const phaseResult = JSON.parse(marketPhaseJson(JSON.stringify({
    'now-minute': nowMinute,
    'market-open': options.marketOpen,
    'market-close': input.datasets.some((dataset) => dataset.symbol.endsWith('.US')) ? 960 : 810,
    weekend,
    got: analyses.some((analysis) => analysis.latest),
  })));
  return {
    ...transition,
    analyses,
    phase: phaseResult.phase,
    shouldSummary: phaseResult.phase === 'closed'
      && analyses.some((analysis) => analysis.latest)
      && !transition.state.summarized,
  };
}

function currentMarketMinute(timestamp, timezone) {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: timezone,
    hour: '2-digit',
    minute: '2-digit',
    hourCycle: 'h23',
  }).formatToParts(new Date(timestamp));
  const hour = Number(parts.find((part) => part.type === 'hour')?.value);
  const minute = Number(parts.find((part) => part.type === 'minute')?.value);
  return hour * 60 + minute;
}

function currentMarketDate(timestamp, timezone) {
  const parts = new Intl.DateTimeFormat('en-CA', {
    timeZone: timezone,
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).formatToParts(new Date(timestamp));
  const value = (type) => parts.find((part) => part.type === type)?.value;
  return `${value('year')}-${value('month')}-${value('day')}`;
}

async function yahooChart(symbol, query) {
  const url = `https://query1.finance.yahoo.com/v8/finance/chart/${encodeURIComponent(yahooSymbol(symbol))}?${query}&interval=1m&includePrePost=false`;
  let payload;
  let response;
  for (let attempt = 0; attempt < 3; attempt += 1) {
    response = await fetch(url, {
      headers: { accept: 'application/json', 'user-agent': 'scalp-watch/1.0' },
      signal: AbortSignal.timeout(10_000),
    });
    if (response.ok) {
      payload = await response.json();
      break;
    }
    if (attempt < 2) await new Promise((resolve) => setTimeout(resolve, 250 * (attempt + 1)));
  }
  if (!response?.ok || !payload) throw new Error('market-unavailable');
  const result = payload?.chart?.result?.[0];
  const quote = result?.indicators?.quote?.[0];
  const timezone = result?.meta?.exchangeTimezoneName || (symbol.endsWith('.US') ? 'America/New_York' : 'Asia/Taipei');
  if (!result?.timestamp?.length || !quote) return [];
  return result.timestamp.map((timestamp, index) => ({
    time: new Date(timestamp * 1000).toISOString(),
    day: currentMarketDate(timestamp * 1000, timezone),
    minute: currentMarketMinute(timestamp * 1000, timezone),
    open: quote.open[index],
    high: quote.high[index],
    low: quote.low[index],
    close: quote.close[index],
    volume: quote.volume[index],
  })).filter((bar) => [bar.open, bar.high, bar.low, bar.close, bar.volume].every(Number.isFinite));
}

async function fetchYahoo(symbol) {
  const rows = await yahooChart(symbol, 'range=2d');
  if (!rows.length) throw new Error('market-empty');
  const latestDay = rows.at(-1).day;
  const prevClose = rows.filter((bar) => bar.day < latestDay).at(-1)?.close ?? null;
  const bars = rows.filter((bar) => bar.day === latestDay).map(({ day, ...bar }) => bar);
  if (!bars.length) throw new Error('market-empty');
  return { symbol, day: latestDay, prevClose, delayed: true, bars };
}

async function fetchYahooBacktest(symbol, days) {
  const end = Math.floor(Date.now() / 1000);
  const start = end - Math.min(days, 29) * 86400;
  const rows = [];
  for (let period = start; period < end; period += 7 * 86400) {
    const next = Math.min(period + 7 * 86400, end);
    rows.push(...await yahooChart(symbol, `period1=${period}&period2=${next}`));
  }
  const unique = [...new Map(rows.map((bar) => [`${bar.day}:${bar.minute}`, bar])).values()]
    .sort((a, b) => a.day.localeCompare(b.day) || a.minute - b.minute);
  const byDay = unique.reduce((out, bar) => {
    (out[bar.day] ??= []).push(bar);
    return out;
  }, {});
  return Object.entries(byDay).map(([day, bars]) => ({
    symbol,
    day,
    bars: bars.map(({ day: ignored, ...bar }) => bar),
  }));
}

function configuredChannels(env) {
  return Object.entries(CHANNELS)
    .filter(([, required]) => required.every((key) => text(env[key], 4096) !== ''))
    .map(([name]) => name);
}

async function fetchFutu(symbols, env) {
  const upstream = text(env.FUTU_UPSTREAM_URL, 4096);
  if (!upstream) throw new Error('futu-upstream-not-configured');
  let url;
  try {
    url = new URL(upstream);
  } catch {
    throw new Error('futu-upstream-not-allowed');
  }
  const localFutuHttp = env.FUTU_ALLOW_LOCAL_HTTP === 'true'
    && url.protocol === 'http:'
    && ['127.0.0.1', 'localhost', '[::1]'].includes(url.hostname);
  if ((!localFutuHttp && url.protocol !== 'https:') || url.username || url.password) {
    throw new Error('futu-upstream-not-allowed');
  }
  let response;
  try {
    response = await fetch(url, {
      method: 'POST',
      redirect: 'manual',
      headers: {
        authorization: `Bearer ${text(env.FUTU_UPSTREAM_TOKEN, 4096)}`,
        'content-type': 'application/json',
      },
      body: JSON.stringify({ symbols }),
    });
  } catch {
    throw new Error('market-unavailable');
  }
  if (!response.ok || response.status >= 300) throw new Error('market-unavailable');
  const payload = await response.json();
  if (!Array.isArray(payload.datasets)
    || payload.datasets.length === 0
    || payload.datasets.length > MAX_SYMBOLS
    || !payload.datasets.every((dataset) => validBars(dataset.bars))) {
    throw new Error('market-empty');
  }
  return payload.datasets.map((dataset, index) => ({
    ...dataset,
    symbol: text(dataset.symbol, 20) || symbols[index],
  }));
}

function requireUrl(value, acceptedHosts) {
  let url;
  try {
    url = new URL(value);
  } catch {
    throw new Error('notify-not-configured');
  }
  if (url.protocol !== 'https:' || !acceptedHosts.includes(url.hostname)) throw new Error('notify-url-not-allowed');
  return url;
}

async function notifierFetch(url, init) {
  const controller = new AbortController();
  const timeout = setTimeout(() => controller.abort(), 10_000);
  try {
    return await fetch(url, { ...init, redirect: 'manual', signal: controller.signal });
  } finally {
    clearTimeout(timeout);
  }
}

function withClick(title, message, click) {
  return `${title}\n${message}${click ? `\n${click}` : ''}`;
}

function safeNotifierError(error, env) {
  let value = error instanceof Error ? error.message : String(error);
  for (const [key, secret] of Object.entries(env)) {
    if (typeof secret === 'string' && secret.length >= 4
      && /(TOKEN|PASSWORD|SECRET|URL|WEBHOOK|KEY|USER)/.test(key)) {
      value = value.replaceAll(secret, '***');
    }
  }
  if (value.includes('Timeout') || value.includes('timed out')) return 'notify-timeout';
  return 'notify-upstream-failed';
}

async function deliver(channel, payload, env) {
  const title = text(payload.title, 120);
  const message = text(payload.message, 1200);
  let response;
  if (channel === 'telegram') {
    const token = env.TELEGRAM_BOT_TOKEN;
    response = await notifierFetch(`https://api.telegram.org/bot${token}/sendMessage`, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({
        chat_id: env.TELEGRAM_CHAT_ID,
        text: withClick(title, message, payload.click),
        disable_web_page_preview: true,
        disable_notification: Number(payload.priority ?? 3) <= 2,
      }),
    });
  } else if (channel === 'ntfy') {
    const token = text(env.NTFY_TOKEN, 4096);
    const server = text(env.NTFY_SERVER, 4096) || 'https://ntfy.sh';
    const serverUrl = requireUrl(server, [new URL(server).hostname]);
    response = await notifierFetch(`${serverUrl.toString().replace(/\/$/, '')}/`, {
      method: 'POST',
      headers: { 'content-type': 'application/json', ...(token ? { authorization: `Bearer ${token}` } : {}) },
      body: JSON.stringify({
        topic: env.NTFY_TOPIC,
        title,
        message,
        priority: payload.priority ?? 3,
        ...(payload.tags?.length ? { tags: payload.tags } : {}),
        ...(payload.click ? { click: payload.click } : {}),
      }),
    });
  } else if (channel === 'discord') {
    const url = requireUrl(env.DISCORD_WEBHOOK_URL, ['discord.com', 'discordapp.com']);
    const color = payload.tags?.includes('red_circle') ? 0xE74C3C
      : payload.tags?.includes('green_circle') ? 0x2ECC71
        : 0x3498DB;
    response = await notifierFetch(url, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ embeds: [{ title, description: message, color, ...(payload.click ? { url: payload.click } : {}) }] }),
    });
  } else if (channel === 'slack') {
    const url = requireUrl(env.SLACK_WEBHOOK_URL, ['hooks.slack.com']);
    response = await notifierFetch(url, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({ text: `*${title}*\n${message}${payload.click ? `\n<${payload.click}|Open chart>` : ''}` }),
    });
  } else if (channel === 'line') {
    response = await notifierFetch('https://api.line.me/v2/bot/message/push', {
      method: 'POST',
      headers: { authorization: `Bearer ${env.LINE_CHANNEL_ACCESS_TOKEN}`, 'content-type': 'application/json' },
      body: JSON.stringify({ to: env.LINE_TO, messages: [{ type: 'text', text: withClick(title, message, payload.click).slice(0, 5000) }] }),
    });
  } else if (channel === 'pushover') {
    const priority = Number(payload.priority ?? 3) >= 4 ? 1 : Number(payload.priority ?? 3) <= 2 ? -1 : 0;
    response = await notifierFetch('https://api.pushover.net/1/messages.json', {
      method: 'POST',
      headers: { 'content-type': 'application/x-www-form-urlencoded' },
      body: new URLSearchParams({
        token: env.PUSHOVER_TOKEN,
        user: env.PUSHOVER_USER,
        title,
        message,
        priority: String(priority),
        ...(payload.click ? { url: payload.click, url_title: 'Open chart' } : {}),
      }),
    });
  } else if (channel === 'webhook') {
    const allowed = text(env.WEBHOOK_ALLOWLIST, 8192).split(',').map((item) => item.trim()).filter(Boolean);
    const target = new URL(env.WEBHOOK_URL);
    if (target.protocol !== 'https:' || !allowed.includes(target.origin)) throw new Error('notify-url-not-allowed');
    response = await notifierFetch(target, {
      method: 'POST',
      headers: { 'content-type': 'application/json' },
      body: JSON.stringify({
        title,
        message,
        tags: payload.tags || [],
        priority: payload.priority ?? 3,
        click: payload.click ?? null,
        sent_at: new Date().toISOString(),
      }),
    });
  } else if (channel === 'email') {
    let upstream;
    try {
      upstream = new URL(env.EMAIL_UPSTREAM_URL);
    } catch {
      throw new Error('notify-url-not-allowed');
    }
    if (upstream.protocol !== 'https:' || upstream.username || upstream.password) {
      throw new Error('notify-url-not-allowed');
    }
    response = await notifierFetch(upstream, {
      method: 'POST',
      headers: {
        authorization: `Bearer ${env.EMAIL_UPSTREAM_TOKEN}`,
        'content-type': 'application/json',
      },
      body: JSON.stringify({ to: env.EMAIL_TO, title, message, click: payload.click ?? null }),
    });
  } else {
    throw new Error('unsupported-channel');
  }
  if (!response.ok) throw new Error('notify-upstream-failed');
}

async function deliverWithRetry(channel, payload, env) {
  let lastError;
  for (let attempt = 0; attempt < 3; attempt += 1) {
    try {
      await deliver(channel, payload, env);
      return;
    } catch (error) {
      lastError = error;
      if (!(error instanceof Error) || error.message !== 'notify-upstream-failed') throw error;
      if (attempt < 2) await new Promise((resolve) => setTimeout(resolve, 100 * (attempt + 1)));
    }
  }
  throw lastError;
}

async function notify(input, env) {
  const channels = Array.isArray(input.channels)
    ? [...new Set(input.channels)].filter((channel) => Object.hasOwn(CHANNELS, channel))
    : configuredChannels(env);
  if (!channels.length) throw new Error('notify-not-configured');
  const results = [];
  for (const channel of channels) {
    const required = CHANNELS[channel];
    if (!required.every((key) => text(env[key], 4096) !== '')) {
      results.push({ channel, ok: false, error: 'not-configured' });
      continue;
    }
    try {
      await deliverWithRetry(channel, input, env);
      results.push({ channel, ok: true });
    } catch (error) {
      const code = error instanceof Error ? error.message : 'notify-failed';
      results.push({
        channel,
        ok: false,
        error: code === 'notify-url-not-allowed' || code === 'notify-not-configured'
          ? code
          : safeNotifierError(error, env),
      });
    }
  }
  return { ok: results.every((result) => result.ok), results };
}

async function handle(request, env) {
  const url = new URL(request.url);
  if (!allowedOrigin(request, env)) return fail('origin-not-allowed', 403);
  if (!rateLimit(request)) return fail('rate-limit-exceeded', 429);

  if (url.pathname === '/api/health' && request.method === 'GET') {
    return json({ ok: true, runtime: 'workerd/miniflare', strategy: 'kiso-js', version: '1.0.0' });
  }
  if (url.pathname === '/api/config' && request.method === 'GET') {
    const providers = ['yahoo', 'hyperliquid', 'futu', 'fake', 'demo'];
    return json({ ok: true, providers, notifyChannels: configuredChannels(env), email: { available: configuredChannels(env).includes('email') } });
  }
  if (url.pathname === '/api/demo' && request.method === 'GET') {
    const seed = Math.max(1, Math.min(2_000_000_000, Number(url.searchParams.get('seed')) || 42));
    return json({ ok: true, source: 'synthetic', datasets: syntheticDataset(seed) });
  }
  if (url.pathname === '/api/fake' && request.method === 'GET') {
    const seed = Math.max(1, Math.min(2_000_000_000, Number(url.searchParams.get('seed')) || 7));
    const scenarios = ['breakout_up', 'breakdown', 'fake_up', 'fake_down', 'range'];
    const requested = url.searchParams.get('scenario');
    if (requested && !scenarios.includes(requested)) return fail('invalid-scenario', 422);
    const datasets = scenarios.slice(0, 3).map((scenario, index) => {
      const chosen = requested || scenario;
      return syntheticDataset(seed + index, ['NVDA.US', 'TSLA.US', 'AAPL.US'].slice(index, index + 1), { scenario: chosen })[0];
    });
    return json({ ok: true, source: 'fake', datasets });
  }
  if (url.pathname === '/api/analyze' && request.method === 'POST') {
    return json(await analyze(await bodyJson(request)));
  }
  if (url.pathname === '/api/monitor/tick' && request.method === 'POST') {
    return json({ ok: true, ...monitorTick(await bodyJson(request)) });
  }
  if (url.pathname === '/api/monitor/ack' && request.method === 'POST') {
    const input = await bodyJson(request);
    return json({ ok: true, state: JSON.parse(monitorApplyResultsJson(JSON.stringify(input))) });
  }
  if (url.pathname === '/api/monitor/summary' && request.method === 'POST') {
    const input = await bodyJson(request);
    return json({ ok: true, summary: JSON.parse(monitorSummaryJson(JSON.stringify(input.analyses ?? []))) });
  }
  if (url.pathname === '/api/backtest' && request.method === 'POST') {
    const input = await bodyJson(request);
    const options = validateOptions(input.options);
    const days = Number.isInteger(input.days) ? Math.max(1, Math.min(60, input.days)) : 20;
    const symbols = Array.isArray(input.symbols) && input.symbols.length
      ? input.symbols.slice(0, MAX_SYMBOLS).map(normalizeSymbol).filter(Boolean)
      : ['NVDA.US', 'TSLA.US', 'AAPL.US'];
    if (!symbols.length) return fail('invalid-symbols', 422);
    const source = input.source || 'fake';
    let dataset;
    if (source === 'yahoo') {
      dataset = (await Promise.all(symbols.map((symbol) => fetchYahooBacktest(symbol, Math.min(days, 29))))).flat();
    } else if (source === 'csv') {
      if (!Array.isArray(input.datasets) || input.datasets.length > 500) return fail('invalid-datasets', 422);
      if (!input.datasets.every((item) => validBars(item.bars) && typeof item.symbol === 'string')) return fail('invalid-bars', 422);
      dataset = input.datasets;
    } else if (source === 'fake') {
      dataset = Array.from({ length: days }, (_, day) => syntheticDataset(day + 101, symbols, options)).flat();
    } else if (source === 'hyperliquid') {
      return fail('hyperliquid-adapter-required', 503);
    } else {
      return fail('provider-not-supported', 422);
    }
    const result = JSON.parse(backtestJson(JSON.stringify({ options: toStrategyOptions(options), days: dataset })));
    const shadow = JSON.parse(shadowResearchJson(JSON.stringify({
      datasets: dataset,
      baseline: result,
      options: { shadowResearch: options.shadowResearch },
    })));
    return json({ ...result, source, requestedDays: input.days ?? days, shadow });
  }
  if (url.pathname === '/api/market' && request.method === 'POST') {
    const input = await bodyJson(request);
    if (!['yahoo', 'futu'].includes(input.provider)) return fail('provider-not-supported', 422);
    if (!Array.isArray(input.symbols) || input.symbols.length === 0 || input.symbols.length > MAX_SYMBOLS) return fail('invalid-symbols', 422);
    const symbols = input.symbols.map(normalizeSymbol);
    if (!symbols.every(Boolean)) return fail('invalid-symbols', 422);
    if (input.provider === 'futu') {
      return json({ ok: true, source: 'futu', delayed: false, datasets: await fetchFutu(symbols, env) });
    }
    const datasets = [];
    for (const symbol of symbols) datasets.push(await fetchYahoo(symbol));
    return json({ ok: true, source: 'yahoo', delayed: true, delayMinutes: 20, datasets });
  }
  if (url.pathname === '/api/history/yahoo' && request.method === 'POST') {
    const input = await bodyJson(request);
    const days = Math.max(1, Math.min(29, Number(input.days) || 29));
    const symbols = Array.isArray(input.symbols) ? input.symbols.map(normalizeSymbol) : [];
    if (!symbols.length || !symbols.every(Boolean) || symbols.length > MAX_SYMBOLS) {
      return fail('invalid-symbols', 422);
    }
    const datasets = (await Promise.all(
      symbols.map((symbol) => fetchYahooBacktest(symbol, days)),
    )).flat();
    return json({ ok: true, source: 'yahoo', datasets });
  }
  if (url.pathname === '/api/notify' && request.method === 'POST') {
    if (env.ADMIN_TOKEN && request.headers.get('authorization') !== `Bearer ${env.ADMIN_TOKEN}`) {
      return fail('admin-auth-required', 401);
    }
    const input = await bodyJson(request);
    return json(await notify(input, env));
  }
  return fail('not-found', 404);
}

export default {
  async fetch(request, env) {
    try {
      if (request.method === 'OPTIONS') return fail('method-not-allowed', 405);
      return await handle(request, env);
    } catch (error) {
      const message = error instanceof Error ? error.message : 'worker-error';
      const known = new Set([
        'content-type-must-be-json',
        'payload-too-large',
        'invalid-json',
        'invalid-bars',
        'invalid-open-mins',
        'invalid-volume-factor',
        'invalid-target-r',
        'invalid-stop-mode',
        'invalid-max-signal-age',
        'invalid-now-minute',
        'invalid-datasets',
        'market-unavailable',
        'market-empty',
        'futu-upstream-not-configured',
        'futu-upstream-not-allowed',
        'notify-not-configured',
        'notify-url-not-allowed',
        'unsupported-channel',
      ]);
      return fail(known.has(message) ? message : 'worker-error', message === 'payload-too-large' ? 413 : 400);
    }
  },
};
