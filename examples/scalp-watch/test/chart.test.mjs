import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { after, test } from 'node:test';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { compile } from '@thinking-functionally/kiso/compiler';

async function loadChart() {
  const directory = await mkdtemp(fileURLToPath(new URL('../.chart-test-', import.meta.url)));
  const source = await readFile(new URL('../src/chart.cljs', import.meta.url), 'utf8');
  await writeFile(
    join(directory, 'chart.mjs'),
    compile(source, { filename: 'scalp-watch/chart.cljs' }).code,
  );
  return {
    module: await import(`${pathToFileURL(join(directory, 'chart.mjs')).href}?${Date.now()}`),
    directory,
  };
}

const loaded = await loadChart();
const chart = loaded.module;
after(async () => rm(loaded.directory, { recursive: true, force: true }));

function model(input) {
  return JSON.parse(chart.model_json(JSON.stringify(input)));
}

test('chart model derives price, VWAP, OR levels, MACD and safe SVG geometry', () => {
  const bars = Array.from({ length: 20 }, (_, index) => ({
    minute: 570 + index,
    time: `2026-12-03T09:${String(30 + index).padStart(2, '0')}:00`,
    high: 101 + index,
    low: 99 + index,
    close: 100 + index,
    volume: 100 + index,
  }));
  const result = model({
    symbol: 'XYZ100.US',
    bars,
    range: { orh: 114, orl: 99, 'window-end': 585 },
    signal: { price: 116, stop: 114, target: 500, side: 'long' },
  });
  assert.equal(result.symbol, 'XYZ100.US');
  assert.equal(result.points.length, 20);
  assert.equal(result.macd.length, 20);
  assert.ok(result.priceMin <= 99);
  assert.ok(result.priceMax < 150);
  assert.ok(result.priceMax >= 119);
  assert.ok(result.points.every((point) => Number.isFinite(point.x) && Number.isFinite(point.y)));
  assert.ok(result.volume.every((bar) => bar.height >= 0 && bar.height <= 1));
});

test('chart model excludes pre-market and post-market bars from regular-session indicators', () => {
  const bars = [
    { minute: 569, time: '2026-12-21T14:29:00Z', open: 95, high: 96, low: 94, close: 95, volume: 1000 },
    { minute: 570, time: '2026-12-21T14:30:00Z', open: 82, high: 83, low: 81, close: 82, volume: 10 },
    { minute: 571, time: '2026-12-21T14:31:00Z', open: 82, high: 84, low: 82, close: 83, volume: 20 },
    { minute: 960, time: '2026-12-21T21:00:00Z', open: 83, high: 90, low: 83, close: 89, volume: 5000 },
  ];
  const result = model({ symbol: 'CL.US', bars, range: {}, signal: {} });

  assert.equal(result.points.length, 2);
  assert.deepEqual(result.points.map((point) => point.minute), [570, 571]);
  assert.ok(result.priceMin > 80);
  assert.ok(result.priceMax < 85);
});

test('chart model places bars on a fixed regular-session time axis', () => {
  const result = model({
    symbol: 'AAPL.US',
    bars: [
      { minute: 570, time: '2026-12-21T14:30:00Z', open: 100, high: 101, low: 99, close: 100, volume: 10 },
      { minute: 765, time: '2026-12-21T17:45:00Z', open: 101, high: 102, low: 100, close: 101, volume: 20 },
    ],
    range: {},
    signal: {},
  });

  assert.equal(result.points[0].x, 0);
  assert.equal(result.points[1].x, 500);
});
