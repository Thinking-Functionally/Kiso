// clojure.core functions written for parity with ClojureScript (see test/parity).
import { LazySeq } from './lazy-seq.js';
import { seq, first, next, rest } from './seq.js';
import { vector, isVector, PersistentVector } from './vector.js';
import { cons, cell, listOf, KIND } from './list.js';
import { isKeyword, type Keyword } from './keyword.js';
import { isSymbol, type Sym } from './symbol.js';
import { isRecord } from './record.js';
import { equiv } from './equiv.js';
import { hashMap } from './hash-map.js';
import {
  apply, assoc, contains_p, count, counted_p, get, keys, map, mapcat, nth, partition, partition_all, take, toFn,
} from './core.js';

export function any_p(_x: unknown): boolean { return true; }
export function NaN_p(x: unknown): boolean { return isNaN(x as number); } // coerces, as in CLJS
export function infinite_p(x: unknown): boolean { return x === Infinity || x === -Infinity; }
export function double_p(x: unknown): boolean { return typeof x === 'number'; }
export function int_p(x: unknown): boolean { return Number.isSafeInteger(x); }
export function pos_int_p(x: unknown): boolean { return int_p(x) && (x as number) > 0; }
export function neg_int_p(x: unknown): boolean { return int_p(x) && (x as number) < 0; }
export function nat_int_p(x: unknown): boolean { return int_p(x) && (x as number) >= 0; }
export function ident_p(x: unknown): boolean { return isKeyword(x) || isSymbol(x); }
const nsOf = (x: unknown): string | null => (x as Keyword | Sym).ns;
export function simple_ident_p(x: unknown): boolean { return ident_p(x) && nsOf(x) === null; }
export function qualified_ident_p(x: unknown): boolean { return ident_p(x) && nsOf(x) !== null; }
export function simple_keyword_p(x: unknown): boolean { return isKeyword(x) && nsOf(x) === null; }
export function qualified_keyword_p(x: unknown): boolean { return isKeyword(x) && nsOf(x) !== null; }
export function simple_symbol_p(x: unknown): boolean { return isSymbol(x) && nsOf(x) === null; }
export function qualified_symbol_p(x: unknown): boolean { return isSymbol(x) && nsOf(x) !== null; }
export function record_p(x: unknown): boolean { return isRecord(x); }
export function keyword_identical_p(a: unknown, b: unknown): boolean { return isKeyword(a) && equiv(a, b); }
export function symbol_identical_p(a: unknown, b: unknown): boolean { return isSymbol(a) && equiv(a, b); }

export function list_STAR_(...args: unknown[]): unknown {
  let out = seq(args[args.length - 1]);
  for (let i = args.length - 2; i >= 0; i--) out = cons(args[i], out as never);
  return out;
}

export function nthrest(coll: unknown, n: number): unknown {
  let out = coll;
  for (let i = 0; i < n && seq(out) !== null; i++) out = rest(out);
  return out;
}

export function nthnext(coll: unknown, n: number): unknown {
  let s = seq(coll);
  for (let i = 0; i < n && s !== null; i++) s = next(s);
  return s;
}

export function tree_seq(branch: unknown, children: unknown, root: unknown): unknown {
  const isBranch = toFn(branch);
  const childrenOf = toFn(children);
  const walk = (node: unknown): unknown => new LazySeq(() => {
    const b = isBranch(node);
    const tail = b !== null && b !== undefined && b !== false ? mapcat(walk, childrenOf(node)) : null;
    return cell(node, tail === null ? listOf([]) : tail as never);
  });
  return walk(root);
}

export function replace(smap: unknown, coll: unknown): unknown {
  const swap = (x: unknown) => (contains_p(smap, x) ? get(smap, x) : x);
  if (!isVector(coll)) return map(swap, coll);
  let out: PersistentVector = vector();
  for (let s = seq(coll); s !== null; s = next(s)) out = out.conj(swap(first(s)));
  return out;
}

export function rand_nth(coll: unknown): unknown {
  return nth(coll, Math.floor(Math.random() * count(coll)));
}

export function replicate(n: number, x: unknown): unknown {
  return listOf(Array.from({ length: Math.max(0, n) }, () => x));
}

export function splitv_at(n: number, coll: unknown): unknown {
  return vector(toVector(take(n, coll)), nthrest_seq(coll, n));
}
const toVector = (coll: unknown): PersistentVector => {
  let out: PersistentVector = vector();
  for (let s = seq(coll); s !== null; s = next(s)) out = out.conj(first(s));
  return out;
};
const nthrest_seq = (coll: unknown, n: number): unknown => new LazySeq(() => nthnext(coll, n));

export function partitionv(n: number, ...args: unknown[]): unknown {
  return map(toVector, partition(n, ...args));
}
export function partitionv_all(n: number, ...args: unknown[]): unknown {
  return map(toVector, partition_all(n, ...args));
}

export function bounded_count(n: number, coll: unknown): number {
  if (counted_p(coll)) return count(coll);
  let i = 0;
  for (let s = seq(coll); s !== null && i < n; s = next(s)) i++;
  return i;
}

export function run_m(proc: unknown, coll: unknown): null {
  const f = toFn(proc);
  for (let s = seq(coll); s !== null; s = next(s)) f(first(s));
  return null;
}

export function update_keys(m: unknown, f: unknown): unknown {
  return rebuild(m, (out, k) => assoc(out, apply(f, listOf([k])), get(m, k)));
}
export function update_vals(m: unknown, f: unknown): unknown {
  return rebuild(m, (out, k) => assoc(out, k, apply(f, listOf([get(m, k)]))));
}
function rebuild(m: unknown, step: (out: unknown, k: unknown) => unknown): unknown {
  let out: unknown = hashMap();
  for (let s = seq(keys(m)); s !== null; s = next(s)) out = step(out, first(s));
  return out;
}

export function random_sample(prob: number, coll: unknown): unknown {
  const out: unknown[] = [];
  for (let s = seq(coll); s !== null; s = next(s)) if (Math.random() < prob) out.push(first(s));
  return listOf(out, KIND.PLAIN);
}

export function parse_boolean(s: unknown): boolean | null {
  if (typeof s !== 'string') throw new TypeError(`Expected string, got ${s === null ? 'nil' : typeof s}`);
  return s === 'true' ? true : s === 'false' ? false : null;
}
