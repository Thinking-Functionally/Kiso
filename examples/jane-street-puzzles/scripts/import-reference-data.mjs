import assert from 'node:assert/strict';
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { root } from './build.mjs';

const reference = join(root, 'docs/reference/jane-street-puzzles');
const recordsSource = await readFile(join(reference, '2021/2021-05-past-tens.py'), 'utf8');
const records = [...recordsSource.matchAll(/^\s*\("([^"]*)", "([^"]*)"\),?$/gm)]
  .map((match) => [match[1], match[2]]);
assert.equal(records.length, 104, 'The frozen reference must have 104 identified records.');
const studySource = await readFile(join(reference, '2020/2020-08-study-and-ponder.py'), 'utf8');
const studyMatch = studySource.match(/string = "([\s\S]*?)"\s*\n/);
assert.ok(studyMatch, 'Missing the literal ticker puzzle input.');
const studyText = studyMatch[1].replace(/\\\r?\n/g, '');
const soupSource = await readFile(join(reference, '2022/2022-08-new-york-minute.py'), 'utf8');
const soupMatch = soupSource.match(/soup = \[([\s\S]*?)\n\]/);
assert.ok(soupMatch, 'Missing the literal word-search input.');
const soup = soupMatch[1].split('\n').filter((line) => line.includes('['))
  .map((line) => [...line.matchAll(/"([^"]*)"/g)].map((match) => match[1]));
assert.equal(soup.length, 15);
assert.ok(soup.every((row) => row.length === 15));
await mkdir(join(root, 'data'), { recursive: true });
await writeFile(join(root, 'data/reference-inputs.json'), `${JSON.stringify({
  attribution: 'Input data transcribed from Miguel Barbosa Pereira, MIT; see LICENSE. No Python execution is used.',
  records, studyText, soup,
}, null, 2)}\n`);
console.log('Transcribed frozen records, ticker text and word-search input data.');
