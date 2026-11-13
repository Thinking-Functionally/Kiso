import test from 'node:test';
import assert from 'node:assert/strict';
import { mkdtemp, writeFile, rm } from 'node:fs/promises';
import { gzipSync } from 'node:zlib';
import { fileURLToPath } from 'node:url';
import { bookPoint, scanFiles, discoverFiles, MINUTE, prepareFeatures, makeSamples } from './data.mjs';
import { classify, solve, fit } from './model.mjs';

function row(t, shift = 0) {
  return { raw: { channel: 'l2Book', data: { coin: 'BTC', time: t, levels: [
    Array.from({ length: 20 }, (_, i) => ({ px: String(100 - i + shift), sz: '2', n: 2 })),
    Array.from({ length: 20 }, (_, i) => ({ px: String(102 + i + shift), sz: '2', n: 2 })),
  ] } } };
}
const t0 = Date.UTC(2026, 8, 29);
const makePoints = n => Array.from({ length: n }, (_, i) => ({ t: t0 + i * MINUTE, mid: 100 + i / 100, book: [0, 0, 0, 0, 1, 2, 0, 3] }));

test('book formulas, schema, ordering and non-positive values', () => {
  const p = bookPoint(row(t0));
  assert.equal(p.mid, 101);
  assert.equal(p.book[0], 0);
  assert.equal(p.book[3], 0);
  assert.ok(Math.abs(p.book[4] - 2 / 101 * 1e4) < 1e-8);
  const bad = row(t0); bad.raw.data.levels[0][1].px = '101';
  assert.throws(() => bookPoint(bad), /sorted/);
  const badSize = row(t0); badSize.raw.data.levels[0][0].sz = '-1';
  assert.throws(() => bookPoint(badSize), /Invalid/);
  assert.throws(() => bookPoint({}), /Expected/);
});

test('stream plain/gzip files, prefer plain duplicate day, sample last, hash and fail loudly', async () => {
  const dir = await mkdtemp(fileURLToPath(new URL('./fixture-', import.meta.url)));
  try {
    const first = [row(t0), row(t0 + 1000, 1), row(t0 + MINUTE, 2)];
    await writeFile(`${dir}/20260929.json`, first.map(x => JSON.stringify(x)).join('\n'));
    await writeFile(`${dir}/20260929.json.gz`, gzipSync('unused'));
    await writeFile(`${dir}/20260930.json.gz`, gzipSync(`${JSON.stringify(row(t0 + 2 * MINUTE, 3))}\n`));
    const names = await discoverFiles(dir);
    assert.deepEqual(names, ['20260929.json', '20260930.json.gz']);
    const result = await scanFiles(dir, names, { auditAll: true });
    assert.equal(result.dataset.snapshots, 4);
    assert.equal(result.dataset.auditedBooks, 4);
    assert.equal(result.points.length, 2);
    assert.equal(result.points[0].t, t0 + MINUTE);
    assert.equal(result.points[0].observedAt, t0 + 1000);
    assert.ok(result.points.every(p => p.observedAt < p.t));
    assert.match(result.dataset.files[0].sha256, /^[0-9a-f]{64}$/);
    await writeFile(`${dir}/20260928.json`, [row(t0), row(t0 - 163), row(t0 + MINUTE)].map(x => JSON.stringify(x)).join('\n'));
    const late = await scanFiles(dir, ['20260928.json'], { auditAll: true });
    assert.equal(late.dataset.lateSnapshots, 1);
    assert.equal(late.dataset.maxLateMs, 163);
    assert.equal(late.points.length, 1);
    await writeFile(`${dir}/20261001.json`, 'not JSON');
    await assert.rejects(scanFiles(dir, ['20261001.json']), /timestamp/);
    await writeFile(`${dir}/20261002.json.gz`, 'not gzip');
    await assert.rejects(scanFiles(dir, ['20261002.json.gz']));
  } finally { await rm(dir, { recursive: true }); }
});

test('features are causal, labels use actual horizon, gaps are explicit and absent futures rejected', () => {
  const points = makePoints(600), prep = prepareFeatures(points);
  const samples = makeSamples(points, 5, prep);
  assert.ok(samples.length > 0);
  assert.ok(samples.every(s => s.end >= s.t + 5 * MINUTE));
  const first = samples[0], changed = points.map(p => ({ ...p, book: [...p.book] }));
  for (const p of changed) if (p.t > first.t) { p.mid *= 2; p.book[2] = 0.9; }
  const altered = makeSamples(changed, 5)[0];
  assert.deepEqual(altered.price, first.price);
  assert.deepEqual(altered.lob, first.lob);
  const gap = points.filter((_, i) => i < 300 || i > 310);
  const gapSamples = makeSamples(gap, 15);
  const across = gapSamples.filter(s => s.t < points[311].t && s.end > points[299].t);
  assert.ok(across.length > 0);
  assert.ok(across.every(s => !s.continuous));
  const bigGap = points.filter((_, i) => i < 300 || i > 360);
  assert.equal(prepareFeatures(bigGap).history(300, 240), null);
  assert.equal(makeSamples(points, 10080).length, 0);
  assert.equal(makeSamples(points, 1440).length, 0);
});

test('threshold classes and numerical solver', () => {
  assert.deepEqual([-2, -1, 0, 1, 2].map(x => classify(x, 1)), [0, 1, 1, 1, 2]);
  assert.deepEqual(solve([[2, 0], [0, 4]], [6, 8]), [3, 2]);
});

test('ridge learns real features; train normalization never uses test observations', () => {
  const train = Array.from({ length: 400 }, (_, i) => ({ price: [i / 10], lob: [0], y: i / 5 + 3 }));
  const model = fit(train, 'price', 0.00001);
  assert.ok(Math.abs(model.predict({ price: [50] }) - 103) < 0.01);
  assert.ok(Math.abs(model.centers[0] - 19.95) < 1e-8);
  assert.throws(() => fit([], 'price'), /empty/);
});

