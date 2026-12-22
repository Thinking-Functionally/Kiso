// Both backends against real ClojureScript (reference.json) over a fixed matrix of values and ops.
import { describe, it, expect } from 'vitest';
import { readFileSync, writeFileSync } from 'node:fs';
import { runJs } from '../codegen-as/helpers/differential.js';
import { runKisoAs } from '../codegen-as/helpers/build-wasm.js';
import { values, ops, exprs, call } from './cases.mjs';

const reference = JSON.parse(readFileSync(new URL('./reference.json', import.meta.url), 'utf8')) as {
  values: string[]; ops: string[]; results: string[][]; exprs: string[]; exprResults: string[];
};

const emit = (j: number, expr: string) => `(println (str "#" ${j} "#" ${expr}))`;

function parse(output: string): Map<number, string> {
  const out = new Map<number, string>();
  for (const part of output.split(/^(?=#\d+#)/m)) {
    const m = /^#(\d+)#([\s\S]*?)\n?$/.exec(part);
    if (m) out.set(Number(m[1]), m[2]!);
  }
  return out;
}

async function jsResults(cases: string[]): Promise<string[]> {
  const src = `(ns p)\n${cases.map((c, j) => emit(j, `(try (pr-str ${c}) (catch :default _ "ERR"))`)).join('\n')}`;
  try {
    const got = parse((await runJs(src)).output);
    return cases.map((_, j) => got.get(j) ?? 'NO OUTPUT');
  } catch {
    // one case does not load (an undefined name, say): isolate it
    if (cases.length === 1) return ['BROKEN'];
    const out: string[] = [];
    for (const c of cases) out.push((await jsResults([c]))[0]!);
    return out;
  }
}

/** AS has no try/catch, so each case is its own export and a wasm abort surfaces in the host. */
async function asResults(cases: string[]): Promise<string[]> {
  const run = async (js: number[]) => {
    const defs = js.map((j) => `(defn ^:export c${j} [] ${emit(j, `(pr-str ${cases[j]})`)} 0)`);
    const inst = await runKisoAs(`(ns p)\n${defs.join('\n')}`);
    return js.map((j) => {
      const before = inst.output.length;
      try {
        inst.exports[`c${j}`]!();
      } catch {
        return 'ERR';
      }
      return parse(inst.output.slice(before)).get(j) ?? 'NO OUTPUT';
    });
  };
  const all = cases.map((_, j) => j);
  try {
    return await run(all);
  } catch {
    // one case does not compile: isolate it
    const out: string[] = [];
    for (const j of all) {
      try { out.push((await run([j]))[0]!); } catch (e) { out.push(`BROKEN: ${(e as Error).message.split('\n')[0]}`); }
    }
    return out;
  }
}

async function mismatches(results: (cases: string[]) => Promise<string[]>): Promise<string[]> {
  const bad: string[] = [];
  const check = async (cases: string[], expected: string[]) => {
    const got = await results(cases);
    for (const [j, c] of cases.entries()) {
      // rejecting at compile time is as good as throwing
      if (got[j] !== expected[j] && !(expected[j] === 'ERR' && got[j]!.startsWith('BROKEN'))) bad.push(`${c} => ${got[j]} (cljs ${expected[j]})`);
    }
  };
  for (const [i, op] of ops.entries()) await check(values.map((v) => call(op, v)), reference.results[i]!);
  await check(exprs, reference.exprResults);
  return bad;
}

describe('parity with ClojureScript', () => {
  it('has a reference for the current case list', () => {
    expect([reference.values, reference.ops, reference.exprs]).toEqual([values, ops, exprs]);
  });

  it('JS backend', async () => {
    const bad = await mismatches(jsResults);
    if (process.env.PARITY_DUMP) writeFileSync(`${process.env.PARITY_DUMP}/js.txt`, bad.join('\n'));
    expect(bad).toEqual([]);
  }, 600_000);

  it('AS backend', async () => {
    const bad = await mismatches(asResults);
    if (process.env.PARITY_DUMP) writeFileSync(`${process.env.PARITY_DUMP}/as.txt`, bad.join('\n'));
    expect(bad).toEqual([]);
  }, 600_000);
});
