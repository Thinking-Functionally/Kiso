import { cljToJs, jsToClj } from '@thinking-functionally/kiso/runtime';
import { schedule } from '../dist/puzzles/batch.js';

export async function runBounded(entries, concurrency, runOne, onResult = () => {}, onStart = () => {}) {
  const results = await schedule(
    jsToClj(entries, true),
    concurrency,
    (entry) => runOne(cljToJs(entry)),
    (entry) => onStart(cljToJs(entry)),
    (result) => onResult(cljToJs(result)),
  );
  return cljToJs(results);
}
