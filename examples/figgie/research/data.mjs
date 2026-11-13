import { createReadStream } from 'node:fs';
import { readdir, stat } from 'node:fs/promises';
import { createHash } from 'node:crypto';
import { Transform } from 'node:stream';
import { pipeline } from 'node:stream/promises';
import { createGunzip } from 'node:zlib';

export const MINUTE = 60_000;
export const HORIZONS = [
  ['5m', 5], ['10m', 10], ['15m', 15], ['30m', 30],
  ['1h', 60], ['4h', 240], ['24h', 1440], ['7d', 10080],
];
export const BOOK_FEATURES = [
  'imbalance1', 'imbalance5', 'imbalance20', 'micropriceBps',
  'spreadBps', 'logDepthBTC', 'orderCountImbalance20', 'visibleWidthBps',
];

export function bookPoint(row) {
  const d = row.raw?.data;
  if (row.raw?.channel !== 'l2Book' || d?.coin !== 'BTC'
      || !Number.isSafeInteger(d.time) || !Array.isArray(d.levels)
      || d.levels.length !== 2 || d.levels.some(s => s.length !== 20)) {
    throw new Error('Expected BTC l2Book, integer exchange time, and two 20-level sides');
  }
  const sides = d.levels.map((side, sideIndex) => side.map((x, i) => {
    const px = Number(x.px), sz = Number(x.sz);
    if (!(px > 0) || !(sz > 0) || !Number.isFinite(px) || !Number.isFinite(sz)
        || !Number.isInteger(x.n) || x.n <= 0) throw new Error('Invalid price, size, or order count');
    if (i && (sideIndex === 0 ? Number(side[i - 1].px) <= px : Number(side[i - 1].px) >= px)) {
      throw new Error('Book levels must be strictly price sorted');
    }
    return { px, sz, n: x.n };
  }));
  const [b, a] = sides, mid = (b[0].px + a[0].px) / 2;
  if (b[0].px >= a[0].px) throw new Error('Locked or crossed book');
  const imbalance = n => {
    const bid = b.slice(0, n).reduce((s, x) => s + x.sz, 0);
    const ask = a.slice(0, n).reduce((s, x) => s + x.sz, 0);
    return (bid - ask) / (bid + ask);
  };
  const bidSize = b.reduce((s, x) => s + x.sz, 0), askSize = a.reduce((s, x) => s + x.sz, 0);
  const bidN = b.reduce((s, x) => s + x.n, 0), askN = a.reduce((s, x) => s + x.n, 0);
  const micro = (a[0].px * b[0].sz + b[0].px * a[0].sz) / (b[0].sz + a[0].sz);
  return {
    t: d.time, mid,
    book: [
      imbalance(1), imbalance(5), imbalance(20), (micro / mid - 1) * 1e4,
      (a[0].px - b[0].px) / mid * 1e4, Math.log1p(bidSize + askSize),
      (bidN - askN) / (bidN + askN), (a.at(-1).px - b.at(-1).px) / mid * 1e4,
    ],
  };
}

export async function discoverFiles(directory, start, end) {
  const names = await readdir(directory);
  const selected = new Map();
  for (const name of names.sort()) {
    const match = /^(\d{8})\.json(\.gz)?$/.exec(name);
    if (!match || (start && match[1] < start) || (end && match[1] > end)) continue;
    if (!selected.has(match[1]) || !match[2]) selected.set(match[1], name);
  }
  if (!selected.size) throw new Error('No dated JSON/JSON.GZ files in requested range');
  return [...selected.values()];
}

export async function scanFiles(directory, names, { auditAll = false, progress = () => {} } = {}) {
  const points = [], files = [];
  let snapshots = 0, auditedBooks = 0, duplicates = 0, lateSnapshots = 0, maxLateMs = 0;
  let previousTime, pending, firstTime, lastTime;
  let maxGapMs = 0, sampleMaxGapMs = 0;
  const finishMinute = () => {
    if (!pending) return;
    const p = pending.point ?? bookPoint(JSON.parse(pending.line));
    if (!pending.point) auditedBooks++;
    if (points.length) sampleMaxGapMs = Math.max(sampleMaxGapMs, p.t - points.at(-1).t);
    points.push(p);
    pending = undefined;
  };
  for (const [fileIndex, name] of names.entries()) {
    const path = `${directory}/${name}`, hash = createHash('sha256');
    const info = await stat(path);
    let rows = 0, tail = '', fileLate = 0;
    const consume = line => {
      if (!line.trim()) return;
      rows++; snapshots++;
      const match = /"time"\s*:\s*(\d{13})(?=\s*[,}])/.exec(line);
      if (!match) throw new Error(`${name}:${rows}: missing exchange timestamp`);
      const t = Number(match[1]);
      const point = auditAll ? bookPoint(JSON.parse(line)) : undefined;
      if (point) auditedBooks++;
      if (previousTime !== undefined && t < previousTime) {
        lateSnapshots++; fileLate++;
        maxLateMs = Math.max(maxLateMs, previousTime - t);
        return;
      }
      if (firstTime === undefined) firstTime = t;
      lastTime = t;
      if (previousTime !== undefined) maxGapMs = Math.max(maxGapMs, t - previousTime);
      if (t === previousTime) { duplicates++; return; }
      previousTime = t;
      if (pending && Math.floor(pending.t / MINUTE) !== Math.floor(t / MINUTE)) finishMinute();
      pending = { t, line, point };
    };
    const hasher = new Transform({
      transform(chunk, _encoding, callback) { hash.update(chunk); callback(null, chunk); },
    });
    await pipeline(
      createReadStream(path), hasher, ...(name.endsWith('.gz') ? [createGunzip()] : []),
      async source => {
        for await (const chunk of source) {
          tail += chunk.toString('utf8');
          let offset = 0, next;
          while ((next = tail.indexOf('\n', offset)) !== -1) {
            consume(tail.slice(offset, next));
            offset = next + 1;
          }
          tail = tail.slice(offset);
          if (tail.length > 10_000_000) throw new Error(`${name}: unexpected oversized JSONL record`);
        }
        if (tail.trim()) consume(tail);
      },
    );
    files.push({ name, bytes: info.size, sha256: hash.digest('hex'), snapshots: rows, lateSnapshots: fileLate });
    progress({ file: name, completed: fileIndex + 1, total: names.length, snapshots, fileLate });
  }
  finishMinute();
  if (!points.length) throw new Error('No usable minute samples');
  return closeMinutes({
    dataset: {
      start: new Date(firstTime).toISOString(), end: new Date(lastTime).toISOString(),
      snapshots, minuteRows: points.length, auditedBooks, duplicates, lateSnapshots, maxLateMs,
      maxGapMs, sampleMaxGapMs, files,
      validation: auditAll ? 'Every JSON record and book validated' : 'Every exchange timestamp checked; only minute-end books JSON-parsed and validated',
      sampling: 'Last snapshot in each completed exchange-time UTC minute; decision time is the minute close, not the retrospectively selected last-event time',
      latePolicy: 'Discard arrivals older than the exchange-time high-water mark, count explicitly; never reorder later arrivals into the past',
    },
    points,
  });
}

export function closeMinutes(data) {
  const end = Date.parse(data.dataset.end);
  const points = data.points.map(p => {
    const observedAt = p.observedAt ?? p.t;
    return { ...p, observedAt, t: (Math.floor(observedAt / MINUTE) + 1) * MINUTE };
  }).filter(p => p.t <= end);
  if (!points.length) throw new Error('No completed minute samples');
  let maxGap = 0;
  for (let i = 1; i < points.length; i++) maxGap = Math.max(maxGap, points[i].t - points[i - 1].t);
  return {
    ...data, points,
    dataset: {
      ...data.dataset, minuteRows: points.length, sampleMaxGapMs: maxGap,
      sampling: 'Last snapshot in each completed exchange-time UTC minute; decision at minute close; trailing incomplete minute excluded',
    },
  };
}

export function lowerBound(points, t) {
  let lo = 0, hi = points.length;
  while (lo < hi) {
    const m = (lo + hi) >>> 1;
    if (points[m].t < t) lo = m + 1; else hi = m;
  }
  return lo;
}

export function prepareFeatures(points) {
  const prefixObi = [0], prefixR = [0], prefixR2 = [0], prefixCount = [0], prefixGaps = [0];
  for (let i = 0; i < points.length; i++) {
    const adjacent = i > 0 && points[i].t - points[i - 1].t === MINUTE;
    const r = adjacent ? Math.log(points[i].mid / points[i - 1].mid) * 1e4 : 0;
    prefixObi.push(prefixObi[i] + points[i].book[2]);
    prefixR.push(prefixR[i] + r);
    prefixR2.push(prefixR2[i] + r * r);
    prefixCount.push(prefixCount[i] + (adjacent ? 1 : 0));
    prefixGaps.push(prefixGaps[i] + (i && points[i].t - points[i - 1].t > 120_000 ? 1 : 0));
  }
  const history = (i, minutes) => {
    const target = points[i].t - minutes * MINUTE;
    let j = lowerBound(points, target);
    if (j === points.length || points[j].t > target) j--;
    if (j < 0 || target - points[j].t > 120_000) return null;
    const n = i - j;
    const adjacentN = prefixCount[i + 1] - prefixCount[j + 1];
    if (n < minutes * 0.9 || adjacentN < minutes * 0.9) return null;
    const mean = (prefixR[i + 1] - prefixR[j + 1]) / adjacentN;
    return {
      ret: Math.log(points[i].mid / points[j].mid) * 1e4,
      obi: (prefixObi[i + 1] - prefixObi[j + 1]) / n,
      vol: Math.sqrt(Math.max(0, (prefixR2[i + 1] - prefixR2[j + 1]) / adjacentN - mean * mean)),
    };
  };
  return { history, prefixGaps };
}

export function makeSamples(points, minutes, prepared = prepareFeatures(points)) {
  const samples = [];
  const { history, prefixGaps } = prepared;
  const long = minutes >= 1440;
  for (let i = 0; i < points.length; i++) {
    if (Math.floor(points[i].t / MINUTE) % 5 !== 0) continue;
    const h5 = history(i, 5), h60 = history(i, 60), h240 = history(i, 240);
    if (!h5 || !h60 || !h240) continue;
    const hDay = long ? history(i, 1440) : null, hWeek = long ? history(i, 10080) : null;
    if (long && (!hDay || !hWeek)) continue;
    const target = points[i].t + minutes * MINUTE, j = lowerBound(points, target);
    if (j >= points.length || points[j].t - target > 90_000) continue;
    samples.push({
      t: points[i].t, end: points[j].t,
      continuous: prefixGaps[j + 1] === prefixGaps[i + 1],
      y: Math.log(points[j].mid / points[i].mid) * 1e4,
      price: [h5.ret, h60.ret, h240.ret, h60.vol, ...(long ? [hDay.ret, hWeek.ret] : [])],
      lob: [...points[i].book, h60.obi, h240.obi, ...(long ? [hDay.obi, hWeek.obi] : [])],
    });
  }
  return samples;
}
