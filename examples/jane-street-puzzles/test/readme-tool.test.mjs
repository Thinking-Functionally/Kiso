import assert from 'node:assert/strict';
import test from 'node:test';
import { jsToClj, keyword } from '@thinking-functionally/kiso/runtime';
import { generate_table, update_table } from '../dist/puzzles/update_readme.js';

const start = '<!-- TABLE_START -->';
const end = '<!-- TABLE_END -->';
const entries = jsToClj([
  { id: '2025-12-last', kind: 'puzzle', module: 'src/puzzles/y2025m12.cljs', coverage: 'module-present' },
  { id: '2014-02-hooks', kind: 'puzzle', module: 'src/puzzles/y2014m02.cljs', coverage: 'module-present' },
  { id: '2014-03-unported', kind: 'puzzle', module: 'src/puzzles/y2014m03.cljs', coverage: 'not-ported' },
  { id: '2014-04-placeholder', kind: 'empty-placeholder', module: null, coverage: 'not-applicable' },
  { id: '2014-05-missing-module', kind: 'puzzle', module: null, coverage: 'module-present' },
  { id: 'update-readme', kind: 'tool', module: 'src/puzzles/update_readme.cljs', coverage: 'module-present' },
], true);

test('yearly table sorts years, keeps twelve months, and reports source coverage honestly', () => {
  const table = generate_table(entries);
  const lines = table.trimEnd().split('\n');
  assert.equal(lines.length, 4);
  assert.equal(lines[0], '|      |  1 |  2 |  3 |  4 |  5 |  6 |  7 |  8 |  9 | 10 | 11 | 12 |');
  assert.equal(lines[1], '|------' + '|----'.repeat(12) + '|');
  const cells = (line) => line.split('|').slice(1, -1).map((cell) => cell.trim());
  assert.deepEqual(cells(lines[2]), [
    '2014', '', '[cljs](src/puzzles/y2014m02.cljs)', 'pending', 'empty', 'pending',
    '', '', '', '', '', '', '',
  ]);
  assert.deepEqual(cells(lines[3]), [
    '2025', '', '', '', '', '', '', '', '', '', '', '', '[cljs](src/puzzles/y2025m12.cljs)',
  ]);
  assert.ok(table.endsWith('\n'));
  assert.doesNotMatch(table, /update.readme|https:|y2014m03/);
});

test('empty inventories and tool-only inventories have no year rows', () => {
  const empty = generate_table(jsToClj([], true));
  const tools = generate_table(jsToClj([{ id: 'update-readme', kind: 'tool' }], true));
  assert.equal(tools, empty);
  assert.equal(empty, '|      |  1 |  2 |  3 |  4 |  5 |  6 |  7 |  8 |  9 | 10 | 11 | 12 |\n'
    + '|------' + '|----'.repeat(12) + '|\n\n');
});

test('native keyword-keyed maps are accepted alongside the runner conversion', () => {
  const inventory = [
    { id: '2014-02-hooks', kind: 'puzzle', module: 'src/puzzles/y2014m02.cljs', coverage: 'module-present' },
    { id: 'update-readme', kind: 'tool' },
  ];
  assert.equal(
    generate_table(jsToClj(inventory, keyword('keywordize-keys'), true)),
    generate_table(jsToClj(inventory, true)),
  );
});

test('updating replaces only marker contents, preserves outer bytes, and is idempotent', () => {
  const prefix = '# Local README\r\nKeep this \u03bb exactly.\r\n';
  const suffix = '\r\nTrailing content with no final newline';
  const original = `${prefix}${start}\r\nobsolete table\r\n${end}${suffix}`;
  const expected = `${prefix}${start}\n${generate_table(entries)}\n${end}${suffix}`;
  assert.equal(update_table(original, entries), expected);
  assert.equal(update_table(expected, entries), expected);
  assert.equal(update_table(`${start}${end}`, entries), `${start}\n${generate_table(entries)}\n${end}`);
});

test('malformed markers always throw rather than reporting success', () => {
  const malformed = [
    '', 'no markers', start, end, `${end}${start}`,
    `${start}${start}${end}`, `${start}${end}${end}`,
    `${start}${end}${start}`, `${end}${start}${end}`,
    `${start}${end}${start}${end}`,
    '<!-- TABLE_START -->\n<!-- TABLE_END -- >',
  ];
  for (const content of malformed) {
    assert.throws(() => update_table(content, entries), /markers.*exactly once.*order/);
  }
});
