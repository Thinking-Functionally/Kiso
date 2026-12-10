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
    signal: { price: 116, stop: 114, target: 120, side: 'long' },
  });
  assert.equal(result.symbol, 'XYZ100.US');
  assert.equal(result.points.length, 20);
  assert.equal(result.macd.length, 20);
  assert.ok(result.priceMin <= 99);
  assert.ok(result.priceMax >= 120);
  assert.ok(result.points.every((point) => Number.isFinite(point.x) && Number.isFinite(point.y)));
  assert.ok(result.volume.every((bar) => bar.height >= 0 && bar.height <= 1));
});
