// Both backends against real ClojureScript (reference.json) over a fixed matrix of values and ops.
import { describe, it, expect } from 'vitest';
import { readFileSync, writeFileSync } from 'node:fs';
import { runJs } from '../codegen-as/helpers/differential.js';
import { runKisoAs } from '../codegen-as/helpers/build-wasm.js';
import { values, ops, call } from './cases.mjs';

const reference = JSON.parse(readFileSync(new URL('./reference.json', import.meta.url), 'utf8')) as {
  values: string[]; ops: string[]; results: string[][];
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

async function jsResults(op: string): Promise<string[]> {
  const src = `(ns p)\n${values.map((v, j) => emit(j, `(try (pr-str ${call(op, v)}) (catch :default _ "ERR"))`)).join('\n')}`;
  try {
    const got = parse((await runJs(src)).output);
    return values.map((_, j) => got.get(j) ?? 'NO OUTPUT');
  } catch (e) {
    return values.map(() => `BROKEN: ${(e as Error).message.split('\n')[0]}`);
  }
}

/** AS has no try/catch, so each case is its own export and a wasm abort surfaces in the host. */
async function asResults(op: string): Promise<string[]> {
  const run = async (js: number[]) => {
    const defs = js.map((j) => `(defn ^:export c${j} [] ${emit(j, `(pr-str ${call(op, values[j]!)})`)} 0)`);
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
  const all = values.map((_, j) => j);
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

async function mismatches(results: (op: string) => Promise<string[]>): Promise<string[]> {
  const bad: string[] = [];
  for (const [i, op] of ops.entries()) {
    const expected = reference.results[i]!;
    const got = await results(op);
    for (const [j, v] of values.entries()) {
      // rejecting at compile time is as good as throwing
      if (got[j] !== expected[j] && !(expected[j] === 'ERR' && got[j]!.startsWith('BROKEN'))) bad.push(`${call(op, v)} => ${got[j]} (cljs ${expected[j]})`);
    }
  }
  return bad;
}

describe('parity with ClojureScript', () => {
  it('has a reference for the current case list', () => {
    expect([reference.values, reference.ops]).toEqual([values, ops]);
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
