import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile, writeFile, unlink } from 'node:fs/promises';
import { join } from 'node:path';
import { compile } from '@thinking-functionally/kiso/compiler';
import { root } from '../scripts/build.mjs';
import { runModule } from '../scripts/runner.mjs';

test('self-contained tutorial ClojureScript examples compile and execute', { timeout: 900000 }, async () => {
  const document = await readFile(join(root, 'TUTORIALS.md'), 'utf8');
  const blocks = [...document.matchAll(/^```clojure\n([\s\S]*?)^```/gm)];
  assert.ok(blocks.length >= 20, 'The tutorial must teach with executable ClojureScript.');
  for (const [index, [, code]] of blocks.entries()) {
    const path = join(root, 'dist/puzzles', `tutorial_check_${index}.js`);
    try {
      const generated = compile(code, { filename: `tutorial-${index}.cljs` }).code;
      const exports = [...generated.matchAll(/export let ([A-Za-z_$][\w$]*) =/g)].map((match) => match[1]);
      await writeFile(path, `${generated}
import { cljToJs as __tutorialToJS } from '@thinking-functionally/kiso/runtime';
export async function solve() {
  for (const value of [${exports.join(',')}]) {
    if (value && typeof value.then === 'function') await value;
  }
  const checks = typeof tutorial_checks === 'undefined' ? {} : __tutorialToJS(tutorial_checks);
  for (const [name, value] of Object.entries(checks)) {
    if (value !== true) throw new Error('Failed tutorial check: ' + name);
  }
  return {status: 'solved', answer: true};
}
`);
      const result = await runModule(`tutorial_check_${index}`, 150000);
      if (code.includes(';; 拒絕：')) {
        assert.equal(result.status, 'error');
      } else {
        assert.equal(result.status, 'solved', `Example ${index}: ${result.error ?? ''}`);
        assert.equal(result.answer, true);
      }
    } finally {
      await unlink(path);
    }
  }
});
