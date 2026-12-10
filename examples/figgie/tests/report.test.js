import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFile, mkdir, writeFile, rm } from 'node:fs/promises';
import { compile } from '@thinking-functionally/kiso/compiler';

const directory = new URL('../.compiled-tests/report/', import.meta.url);
await mkdir(directory, { recursive: true });
const filename = new URL('report.mjs', directory);
const source = await readFile(new URL('../src/figgie/report.cljs', import.meta.url), 'utf8');
await writeFile(filename, compile(source, { filename: 'figgie/report.cljs' }).code);
const { parse_report: parseReport, upload_report: uploadReport } = await import(filename.href);
await rm(directory, { recursive: true });

test('browser entry compilation retains static CSS and research JSON imports', async () => {
  const entry = await readFile(new URL('../src/figgie/core.cljs', import.meta.url), 'utf8');
  const { code } = compile(entry, { filename: 'figgie/core.cljs' });
  assert.match(code, /import css from '\.\.\/style\.css\?inline'/);
  assert.match(code, /import report from '\.\.\/\.\.\/research-results\/forecast\.json'/);
  assert.match(code, /import example from '\.\.\/\.\.\/research-results\/example-book\.json'/);
  assert.match(code, /app\.start\(report, example\)/);
});

test('report parser accepts formatVersion 2 and rejects old or malformed reports', () => {
  const report = {
    formatVersion: 2,
    dataset: { start: '2026-01-01', end: '2026-01-02', snapshots: 0 },
    horizons: [{ label: '5m', status: 'ok', holdoutVariants: { price: { balancedAccuracy: null } },
      holdoutUncertainty: { price: { directionAccuracy: { estimate: 0.5, low: 0.4, high: 0.6 } } } }],
  };
  assert.deepEqual(parseReport(JSON.stringify(report)), report);
  assert.throws(() => parseReport('{"formatVersion":1,"dataset":{},"horizons":[]}'), /formatVersion: 1.*forecast\.json/);
  for (const text of ['oops', '{}', 'null', '[]', '{"formatVersion":3}',
    '{"formatVersion":2,"dataset":{},"horizons":[null]}']) {
    assert.throws(() => parseReport(text));
  }
  for (const dataset of [null, [], '', 1]) {
    assert.throws(() => parseReport(JSON.stringify({ ...report, dataset })));
  }
  for (const horizons of [null, {}, [1], [{ label: 5 }], [{ label: '5m', holdoutVariants: [] }],
    [{ label: '5m', holdoutVariants: { price: null } }], [{ label: '5m', holdoutVariants: { price: [] } }],
    [{ label: '5m', holdoutUncertainty: { price: 1 } }]]) {
    assert.throws(() => parseReport(JSON.stringify({ ...report, horizons })));
  }
  for (const horizon of [{ label: '5m' }, { label: '5m', holdoutVariants: null }]) {
    assert.deepEqual(parseReport(JSON.stringify({ ...report, horizons: [horizon] })).horizons, [horizon]);
  }
});

test('upload reads locally and reports parse failures without retaining old content', async () => {
  let loaded, error;
  const event = { target: { value: 'file', files: [{ size: 2, text: async () => '{}' }] } };
  await uploadReport(event, value => { loaded = value; }, value => { error = value; });
  assert.equal(loaded, undefined);
  assert.match(error, /未能載入/);
  assert.equal(event.target.value, '');
});

test('upload captures the input before asynchronous event context disappears', async () => {
  const report = { formatVersion: 2, dataset: {}, horizons: [] };
  const input = { value: 'file', files: [{ size: 100, text: async () => JSON.stringify(report) }] };
  const event = { target: input };
  let loaded;
  const pending = uploadReport(event, value => { loaded = value; }, error => assert.fail(error));
  event.target = null;
  await pending;
  assert.deepEqual(loaded, report);
  assert.equal(input.value, '');
});

test('cancelling file selection is benign', async () => {
  const input = { value: '', files: [] };
  await uploadReport({ target: input }, () => assert.fail('Unexpected success'), () => assert.fail('Unexpected failure'));
  await uploadReport({ target: null }, () => assert.fail('Unexpected success'), () => assert.fail('Unexpected failure'));
  assert.equal(input.value, '');
});

test('upload rejects oversized files before reading and clears the input', async () => {
  let error;
  const input = { value: 'file', files: [{
    size: 20 * 1024 * 1024 + 1,
    text: () => assert.fail('Oversized file must not be read'),
  }] };
  await uploadReport({ target: input }, () => assert.fail('Unexpected success'), value => { error = value; });
  assert.match(error, /未能載入：.*20 MB/);
  assert.equal(input.value, '');
});

test('upload handles rejected and synchronously failed local reads', async () => {
  for (const text of [() => Promise.reject(new Error('Read failed')), () => { throw new Error('Read failed'); }]) {
    let error;
    const input = { value: 'file', files: [{ size: 2, text }] };
    await uploadReport({ target: input }, () => assert.fail('Unexpected success'), value => { error = value; });
    assert.match(error, /未能載入：Read failed/);
    assert.equal(input.value, '');
  }
});
