import { readFile, writeFile } from 'node:fs/promises';
import { resolve, dirname } from 'node:path';
import { fileURLToPath } from 'node:url';
import { blockBootstrap, VARIANTS } from './forecast.mjs';
import { HORIZONS, MINUTE } from './data.mjs';

const root = resolve(dirname(fileURLToPath(import.meta.url)), '..');
export const COSTS_BPS = [0, 1, 3, 9];
export const MARGINS = [0, 0.05, 0.1];

export function parseLedger(text) {
  const [header, ...lines] = text.trim().split('\n'), cols = header.split(',');
  return lines.map(line => {
    const v = line.split(',').map(Number), r = { t: v[0], end: v[1], y: v[2], actual: v[3] };
    VARIANTS.forEach((name, i) => { const o = 4 + i * 4; r[name] = { p: [v[o], v[o + 1], v[o + 2]], mu: v[o + 3] }; });
    return r;
  }).filter(r => cols.length === 20);
}

function blocksOf(rows, idxs, minutes) {
  const size = Math.max(1440, minutes) * MINUTE, map = new Map();
  idxs.forEach((rowIndex, k) => {
    const key = Math.floor(rows[rowIndex].t / size);
    if (!map.has(key)) map.set(key, []);
    map.get(key).push(k);
  });
  return [...map.values()];
}

const dirHit = (r, v) => (r[v].p[2] > r[v].p[0]) === (r.actual === 2) ? 1 : 0;

export function directionDifference(rows, minutes, a = 'combined', b = 'price') {
  const idxs = rows.map((r, i) => i).filter(i => rows[i].actual !== 1);
  if (!idxs.length) return null;
  const diffs = idxs.map(i => dirHit(rows[i], a) - dirHit(rows[i], b));
  return blockBootstrap(diffs, blocksOf(rows, idxs, minutes));
}

export function monthlyDirection(rows) {
  const months = new Map();
  for (const r of rows) {
    if (r.actual === 1) continue;
    const key = new Date(r.t).toISOString().slice(0, 7), m = months.get(key) ?? { n: 0, price: 0, lob: 0, combined: 0 };
    m.n++; for (const v of ['price', 'lob', 'combined']) m[v] += dirHit(r, v);
    months.set(key, m);
  }
  return [...months].map(([month, m]) => ({ month, n: m.n, price: m.price / m.n, lob: m.lob / m.n, combined: m.combined / m.n }));
}

export function reliability(rows, variant = 'combined', bins = 10) {
  const out = Array.from({ length: bins }, () => ({ n: 0, p: 0, hit: 0 }));
  for (const r of rows) for (let c = 0; c < 3; c++) {
    const p = r[variant].p[c], b = out[Math.min(bins - 1, Math.floor(p * bins))];
    b.n++; b.p += p; b.hit += r.actual === c ? 1 : 0;
  }
  return out.map((b, i) => ({ bin: i, n: b.n, predicted: b.n ? b.p / b.n : null, observed: b.n ? b.hit / b.n : null }));
}

// Greedy non-overlapping trades: enter when the signal fires and the previous trade has closed.
export function trades(rows, variant, margin) {
  const out = [];
  let free = -Infinity;
  for (const r of rows) {
    const edge = r[variant].p[2] - r[variant].p[0];
    if (r.t < free || Math.abs(edge) <= margin) continue;
    out.push({ t: r.t, gross: Math.sign(edge) * r.y });
    free = r.end;
  }
  return out;
}

export function backtest(rows, minutes, variant, margin, costs = COSTS_BPS) {
  const list = trades(rows, variant, margin);
  if (list.length < 30) return { variant, margin, trades: list.length, insufficient: true };
  const size = Math.max(1440, minutes) * MINUTE, blockMap = new Map();
  list.forEach((tr, i) => { const k = Math.floor(tr.t / size); if (!blockMap.has(k)) blockMap.set(k, []); blockMap.get(k).push(i); });
  const blocks = [...blockMap.values()], gross = list.map(x => x.gross);
  const byCost = Object.fromEntries(costs.map(c => [c, blockBootstrap(gross.map(g => g - c), blocks)]));
  return { variant, margin, trades: list.length, grossBps: blockBootstrap(gross, blocks), netByRoundTripCostBps: byCost,
    hitRate: gross.filter(g => g > 0).length / gross.length };
}

async function main() {
  const horizons = [];
  for (const [label, minutes] of HORIZONS) {
    const rows = parseLedger(await readFile(`${root}/research-results/ledger/${label}.csv`, 'utf8'));
    horizons.push({
      label, minutes, n: rows.length,
      combinedMinusPriceDirection: directionDifference(rows, minutes),
      lobMinusPriorDirection: directionDifference(rows, minutes, 'lob', 'prior'),
      monthlyDirection: monthlyDirection(rows),
      reliabilityCombined: reliability(rows),
      backtest: ['price', 'combined'].flatMap(v => MARGINS.map(m => backtest(rows, minutes, v, m))),
    });
    console.error(`${label} analysed`);
  }
  const out = { formatVersion: 1, generatedAt: new Date().toISOString(),
    assumptions: {
      costsBps: COSTS_BPS, margins: MARGINS,
      note: 'Round-trip cost scenarios are assumptions, not measured fees. Trades enter at as-of mid, no latency, no queue/fill model, no funding; margins are a fixed grid, not tuned on the holdout.',
    }, horizons };
  await writeFile(`${root}/research-results/analysis.json`, `${JSON.stringify(out, null, 2)}\n`);
  console.log(`${root}/research-results/analysis.json`);
}

if (import.meta.url === `file://${process.argv[1]}`) main().catch(e => { console.error(e.stack); process.exitCode = 1; });
