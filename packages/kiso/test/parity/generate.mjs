// Regenerate reference.json with real ClojureScript. Needs the `clojure` CLI and Node.
// Usage: node test/parity/generate.mjs
import { execFileSync } from 'node:child_process';
import { mkdtempSync, mkdirSync, rmSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';
import { values, ops, exprs, call } from './cases.mjs';

const CLJS_VERSION = '1.12.134';
const dir = mkdtempSync(join(tmpdir(), 'kiso-cljs-ref-'));
mkdirSync(join(dir, 'src/ref'), { recursive: true });
writeFileSync(join(dir, 'deps.edn'), `{:deps {org.clojure/clojurescript {:mvn/version "${CLJS_VERSION}"}}}\n`);

// One top-level form per case keeps the generated JS functions small enough for Closure.
const forms = ops.flatMap((op, i) => values.map((v, j) =>
  `(emit ${i} ${j} (fn [] ${call(op, v)}))`))
  // standalone expressions are reported as row -1
  .concat(exprs.map((e, j) => `(emit -1 ${j} (fn [] ${e}))`));
writeFileSync(join(dir, 'src/ref/core.cljs'), `(ns ref.core)
(enable-console-print!)
(defn emit [i j f]
  (println (js/JSON.stringify #js [i j (try (pr-str (let [r (f)] (when (seqable? r) (dorun (seq r))) r)) (catch :default _ "ERR"))])))
${forms.join('\n')}
`);

try {
  execFileSync('clojure', ['-M', '-m', 'cljs.main', '--target', 'node', '--output-to', 'out.js', '-c', 'ref.core'], { cwd: dir, stdio: ['ignore', 'ignore', 'inherit'] });
  const out = execFileSync('node', ['out.js'], { cwd: dir, maxBuffer: 64 * 1024 * 1024 }).toString();
  const results = ops.map(() => values.map(() => null));
  const exprResults = exprs.map(() => null);
  for (const line of out.split('\n')) {
    if (!line.startsWith('[')) continue;
    const [i, j, r] = JSON.parse(line);
    (i < 0 ? exprResults : results[i])[j] = r;
  }
  const missing = [...results.flat(), ...exprResults].filter((r) => r === null).length;
  if (missing) throw new Error(`${missing} cases produced no output`);
  // Keyed by source so a changed case list fails loudly instead of comparing the wrong rows.
  const reference = { clojurescript: CLJS_VERSION, values, ops, results, exprs, exprResults };
  writeFileSync(new URL('./reference.json', import.meta.url), `${JSON.stringify(reference)}\n`);
  console.log(`wrote ${ops.length} ops x ${values.length} values, ${exprs.length} expressions`);
} finally {
  rmSync(dir, { recursive: true, force: true });
}
