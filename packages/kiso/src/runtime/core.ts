// Core functions — cljs.core equivalents for compiled Clojure code.
//
// These functions are used by compiled output and by the runtime itself.
// They implement Clojure semantics (truthiness, nil handling, etc.).

import { KIND, conjList, isPersistentList, isList, cons as consCell, cell as listCons, cellKind, count as listCount, EMPTY_LIST, list, listOf } from './list.js';
import { compare } from './compare.js';
import { Delay } from './delay.js';
import { isVector, PersistentVector, vector } from './vector.js';
import { setStructuralHooks } from './hash-map.js';
import { isHashMap, PersistentHashMap, hashMap as hm } from './hash-map.js';
import { isArrayMap } from './array-map.js';
import { isHashSet, PersistentHashSet, hashSet } from './hash-set.js';
import { isKeyword, setKeywordLookup, type Keyword } from './keyword.js';
import { isSymbol, type Sym } from './symbol.js';
import { equiv } from './equiv.js';
import { isRecord, recordGet, recordHas, recordAssoc } from './record.js';
import { LazySeq } from './lazy-seq.js';
import { seq, first as seqFirst, next as seqNext, IndexedSeq, seqKind } from './seq.js';
import { isSortedMap, PersistentTreeMap, EMPTY_SORTED_MAP } from './sorted-map.js';
import { isSortedSet, PersistentTreeSet, EMPTY_SORTED_SET } from './sorted-set.js';
import { findMethod, type Protocol } from './protocols.js';
import { printStr, displayStr } from './printer.js';

// -- Reduced (transducer early termination) --

export class Reduced { constructor(public readonly value: unknown) {} }
export function reduced(x: unknown): Reduced { return new Reduced(x); }
export function reduced_p(x: unknown): boolean { return x instanceof Reduced; }
export function unreduced(x: unknown): unknown { return x instanceof Reduced ? x.value : x; }
export function ensure_reduced(x: unknown): Reduced { return x instanceof Reduced ? x : new Reduced(x); }

// -- Truthiness --

export function truthy(x: unknown): boolean {
  return x !== null && x !== undefined && x !== false;
}

const isTruthy = truthy;

// -- Arithmetic --

export function add(...args: number[]): number {
  let sum = 0;
  for (let i = 0; i < args.length; i++) sum += args[i]!;
  return sum;
}

export function subtract(first: number, ...rest: number[]): number {
  if (rest.length === 0) return -first;
  let result = first;
  for (let i = 0; i < rest.length; i++) result -= rest[i]!;
  return result;
}

export function multiply(...args: number[]): number {
  let product = 1;
  for (let i = 0; i < args.length; i++) product *= args[i]!;
  return product;
}

export function divide(a: number, b: number): number {
  return a / b;
}

export function mod(a: number, b: number): number {
  // Clojure mod: result has same sign as divisor
  return ((a % b) + b) % b;
}

export function inc(n: number): number { return n + 1; }
export function dec(n: number): number { return n - 1; }

// -- Comparison --

function chain(args: number[], ok: (a: number, b: number) => boolean): boolean {
  for (let i = 0; i + 1 < args.length; i++) if (!ok(args[i]!, args[i + 1]!)) return false;
  return true;
}
export function lt(a: number, b?: number, ...r: number[]): boolean { return r.length === 0 && b !== undefined ? a < b : chain([a, ...(b === undefined ? [] : [b]), ...r], (x, y) => x < y); }
export function gt(a: number, b?: number, ...r: number[]): boolean { return r.length === 0 && b !== undefined ? a > b : chain([a, ...(b === undefined ? [] : [b]), ...r], (x, y) => x > y); }
export function lte(a: number, b?: number, ...r: number[]): boolean { return r.length === 0 && b !== undefined ? a <= b : chain([a, ...(b === undefined ? [] : [b]), ...r], (x, y) => x <= y); }
export function gte(a: number, b?: number, ...r: number[]): boolean { return r.length === 0 && b !== undefined ? a >= b : chain([a, ...(b === undefined ? [] : [b]), ...r], (x, y) => x >= y); }

export function eq(a: unknown, b: unknown): boolean {
  return equiv(a, b);
}

export function not_eq(a: unknown, b: unknown): boolean {
  return !equiv(a, b);
}

// -- Predicates --

export function nil_p(x: unknown): boolean {
  return x === null || x === undefined;
}

export function some_p(x: unknown): boolean {
  return x !== null && x !== undefined;
}

export function not(x: unknown): boolean {
  return !isTruthy(x);
}

export function zero_p(n: number): boolean { return n === 0; }
export function pos_p(n: number): boolean { return n > 0; }
export function neg_p(n: number): boolean { return n < 0; }

export function number_p(x: unknown): boolean { return typeof x === 'number'; }
export function string_p(x: unknown): boolean { return typeof x === 'string'; }
export function boolean_p(x: unknown): boolean { return typeof x === 'boolean'; }

// -- String --

export function str(...args: unknown[]): string {
  let result = '';
  for (const a of args) {
    result += displayStr(a);
  }
  return result;
}

// -- Collection operations --

export function count(coll: unknown): number {
  if (coll === null || coll === undefined) return 0;
  if (typeof coll === 'string') return coll.length;
  if (Array.isArray(coll)) return coll.length;
  if (isList(coll)) {
    const n = listCount(coll);
    if (n >= 0) return n;
    let c = 0;
    for (let q = seq(coll); q !== null; q = seqNext(q)) c++;
    return c;
  }
  if (isVector(coll)) return (coll as PersistentVector).count;
  if (isHashMap(coll)) return (coll as PersistentHashMap).count;
  if (isHashSet(coll)) return (coll as PersistentHashSet).count;
  if (isSortedMap(coll)) return (coll as PersistentTreeMap).count;
  if (isSortedSet(coll)) return (coll as PersistentTreeSet).count;
  let c = 0;
  for (let q = seq(coll); q !== null; q = seqNext(q)) c++;
  return c;
}

export function conj(coll: unknown, ...items: unknown[]): unknown {
  return keepMeta(coll, conjImpl(coll, ...items));
}

function conjImpl(coll: unknown, ...items: unknown[]): unknown {
  let result = coll;
  for (const item of items) {
    if (result === null || result === undefined) {
      result = list(item);
    } else if (isVector(result)) {
      result = (result as PersistentVector).conj(item);
    } else if (isList(result)) {
      result = conjList(item, result);
    } else if (isHashSet(result)) {
      result = (result as PersistentHashSet).conj(item);
    } else if (isSortedSet(result)) {
      result = (result as PersistentTreeSet).conj(item);
    } else if (isAssocColl(result)) {
      const m = result as any;
      if (isVector(item)) {
        result = assoc(m, nth(item, 0), nth(item, 1));
      } else if (item === null) {
        // conj nil onto a map is a no-op
      } else {
        for (let e = seq(item); e !== null; e = seqNext(e)) {
          const kv = seqFirst(e);
          result = assoc(result, nth(kv, 0), nth(kv, 1));
        }
      }
    } else if (result instanceof LazySeq || seqKind(result) !== null) {
      result = cons(item, result);
    } else {
      throw new Error(`conj not supported on ${String(result)}`);
    }
  }
  return result;
}

export function get(coll: unknown, key: unknown, notFound?: unknown): unknown {
  const defaultVal = notFound !== undefined ? notFound : null;
  if (coll === null || coll === undefined) return defaultVal;
  if (isHashMap(coll)) {
    const v = (coll as PersistentHashMap).get(key);
    return v !== undefined ? v : defaultVal;
  }
  if (isVector(coll) && typeof key === 'number') {
    const v = (coll as PersistentVector).nth(key);
    return v !== undefined ? v : defaultVal;
  }
  if ((typeof coll === 'string' || Array.isArray(coll)) && typeof key === 'number') {
    const v = coll[Math.trunc(key)];
    return v !== undefined ? v : defaultVal;
  }
  if (isHashSet(coll)) {
    return (coll as PersistentHashSet).has(key) ? key : defaultVal;
  }
  if (isSortedMap(coll)) {
    const v = (coll as PersistentTreeMap).get(key);
    return v !== undefined ? v : defaultVal;
  }
  if (isSortedSet(coll)) {
    return (coll as PersistentTreeSet).has(key) ? key : defaultVal;
  }
  if (isRecord(coll)) {
    const v = recordGet(coll, key);
    return v !== undefined ? v : defaultVal;
  }
  return defaultVal;
}

setKeywordLookup((coll, key, notFound) => get(coll, key, notFound));

export function contains_p(coll: unknown, key: unknown): boolean {
  if (coll === null || coll === undefined) return false;
  if (isHashMap(coll)) return (coll as PersistentHashMap).get(key) !== undefined;
  if (isHashSet(coll)) return (coll as PersistentHashSet).has(key);
  if (isVector(coll) && typeof key === 'number') {
    return key >= 0 && key < (coll as PersistentVector).count;
  }
  if ((typeof coll === 'string' || Array.isArray(coll)) && typeof key === 'number') {
    return key >= 0 && key < coll.length;
  }
  if (isSortedMap(coll)) return (coll as PersistentTreeMap).get(key) !== undefined;
  if (isSortedSet(coll)) return (coll as PersistentTreeSet).has(key);
  if (isRecord(coll)) return recordHas(coll, key);
  return false;
}

const LONG_RE = /^[+-]?\d+$/;
const DOUBLE_RE = /^[+-]?(NaN|Infinity|(\d+\.?\d*|\.\d+)([eE][+-]?\d+)?)$/;
export function parse_long(s: unknown): number | null {
  if (typeof s !== 'string') throw new TypeError(`Expected string, got ${s === null ? 'nil' : typeof s}`);
  return LONG_RE.test(s) ? parseInt(s, 10) : null;
}
export function parse_double(s: unknown): number | null {
  if (typeof s !== 'string') throw new TypeError(`Expected string, got ${s === null ? 'nil' : typeof s}`);
  return DOUBLE_RE.test(s) ? parseFloat(s) : null;
}

export function subs(s: unknown, start: unknown, end?: unknown): string {
  const str = s as string;
  const startIdx = start as number;
  return end !== undefined ? str.substring(startIdx, end as number) : str.substring(startIdx);
}

export function assoc(coll: unknown, key: unknown, val: unknown, ...kvs: unknown[]): unknown {
  if (kvs.length % 2 !== 0) throw new Error('assoc expects an even number of arguments after the collection');
  let out = assocImpl(coll, key, val);
  for (let i = 0; i < kvs.length; i += 2) out = assocImpl(out, kvs[i], kvs[i + 1]);
  return keepMeta(coll, out);
}

function assocImpl(coll: unknown, key: unknown, val: unknown): unknown {
  if (isHashMap(coll)) {
    return (coll as PersistentHashMap).assoc(key, val);
  }
  if (isVector(coll) && typeof key === 'number') {
    const v = coll as PersistentVector;
    return key === v.count ? v.conj(val) : v.assocN(key, val);
  }
  if (isSortedMap(coll)) {
    return (coll as PersistentTreeMap).assoc(key, val);
  }
  if (isRecord(coll)) return recordAssoc(coll, key, val);
  throw new Error('assoc not supported on this type');
}

export function dissoc(coll: unknown, ...keys: unknown[]): unknown {
  return keepMeta(coll, dissocImpl(coll, ...keys));
}

function dissocImpl(coll: unknown, ...keys: unknown[]): unknown {
  if (isSortedMap(coll)) {
    let m = coll as PersistentTreeMap;
    for (const k of keys) { m = m.dissoc(k); }
    return m;
  }
  if (!isHashMap(coll)) throw new Error('dissoc requires a map');
  let m = coll as PersistentHashMap;
  for (const k of keys) {
    m = m.dissoc(k);
  }
  return m;
}

// -- Higher-order --

export function map(f_: unknown, ...args: unknown[]): unknown {
  const f = toFn(f_);
  if (args.length === 0) {
    return (rf: Function) => (...rfArgs: unknown[]) => {
      if (rfArgs.length <= 1) return rf(...rfArgs);
      return rf(rfArgs[0], f(rfArgs[1]));
    };
  }
  if (args.length === 1) {
    const step1 = (c: unknown): unknown => new LazySeq(() => {
      const sq = seq(c);
      return sq === null ? null : listCons(f(seqFirst(sq)), step1(seqNext(sq)) as any);
    });
    return step1(args[0]);
  }
  const stepN = (cs: unknown[]): unknown => new LazySeq(() => {
    const ss = cs.map((c) => seq(c));
    if (ss.some((x) => x === null)) return null;
    return listCons(f(...ss.map((x) => seqFirst(x))), stepN(ss.map((x) => seqNext(x))) as any);
  });
  return stepN(args);
}

export function filter(pred_: unknown, ...args: unknown[]): unknown {
  const pred = toFn(pred_);
  if (args.length === 0) {
    return (rf: Function) => (...rfArgs: unknown[]) => {
      if (rfArgs.length <= 1) return rf(...rfArgs);
      return isTruthy(pred(rfArgs[1])) ? rf(rfArgs[0], rfArgs[1]) : rfArgs[0];
    };
  }
  const step = (c: unknown): unknown => new LazySeq(() => {
    for (let sq = seq(c); sq !== null; sq = seqNext(sq)) {
      const v = seqFirst(sq);
      if (isTruthy(pred(v))) return listCons(v, step(seqNext(sq)) as any);
    }
    return null;
  });
  return step(args[0]);
}

export function reduce(f: (...args: unknown[]) => unknown, ...args: unknown[]): unknown {
  let init: unknown;
  let coll: unknown;
  if (args.length === 2) {
    init = args[0];
    coll = args[1];
  } else {
    coll = args[0];
    const s = seq(coll);
    if (s === null) return f();
    init = seqFirst(s);
    coll = seqNext(s);
  }

  let acc = init;
  let s = seq(coll);
  while (s !== null) {
    acc = f(acc, seqFirst(s));
    if (acc instanceof Reduced) return acc.value;
    s = seqNext(s);
  }
  return acc;
}

export function completing(f: Function, cf?: Function): Function {
  const complete = cf ?? identity;
  return (...args: unknown[]) => {
    if (args.length === 0) return f();
    if (args.length === 1) return complete(args[0]);
    return f(args[0], args[1]);
  };
}

export function transduce(xform: Function, f: Function, ...rest: unknown[]): unknown {
  const rf = completing(f);
  const xf = xform(rf);
  let init: unknown, coll: unknown;
  if (rest.length === 2) { init = rest[0]; coll = rest[1]; }
  else { coll = rest[0]; init = (rf as Function)(); }
  let acc = init;
  let s = seq(coll);
  while (s !== null) {
    acc = xf(acc, seqFirst(s));
    if (acc instanceof Reduced) { acc = acc.value; break; }
    s = seqNext(s);
  }
  return xf(acc);
}

export function apply(f: unknown, ...args: unknown[]): unknown {
  const arr = args.slice(0, -1);
  let s = args.length > 0 ? seq(args[args.length - 1]) : null;
  while (s !== null) {
    arr.push(seqFirst(s));
    s = seqNext(s);
  }
  return toFn(f)(...arr);
}

export function cons(x: unknown, coll: unknown): unknown {
  if (coll === null || coll === undefined) return consCell(x, null);
  if (isList(coll)) return consCell(x, coll as any);
  return consCell(x, (coll instanceof LazySeq ? coll : (seq(coll) ?? EMPTY_LIST)) as any);
}

// -- Function utilities --

export function identity(x: unknown): unknown { return x; }

export function constantly(x: unknown): (...args: unknown[]) => unknown {
  return () => x;
}

export function comp(...fns: ((...args: unknown[]) => unknown)[]): (...args: unknown[]) => unknown {
  if (fns.length === 0) return identity;
  if (fns.length === 1) return fns[0]!;
  return (...args: unknown[]) => {
    let result = fns[fns.length - 1]!(...args);
    for (let i = fns.length - 2; i >= 0; i--) {
      result = fns[i]!(result);
    }
    return result;
  };
}

export function partial(f: (...args: unknown[]) => unknown, ...bound: unknown[]): (...args: unknown[]) => unknown {
  return (...args: unknown[]) => f(...bound, ...args);
}

/** Return the name part of a keyword, symbol, or string. */
export function name(x: unknown): string {
  if (typeof x === 'string') return x;
  if (isKeyword(x)) return (x as Keyword).name;
  if (isSymbol(x)) return (x as Sym).name;
  throw new Error(`name: unsupported type ${typeof x}`);
}

// -- Map operations --

export function get_in(m: unknown, ks: unknown, notFound?: unknown): unknown {
  let result = m;
  let s = seq(ks);
  while (s !== null) {
    result = get(result, seqFirst(s));
    if (result === null || result === undefined) {
      return s !== null && seqNext(s) !== null ? (notFound !== undefined ? notFound : null) : (result === null && notFound !== undefined ? notFound : result);
    }
    s = seqNext(s);
  }
  return result;
}

export function assoc_in(m: unknown, ks: unknown, v: unknown): unknown {
  return keepMeta(m, assoc_inImpl(m, ks, v));
}

function assoc_inImpl(m: unknown, ks: unknown, v: unknown): unknown {
  const arr: unknown[] = [];
  let s = seq(ks);
  while (s !== null) { arr.push(seqFirst(s)); s = seqNext(s); }
  if (arr.length === 1) return assoc(m ?? hm(), arr[0], v);
  return assoc(m ?? hm(), arr[0], assoc_in(get(m, arr[0]), vector(...arr.slice(1)), v));
}

export function update(m: unknown, k: unknown, f: (...args: unknown[]) => unknown, ...args: unknown[]): unknown {
  return keepMeta(m, updateImpl(m, k, f, ...args));
}

function updateImpl(m: unknown, k: unknown, f: (...args: unknown[]) => unknown, ...args: unknown[]): unknown {
  return assoc(m, k, f(get(m, k), ...args));
}

export function update_in(m: unknown, ks: unknown, f: (...args: unknown[]) => unknown, ...args: unknown[]): unknown {
  return keepMeta(m, update_inImpl(m, ks, f, ...args));
}

function update_inImpl(m: unknown, ks: unknown, f: (...args: unknown[]) => unknown, ...args: unknown[]): unknown {
  const arr: unknown[] = [];
  let s = seq(ks);
  while (s !== null) { arr.push(seqFirst(s)); s = seqNext(s); }
  if (arr.length === 1) return update(m, arr[0], f, ...args);
  return assoc(m ?? hm(), arr[0], update_in(get(m, arr[0]), vector(...arr.slice(1)), f, ...args));
}

export function keys(m: unknown): unknown { return entryParts(m, 0, 'keys'); }
export function vals(m: unknown): unknown { return entryParts(m, 1, 'vals'); }

// Accepts maps and any seqable of entries, such as a filtered map.
function entryParts(m: unknown, i: number, op: string): unknown {
  const out: unknown[] = [];
  for (let s = seq(m); s !== null; s = seqNext(s)) {
    const e = seqFirst(s);
    if (!isVector(e) || (e as PersistentVector).count !== 2) throw new Error(`${op} expects map entries, got ${String(e)}`);
    out.push((e as PersistentVector).nth(i));
  }
  return out.length === 0 ? null : listOf(out);
}

export function merge(...maps: unknown[]): unknown {
  return keepMeta(maps[0], mergeImpl(...maps));
}

function mergeImpl(...maps: unknown[]): unknown {
  let result: PersistentHashMap | null = null;
  for (const m of maps) {
    if (m === null || m === undefined) continue;
    if (result === null) { result = m as PersistentHashMap; continue; }
    (m as PersistentHashMap).forEach((k, v) => { result = result!.assoc(k, v); });
  }
  return result;
}

export function select_keys(m: unknown, ks: unknown): unknown {
  let result = hm();
  let s = seq(ks);
  while (s !== null) {
    const k = seqFirst(s);
    const v = get(m, k);
    if (v !== null || (isHashMap(m) && (m as PersistentHashMap).has(k))) {
      result = result.assoc(k, v);
    }
    s = seqNext(s);
  }
  return result;
}

export function find(m: unknown, k: unknown): unknown {
  if (!isHashMap(m)) return null;
  const hm = m as PersistentHashMap;
  if (!hm.has(k)) return null;
  return vector(k, hm.get(k));
}

// -- Numeric --

export function max(...args: number[]): number { return Math.max(...args); }
export function min(...args: number[]): number { return Math.min(...args); }
export function abs(n: number): number { return Math.abs(n); }
export function even_p(n: number): boolean { return n % 2 === 0; }
export function odd_p(n: number): boolean { return n % 2 !== 0; }
export function rem(a: number, b: number): number { return a % b; }
export function rand(): number { return Math.random(); }
export function rand_int(n: number): number { return Math.floor(Math.random() * n); }

// -- Seq operations --

export function take(n_: unknown, ...args: unknown[]): unknown {
  const n = n_ as number;
  if (args.length === 0) {
    return (rf: Function) => {
      let left = n;
      return (...rfArgs: unknown[]) => {
        if (rfArgs.length <= 1) return rf(...rfArgs);
        if (left > 0) {
          left--;
          const r = rf(rfArgs[0], rfArgs[1]);
          return left === 0 ? ensure_reduced(r) : r;
        }
        return rfArgs[0];
      };
    };
  }
  const step = (c: unknown, k: number): unknown => new LazySeq(() => {
    if (k <= 0) return null;
    const sq = seq(c);
    return sq === null ? null : listCons(seqFirst(sq), step(seqNext(sq), k - 1) as any);
  });
  return step(args[0], n);
}

export function drop(n: number, coll: unknown): unknown {
  return new LazySeq(() => {
    let sq = seq(coll);
    for (let i = 0; sq !== null && i < n; i++) sq = seqNext(sq);
    return sq;
  });
}

export function take_while(pred_: unknown, coll: unknown): unknown {
  const pred = toFn(pred_);
  const step = (c: unknown): unknown => new LazySeq(() => {
    const sq = seq(c);
    if (sq === null || !isTruthy(pred(seqFirst(sq)))) return null;
    return listCons(seqFirst(sq), step(seqNext(sq)) as any);
  });
  return step(coll);
}

export function drop_while(pred_: unknown, coll: unknown): unknown {
  const pred = toFn(pred_);
  return new LazySeq(() => {
    let sq = seq(coll);
    while (sq !== null && isTruthy(pred(seqFirst(sq)))) sq = seqNext(sq);
    return sq;
  });
}

export function some(pred_: unknown, coll: unknown): unknown {
  const pred = toFn(pred_);
  let s = seq(coll);
  while (s !== null) {
    const result = pred(seqFirst(s));
    if (isTruthy(result)) return result;
    s = seqNext(s);
  }
  return null;
}

export function every_p(pred_: unknown, coll: unknown): boolean {
  const pred = toFn(pred_);
  let s = seq(coll);
  while (s !== null) {
    if (!isTruthy(pred(seqFirst(s)))) return false;
    s = seqNext(s);
  }
  return true;
}

export function not_every_p(pred_: unknown, coll: unknown): boolean {
  return !every_p(pred_, coll);
}

export function not_any_p(pred_: unknown, coll: unknown): boolean {
  return !some(pred_, coll);
}

/** Adapt a Clojure comparator (number- or boolean-returning) to a JS sort comparator. */
export function comparator(c: unknown): (a: unknown, b: unknown) => number {
  const f = toFn(c);
  return (a, b) => {
    const r = f(a, b);
    if (typeof r === 'boolean') return r ? -1 : (f(b, a) ? 1 : 0);
    return r as number;
  };
}

export function sort(...args: unknown[]): unknown {
  const cmp = args.length === 1 ? compare : comparator(args[0]);
  const coll = args[args.length - 1];
  const arr: unknown[] = [];
  let s = seq(coll);
  while (s !== null) { arr.push(seqFirst(s)); s = seqNext(s); }
  arr.sort(cmp);
  return listOf(arr, KIND.INDEXED);
}

export function sort_by(keyfn_: unknown, ...args: unknown[]): unknown {
  const keyfn = toFn(keyfn_);
  const cmp = args.length === 1 ? compare : comparator(args[0]);
  const coll = args[args.length - 1];
  const arr: unknown[] = [];
  let s = seq(coll);
  while (s !== null) { arr.push(seqFirst(s)); s = seqNext(s); }
  arr.sort((a, b) => cmp(keyfn(a), keyfn(b)));
  return listOf(arr, KIND.INDEXED);
}

export function reverse(coll: unknown): unknown {
  const arr: unknown[] = [];
  let s = seq(coll);
  while (s !== null) { arr.push(seqFirst(s)); s = seqNext(s); }
  arr.reverse();
  return listOf(arr, reversible_p(coll) ? KIND.COUNTED : KIND.LIST);
}

export function range(...args: number[]): unknown {
  let start = 0, end: number, step = 1;
  if (args.length === 0 || (args.length >= 2 && args[1] === Infinity)) {
    const from = args.length === 0 ? 0 : args[0]!;
    const by = args.length === 3 ? args[2]! : 1;
    const gen = (i: number): unknown => new LazySeq(() => listCons(i, gen(i + by) as any));
    return gen(from);
  }
  if (args.length === 1) { end = args[0]!; }
  else if (args.length === 2) { start = args[0]!; end = args[1]!; }
  else { start = args[0]!; end = args[1]!; step = args[2]!; }
  const result: number[] = [];
  if (step > 0) { for (let i = start; i < end; i += step) result.push(i); }
  else if (step < 0) { for (let i = start; i > end; i += step) result.push(i); }
  return listOf(result, KIND.RANGE);
}

export function repeat(n: unknown, x?: unknown): unknown {
  if (x === undefined) {
    const gen = (): unknown => new LazySeq(() => listCons(n, gen() as any));
    return gen();
  }
  const result: unknown[] = [];
  for (let i = 0; i < (n as number); i++) result.push(x);
  return listOf(result);
}

export function repeatedly(n: unknown, f?: () => unknown): unknown {
  if (f === undefined) {
    const g = n as () => unknown;
    const gen = (): unknown => new LazySeq(() => listCons(g(), gen() as any));
    return gen();
  }
  const result: unknown[] = [];
  for (let i = 0; i < (n as number); i++) result.push(f());
  return listOf(result);
}

export function group_by(f_: unknown, coll: unknown): unknown {
  const f = toFn(f_);
  let result = hm();
  let s = seq(coll);
  while (s !== null) {
    const v = seqFirst(s);
    const k = f(v);
    const existing = result.get(k);
    const group = existing !== undefined ? (existing as PersistentVector).conj(v) : vector(v);
    result = result.assoc(k, group);
    s = seqNext(s);
  }
  return result;
}

export function frequencies(coll: unknown): unknown {
  let result = hm();
  let s = seq(coll);
  while (s !== null) {
    const v = seqFirst(s);
    const existing = result.get(v);
    result = result.assoc(v, (existing !== undefined ? (existing as number) : 0) + 1);
    s = seqNext(s);
  }
  return result;
}

// -- Predicates --

export function fn_p(x: unknown): boolean { return typeof x === 'function' && !isKeyword(x); }
export function integer_p(x: unknown): boolean { return typeof x === 'number' && Number.isInteger(x); }

const isAssocColl = (x: unknown): boolean => isHashMap(x) || isArrayMap(x) || isSortedMap(x) || isRecord(x);
export function coll_p(x: unknown): boolean {
  return sequential_p(x) || isAssocColl(x) || isHashSet(x) || isSortedSet(x);
}
export function sequential_p(x: unknown): boolean { return isVector(x) || x instanceof LazySeq || seqKind(x) !== null; }
export function seqable_p(x: unknown): boolean {
  return x === null || x === undefined || typeof x === 'string' || coll_p(x)
    || (typeof x === 'object' && Symbol.iterator in x);
}
export function associative_p(x: unknown): boolean { return isVector(x) || isAssocColl(x); }
export function identical_p(a: unknown, b: unknown): boolean { return a === b; }

// -- Higher-order --

export function complement(f: (...args: unknown[]) => unknown): (...args: unknown[]) => boolean {
  return (...args: unknown[]) => !isTruthy(f(...args));
}

export function juxt(...fns: ((...args: unknown[]) => unknown)[]): (...args: unknown[]) => unknown {
  return (...args: unknown[]) => vector(...fns.map(f => f(...args)));
}

export function every_pred(...preds: ((...args: unknown[]) => unknown)[]): (...args: unknown[]) => boolean {
  return (...args: unknown[]) => {
    for (const p of preds) {
      for (const a of args) {
        if (!isTruthy(p(a))) return false;
      }
    }
    return true;
  };
}

export function some_fn(...preds: ((...args: unknown[]) => unknown)[]): (...args: unknown[]) => unknown {
  return (...args: unknown[]) => {
    for (const p of preds) {
      for (const a of args) {
        const result = p(a);
        if (isTruthy(result)) return result;
      }
    }
    return null;
  };
}

export function memoize(f: (...args: unknown[]) => unknown): (...args: unknown[]) => unknown {
  const cache = new Map<string, unknown>();
  return (...args: unknown[]) => {
    const key = JSON.stringify(args);
    if (cache.has(key)) return cache.get(key);
    const result = f(...args);
    cache.set(key, result);
    return result;
  };
}

// -- Printing --

// Output capture for with-out-str: while active, print functions append here instead of writing.
const outCapture: string[][] = [];
function emitOut(s: string, newline: boolean): boolean {
  const top = outCapture[outCapture.length - 1];
  if (!top) return false;
  top.push(newline ? s + '\n' : s);
  return true;
}

/** Runs f with all print output captured; returns the captured text. */
export function capture_out(f: () => unknown): string {
  const buf: string[] = [];
  outCapture.push(buf);
  try {
    f();
  } finally {
    outCapture.pop();
  }
  return buf.join('');
}

export function println(...args: unknown[]): void {
  const s = args.map((a) => printStr(a, false)).join(' ');
  if (!emitOut(s, true)) console.log(s);
}

export function print_fn(...args: unknown[]): void {
  // In browser/Node, use process.stdout if available, else console.log without newline
  const s = args.map((a) => printStr(a, false)).join(' ');
  if (emitOut(s, false)) return;
  if (typeof process !== 'undefined' && process.stdout) {
    process.stdout.write(s);
  } else {
    console.log(s);
  }
}

// -- Collection access --

export function nth(coll: unknown, index: number, notFound?: unknown): unknown {
  if (coll == null) {
    if (notFound !== undefined) return notFound;
    return null;
  }
  if (isVector(coll)) {
    const v = coll as PersistentVector;
    if (index >= 0 && index < v.count) return v.nth(index);
    if (notFound !== undefined) return notFound;
    throw new Error('Index out of bounds');
  }
  if (Array.isArray(coll)) {
    if (index >= 0 && index < coll.length) return coll[index];
    if (notFound !== undefined) return notFound;
    throw new Error('Index out of bounds');
  }
  if (typeof coll === 'string') {
    if (index >= 0 && index < coll.length) return coll.charAt(index);
    if (notFound !== undefined) return notFound;
    throw new Error('Index out of bounds');
  }
  if (!sequential_p(coll)) throw new Error(`nth not supported on ${String(coll)}`);
  let s = seq(coll);
  for (let i = 0; i < index; i++) {
    if (s === null) {
      if (notFound !== undefined) return notFound;
      throw new Error('Index out of bounds');
    }
    s = seqNext(s);
  }
  if (s === null) {
    if (notFound !== undefined) return notFound;
    throw new Error('Index out of bounds');
  }
  return seqFirst(s);
}

export function second(coll: unknown): unknown {
  const s = seq(coll);
  if (s === null) return null;
  const n = seqNext(s);
  return n === null ? null : seqFirst(n);
}

export function last(coll: unknown): unknown {
  let s = seq(coll);
  if (s === null) return null;
  let result: unknown = null;
  while (s !== null) { result = seqFirst(s); s = seqNext(s); }
  return result;
}

export function butlast(coll: unknown): unknown {
  const arr: unknown[] = [];
  let s = seq(coll);
  if (s === null) return null;
  let next = seqNext(s);
  while (next !== null) { arr.push(seqFirst(s)!); s = next; next = seqNext(s); }
  return arr.length === 0 ? null : listOf(arr, KIND.INDEXED);
}

export function peek(coll: unknown): unknown {
  if (isVector(coll)) return (coll as PersistentVector).count > 0 ? (coll as PersistentVector).nth((coll as PersistentVector).count - 1) : null;
  if (isPersistentList(coll)) return seqFirst(coll);
  if (coll === null || coll === undefined) return null;
  throw new Error(`peek not supported on ${String(coll)}`);
}

export function pop(coll: unknown): unknown {
  if (coll === null || coll === undefined) return null;
  return keepMeta(coll, popImpl(coll));
}

function popImpl(coll: unknown): unknown {
  if (isVector(coll)) return (coll as PersistentVector).pop();
  if (isPersistentList(coll)) {
    if (coll === EMPTY_LIST || listCount(coll as any) === 0) throw new Error("Can't pop empty list");
    return (coll as any)._rest;
  }
  throw new Error('pop not supported on this type');
}

export function subvec(v: unknown, start: number, end?: number): unknown {
  const vec = v as PersistentVector;
  const e = end !== undefined ? end : vec.count;
  const result: unknown[] = [];
  for (let i = start; i < e; i++) result.push(vec.nth(i));
  return vector(...result);
}

export function not_empty(coll: unknown): unknown {
  if (coll === null || coll === undefined) return null;
  return count(coll) === 0 ? null : coll;
}

export function empty_p(coll: unknown): boolean {
  return !seq(coll);
}

export function concat(...colls: unknown[]): unknown {
  const step = (i: number, c: unknown): unknown => new LazySeq(() => {
    let sq = seq(c);
    let k = i;
    while (sq === null && k + 1 < colls.length) { k++; sq = seq(colls[k]); }
    if (sq === null) return null;
    return listCons(seqFirst(sq), step(k, seqNext(sq)) as any);
  });
  return colls.length === 0 ? EMPTY_LIST : step(0, colls[0]);
}

// -- Seq operations batch 2 --

export function mapcat(f_: unknown, ...colls: unknown[]): unknown {
  const mapped = map(f_, ...colls);
  const step = (c: unknown, inner: unknown): unknown => new LazySeq(() => {
    let sq = seq(inner);
    let outer = c;
    while (sq === null) {
      const o = seq(outer);
      if (o === null) return null;
      sq = seq(seqFirst(o));
      outer = seqNext(o);
    }
    return listCons(seqFirst(sq), step(outer, seqNext(sq)) as any);
  });
  return step(mapped, null);
}

export function map_indexed(f_: unknown, coll: unknown): unknown {
  const f = toFn(f_);
  const step = (c: unknown, i: number): unknown => new LazySeq(() => {
    const sq = seq(c);
    return sq === null ? null : listCons(f(i, seqFirst(sq)), step(seqNext(sq), i + 1) as any);
  });
  return step(coll, 0);
}

export function remove(pred_: unknown, coll: unknown): unknown {
  const pred = toFn(pred_);
  return filter((x: unknown) => !isTruthy(pred(x)), coll);
}

export function keep(f_: unknown, coll: unknown): unknown {
  const f = toFn(f_);
  const step = (c: unknown): unknown => new LazySeq(() => {
    for (let sq = seq(c); sq !== null; sq = seqNext(sq)) {
      const v = f(seqFirst(sq));
      if (v !== null && v !== undefined) return listCons(v, step(seqNext(sq)) as any);
    }
    return null;
  });
  return step(coll);
}

export function flatten(coll: unknown): unknown {
  const result: unknown[] = [];
  function walk(x: unknown): void {
    if (x === null || x === undefined) return;
    if (isVector(x) || isList(x)) {
      let s = seq(x);
      while (s !== null) { walk(seqFirst(s)); s = seqNext(s); }
    } else {
      result.push(x);
    }
  }
  let s = seq(coll);
  while (s !== null) { walk(seqFirst(s)); s = seqNext(s); }
  return listOf(result);
}

export function distinct(coll: unknown): unknown {
  const step = (c: unknown, seen: PersistentHashSet): unknown => new LazySeq(() => {
    // CLJS destructures with `nth`, so unordered collections are an error
    if (isAssocColl(c) || isHashSet(c) || isSortedSet(c)) throw new Error(`nth not supported on ${String(c)}`);
    for (let sq = seq(c); sq !== null; sq = seqNext(sq)) {
      const v = seqFirst(sq);
      if (!seen.has(v)) return listCons(v, step(seqNext(sq), seen.conj(v)) as any);
    }
    return null;
  });
  return step(coll, hashSet());
}

export function dedupe(coll: unknown): unknown {
  const result: unknown[] = [];
  let prev: unknown = undefined;
  let s = seq(coll);
  while (s !== null) {
    const v = seqFirst(s);
    if (!equiv(v, prev)) { result.push(v); prev = v; }
    s = seqNext(s);
  }
  return listOf(result);
}

export function interleave(...colls: unknown[]): unknown {
  const step = (cs: unknown[]): unknown => new LazySeq(() => {
    const ss = cs.map((c) => seq(c));
    if (ss.length === 0 || ss.some((x) => x === null)) return null;
    const items = ss.map((x) => seqFirst(x));
    const tail = step(ss.map((x) => seqNext(x)));
    let out: unknown = tail;
    for (let i = items.length - 1; i >= 0; i--) out = listCons(items[i], out as any);
    return out;
  });
  return step(colls);
}

export function interpose(sep: unknown, coll: unknown): unknown {
  const result: unknown[] = [];
  let s = seq(coll);
  let isFirst = true;
  while (s !== null) {
    if (!isFirst) result.push(sep);
    result.push(seqFirst(s));
    isFirst = false;
    s = seqNext(s);
  }
  return listOf(result);
}

// (partition n coll), (partition n step coll), (partition n step pad coll)
export function partition(n: number, ...args: unknown[]): unknown {
  const step = args.length > 1 ? args[0] as number : n;
  return partitionSeq(n, step, args[args.length - 1], (part) =>
    args.length > 2 ? listOf([...part, ...takeArray(n - part.length, seq(args[1]))]) : null);
}

export function partition_all(n: number, ...args: unknown[]): unknown {
  const step = args.length > 1 ? args[0] as number : n;
  return partitionSeq(n, step, args[args.length - 1], (part) => listOf(part), true);
}

function takeArray(n: number, s: unknown): unknown[] {
  const out: unknown[] = [];
  for (let q = s; q !== null && out.length < n; q = seqNext(q)) out.push(seqFirst(q));
  return out;
}

/** Lazy windows of `n`; `short` builds the final incomplete one, after which only partition-all goes on. */
function partitionSeq(n: number, step: number, coll: unknown, short: (part: unknown[]) => unknown, keepGoing = false): unknown {
  return new LazySeq(() => {
    const s = seq(coll);
    if (s === null) return null;
    const part = takeArray(n, s);
    const advance = () => {
      let rest: unknown = s;
      for (let i = 0; i < step && rest !== null; i++) rest = seqNext(rest);
      return partitionSeq(n, step, rest, short, keepGoing);
    };
    if (part.length === n) return listCons(listOf(part), advance() as any);
    const last = short(part);
    return last === null ? null : listCons(last, (keepGoing ? advance() : EMPTY_LIST) as any);
  });
}

export function partition_by(f_: unknown, coll: unknown): unknown {
  const f = toFn(f_);
  const result: unknown[] = [];
  let current: unknown[] = [];
  let currentKey: unknown = undefined;
  let isFirst = true;
  let s = seq(coll);
  while (s !== null) {
    const v = seqFirst(s);
    const key = f(v);
    if (isFirst || equiv(key, currentKey)) {
      current.push(v);
    } else {
      result.push(listOf(current));
      current = [v];
    }
    currentKey = key;
    isFirst = false;
    s = seqNext(s);
  }
  if (current.length > 0) result.push(listOf(current));
  return listOf(result);
}

export function merge_with(f: (...args: unknown[]) => unknown, ...maps: unknown[]): unknown {
  let result: PersistentHashMap | null = null;
  for (const m of maps) {
    if (m === null || m === undefined) continue;
    if (result === null) { result = m as PersistentHashMap; continue; }
    const r = result;
    (m as PersistentHashMap).forEach((k, v) => {
      const existing = r.get(k);
      result = result!.assoc(k, existing !== undefined ? f(existing, v) : v);
    });
  }
  return result;
}

export function zipmap(ks: unknown, vs: unknown): unknown {
  let result = hm();
  let sk = seq(ks), sv = seq(vs);
  while (sk !== null && sv !== null) {
    result = result.assoc(seqFirst(sk), seqFirst(sv));
    sk = seqNext(sk);
    sv = seqNext(sv);
  }
  return result;
}

export function reduce_kv(f: (acc: unknown, k: unknown, v: unknown) => unknown, init: unknown, coll: unknown): unknown {
  let acc = init;
  if (isHashMap(coll)) {
    (coll as PersistentHashMap).forEach((k, v) => { acc = f(acc, k, v); });
  }
  return acc;
}

// -- Regex --

function reResult(m: RegExpMatchArray | RegExpExecArray): unknown {
  return m.length === 1 ? m[0] : vector(...m);
}

export function re_find(re: RegExp, s: string): unknown {
  const m = new RegExp(re.source, re.flags.replace(/[gy]/g, '')).exec(s);
  return m ? reResult(m) : null;
}

export function re_matches(re: RegExp, s: string): unknown {
  const m = new RegExp(`^(?:${re.source})$`, re.flags.replace(/[gy]/g, '')).exec(s);
  return m ? reResult(m) : null;
}

export function re_seq(re: RegExp, s: string): unknown {
  const matches: unknown[] = [];
  const r = new RegExp(re.source, re.flags.includes('g') ? re.flags : re.flags + 'g');
  let m: RegExpExecArray | null;
  while ((m = r.exec(s)) !== null) {
    matches.push(reResult(m));
    if (m[0] === '') r.lastIndex++;
  }
  return matches.length === 0 ? null : listOf(matches);
}

// -- Misc --

export function fnil(f: (...args: unknown[]) => unknown, ...defaults: unknown[]): (...args: unknown[]) => unknown {
  return (...args: unknown[]) => {
    const fixed = args.map((a, i) => (a === null || a === undefined) && i < defaults.length ? defaults[i] : a);
    return f(...fixed);
  };
}

export function trampoline(f: (...args: unknown[]) => unknown, ...args: unknown[]): unknown {
  let result = f(...args);
  while (typeof result === 'function') {
    result = (result as () => unknown)();
  }
  return result;
}

// -- Batch 3: Navigation helpers --

export function ffirst(coll: unknown): unknown {
  return seqFirst(seqFirst(seq(coll) as any) as any);
}

export function fnext(coll: unknown): unknown {
  return second(coll);
}

export function nfirst(coll: unknown): unknown {
  const s = seq(coll);
  return s === null ? null : seqNext(seqFirst(s) as any);
}

export function nnext(coll: unknown): unknown {
  const s = seq(coll);
  if (s === null) return null;
  const n = seqNext(s);
  return n === null ? null : seqNext(n);
}

export function take_last(n: number, coll: unknown): unknown {
  const arr: unknown[] = [];
  let s = seq(coll);
  while (s !== null) { arr.push(seqFirst(s)); s = seqNext(s); }
  return listOf(arr.slice(Math.max(0, arr.length - n)));
}

export function take_nth(n: number, coll: unknown): unknown {
  const step = (c: unknown): unknown => new LazySeq(() => {
    const sq = seq(c);
    if (sq === null) return null;
    let rest: unknown = sq;
    for (let i = 0; i < n && rest !== null; i++) rest = seqNext(rest);
    return listCons(seqFirst(sq), step(rest) as any);
  });
  return step(coll);
}

export function drop_last(n: number, coll: unknown): unknown {
  const arr: unknown[] = [];
  let s = seq(coll);
  while (s !== null) { arr.push(seqFirst(s)); s = seqNext(s); }
  return listOf(arr.slice(0, Math.max(0, arr.length - n)));
}

export function keep_indexed(f_: unknown, coll: unknown): unknown {
  const f = toFn(f_);
  const result: unknown[] = [];
  let s = seq(coll);
  let i = 0;
  while (s !== null) {
    const v = f(i++, seqFirst(s));
    if (v !== null && v !== undefined) result.push(v);
    s = seqNext(s);
  }
  return listOf(result);
}

export function reductions(f: (...args: unknown[]) => unknown, ...rest: unknown[]): unknown {
  let init: unknown, coll: unknown;
  if (rest.length === 1) {
    const s0 = seq(rest[0]);
    if (s0 === null) return listOf([f()]);
    init = seqFirst(s0);
    coll = seqNext(s0);
  } else { init = rest[0]; coll = rest[1]; }
  f = toFn(f);
  const result: unknown[] = [init];
  let acc = init;
  let s = seq(coll);
  while (s !== null) {
    acc = f(acc, seqFirst(s));
    result.push(acc);
    s = seqNext(s);
  }
  return listOf(result);
}

// -- Lazy generators (finite take required) --


export function iterate(f: (x: unknown) => unknown, x: unknown): unknown {
  function gen(val: unknown): unknown {
    return new LazySeq(() => {
      const nextVal = f(val);
      return listCons(val, gen(nextVal) as any);
    });
  }
  return gen(x);
}

export function cycle(coll: unknown): unknown {
  const arr: unknown[] = [];
  let s = seq(coll);
  while (s !== null) { arr.push(seqFirst(s)); s = seqNext(s); }
  if (arr.length === 0) return EMPTY_LIST;
  let i = 0;
  function gen(): unknown {
    return new LazySeq(() => {
      const v = arr[i % arr.length];
      i++;
      return listCons(v, gen() as any);
    });
  }
  return gen();
}

export function doall(coll: unknown): unknown {
  let s = seq(coll);
  const result: unknown[] = [];
  while (s !== null) { result.push(seqFirst(s)); s = seqNext(s); }
  return listOf(result);
}

export function dorun(coll: unknown): null {
  let s = seq(coll);
  while (s !== null) { s = seqNext(s); }
  return null;
}

// -- empty / set --

export function empty(coll: unknown): unknown {
  return keepMeta(coll, emptyImpl(coll));
}

function emptyImpl(coll: unknown): unknown {
  if (isVector(coll)) return vector();
  if (coll instanceof LazySeq || seqKind(coll) !== null) return EMPTY_LIST;
  if (isHashMap(coll)) return hm();
  if (isHashSet(coll)) return new (Object.getPrototypeOf(coll).constructor)(hm());
  if (isSortedMap(coll)) return EMPTY_SORTED_MAP;
  if (isSortedSet(coll)) return EMPTY_SORTED_SET;
  return null;
}

export function set(coll: unknown): unknown {
  let result = hashSet();
  let s = seq(coll);
  while (s !== null) {
    result = result.conj(seqFirst(s));
    s = seqNext(s);
  }
  return result;
}

// -- Sorted collections --

export { sortedMap as sorted_map, isSortedMap as sorted_map_p } from './sorted-map.js';
export { sortedSet as sorted_set, isSortedSet as sorted_set_p } from './sorted-set.js';

// Clojure comparators may be boolean predicates (e.g. `>`) as well as 3-way number comparators.
function asComparator(f: (a: unknown, b: unknown) => unknown): (a: unknown, b: unknown) => number {
  return (a, b) => {
    const r = f(a, b);
    if (typeof r === 'boolean') return r ? -1 : f(b, a) ? 1 : 0;
    return r as number;
  };
}

export function sorted_map_by(cmp: (a: unknown, b: unknown) => unknown, ...kvs: unknown[]): PersistentTreeMap {
  let m = new PersistentTreeMap(null, 0, asComparator(cmp));
  for (let i = 0; i < kvs.length; i += 2) {
    m = m.assoc(kvs[i], kvs[i + 1]);
  }
  return m;
}

export function sorted_set_by(cmp: (a: unknown, b: unknown) => unknown, ...xs: unknown[]): PersistentTreeSet {
  let s = new PersistentTreeSet(new PersistentTreeMap(null, 0, asComparator(cmp)));
  for (const x of xs) s = s.conj(x);
  return s;
}

function sortedEntries(sc: unknown, tests: [Function, unknown][]): unknown[] {
  if (isSortedSet(sc)) {
    const set = sc as PersistentTreeSet;
    const cmp = set.comparator();
    return set.keys().filter((k) => tests.every(([t, key]) => t(cmp(k, key), 0)));
  }
  if (!isSortedMap(sc)) return [];
  const m = sc as PersistentTreeMap;
  const cmp = m.comparator();
  const ks = m.keys();
  const vs = m.vals();
  const out: unknown[] = [];
  ks.forEach((k, i) => {
    if (tests.every(([t, key]) => t(cmp(k, key), 0))) out.push(vector(k, vs[i]));
  });
  return out;
}

/** (subseq sc test key) or (subseq sc start-test start-key end-test end-key), ascending. */
export function subseq(sc: unknown, test: Function, key: unknown, test2?: Function, key2?: unknown): unknown {
  const entries = sortedEntries(sc, test2 ? [[test, key], [test2, key2]] : [[test, key]]);
  return entries.length === 0 ? null : listOf(entries);
}

/** Same as subseq, in descending order. */
export function rsubseq(sc: unknown, test: Function, key: unknown, test2?: Function, key2?: unknown): unknown {
  const entries = sortedEntries(sc, test2 ? [[test, key], [test2, key2]] : [[test, key]]).reverse();
  return entries.length === 0 ? null : listOf(entries);
}

// -- More predicates --

export function float_p(x: unknown): boolean { return typeof x === 'number' && !Number.isInteger(x); }
export function ifn_p(x: unknown): boolean {
  return typeof x === 'function' || isSymbol(x) || isVector(x) || isHashMap(x) || isArrayMap(x) || isSortedMap(x)
    || isHashSet(x) || isSortedSet(x);
}
export function counted_p(x: unknown): boolean {
  if (x === null || x === undefined) return true;
  const k = seqKind(x);
  if (k !== null) return k !== KIND.CONS && k !== KIND.PLAIN;
  return isVector(x) || isAssocColl(x) || isHashSet(x) || isSortedSet(x);
}
export function indexed_p(x: unknown): boolean {
  const k = seqKind(x);
  return isVector(x) || k === KIND.INDEXED || k === KIND.RANGE;
}

/** Invoke an IFn-compatible value. Handles functions, maps, sets, vectors, keywords. */
export function invoke(f: unknown, ...args: unknown[]): unknown {
  if (typeof f === 'function') return (f as Function)(...args);
  if (isHashMap(f)) return get(f, args[0], args[1] !== undefined ? args[1] : null);
  if (isHashSet(f)) return (f as PersistentHashSet).has(args[0]) ? args[0] : (args[1] !== undefined ? args[1] : null);
  if (isVector(f) && typeof args[0] === 'number') return nth(f, args[0] as number);
  if (isSortedMap(f)) return get(f, args[0], args[1] !== undefined ? args[1] : null);
  if (isSortedSet(f)) return (f as PersistentTreeSet).has(args[0]) ? args[0] : null;
  if (isSymbol(f)) return get(args[0], f, args[1]);
  throw new Error(`${f} is not IFn`);
}

/** Wrap an IFn (map, set, vector, keyword) into a callable function. No-op if already a function. */
export function toFn(f: unknown): (...args: unknown[]) => unknown {
  if (typeof f === 'function') return f as (...args: unknown[]) => unknown;
  return (...args: unknown[]) => invoke(f, ...args);
}
export const ifn = toFn;
export function realized_p(x: unknown): boolean { return x instanceof LazySeq || x instanceof Delay ? (x as any).realized : true; }

// -- Numeric --

export function quot(a: number, b: number): number { return Math.trunc(a / b); }

export { compare };

// -- Array interop --

export function aget(arr: unknown[], idx: number): unknown { return arr[idx]; }
export function aset(arr: unknown[], idx: number, val: unknown): unknown { arr[idx] = val; return val; }
export function alength(arr: unknown[]): number { return arr.length; }
export function js_keys(obj: unknown): string[] { return Object.keys(obj as Record<string, unknown>); }

// -- Numeric equality --

export function num_eq(...args: unknown[]): boolean {
  if (args.length < 2) return true;
  const first = Number(args[0]);
  for (let i = 1; i < args.length; i++) {
    if (first !== Number(args[i])) return false;
  }
  return true;
}

// -- Regex --

export function re_pattern(s: string): RegExp { return new RegExp(s); }
export function regexp_p(x: unknown): boolean { return x instanceof RegExp; }

// -- Printing to string --

const prStr = (x: unknown): string => printStr(x, true);

export function pr_str(...args: unknown[]): string {
  return args.map(prStr).join(' ');
}

export function prn_str(...args: unknown[]): string {
  return args.map(prStr).join(' ') + '\n';
}

export function print_str(...args: unknown[]): string {
  return args.map((x) => printStr(x, false)).join(' ');
}

export function println_str(...args: unknown[]): string {
  return args.map((x) => printStr(x, false)).join(' ') + '\n';
}

// -- More interop --

export function array(...items: unknown[]): unknown[] { return items; }
export function aclone(arr: unknown[]): unknown[] { return arr.slice(); }
export function js_delete(obj: unknown, key: string): void { delete (obj as Record<string, unknown>)[key]; }

// -- Hashing --

import { hashKey } from './hash-map.js';

export function hash(x: unknown): number {
  if (x === null || x === undefined) return 0;
  return hashKey(x);
}

// -- Type --

export function type_fn(x: unknown): unknown {
  if (x === null || x === undefined) return null;
  return (x as object).constructor;
}

export function instance_p(ctor: unknown, x: unknown): boolean {
  if (x === null || x === undefined) return false;
  return x instanceof (ctor as new (...args: unknown[]) => unknown);
}

// -- prn / pr --

export function prn(...args: unknown[]): void {
  const s = args.map(prStr).join(' ');
  if (!emitOut(s, true)) console.log(s);
}

export function pr(...args: unknown[]): void {
  if (emitOut(args.map(prStr).join(' '), false)) return;
  if (typeof process !== 'undefined' && process.stdout) {
    process.stdout.write(args.map(prStr).join(' '));
  } else {
    console.log(args.map(prStr).join(' '));
  }
}

// -- Collection predicates --

export function reversible_p(x: unknown): boolean {
  return isVector(x) || isSortedMap(x) || isSortedSet(x) || seqKind(x) === KIND.INDEXED;
}

export function sorted_p(x: unknown): boolean {
  return isSortedMap(x) || isSortedSet(x);
}

// -- Protocol predicates --

// Protocol methods live under per-protocol Symbols on prototypes (extend-type, deftype, defrecord).
export function satisfies_p(protocol: unknown, x: unknown): boolean {
  const proto = protocol as Protocol | null;
  if (!proto?.methods) return false;
  return Object.values(proto.methods).some((sym) => findMethod(proto, sym, x) !== undefined);
}

// Like CLJS: only types that implement the protocol inline count, not natives extended via extend-type.
export function implements_p(protocol: unknown, x: unknown): boolean {
  if (x == null || typeof x !== 'object') return false;
  const methods = (protocol as Protocol | null)?.methods;
  return !!methods && Object.values(methods).some((sym) => typeof (x as Record<symbol, unknown>)[sym] === 'function');
}

// -- Dynamic vars (print system) --

export let _print_fn_: ((s: string) => void) | null = (s: string) => {
  if (typeof process !== 'undefined' && process.stdout) {
    process.stdout.write(s);
  } else if (typeof console !== 'undefined') {
    console.log(s);
  }
};

export let _print_err_fn_: ((s: string) => void) | null = (s: string) => {
  if (typeof process !== 'undefined' && process.stderr) {
    process.stderr.write(s);
  } else if (typeof console !== 'undefined') {
    console.error(s);
  }
};

export let _print_newline_ = true;
export let _print_readably_ = true;
export let _print_length_: number | null = null;
export let _print_level_: number | null = null;

// -- Metadata --

const metaStore = new WeakMap<object, unknown>();

/** Collection operations return a new object that carries over the source's metadata (as in Clojure). */
export function keepMeta(from: unknown, to: unknown): unknown {
  if (from !== to && typeof from === 'object' && from !== null && typeof to === 'object' && to !== null) {
    const m = metaStore.get(from);
    if (m !== undefined && !metaStore.has(to)) metaStore.set(to, m);
  }
  return to;
}

export function meta(obj: unknown): unknown {
  if (obj === null || obj === undefined || typeof obj !== 'object' && typeof obj !== 'function') return null;
  return metaStore.get(obj as object) ?? null;
}

export function with_meta(obj: unknown, m: unknown): unknown {
  if (obj === null || obj === undefined) throw new Error('with-meta requires a non-nil value');
  // For collections, create a shallow copy so metadata doesn't affect original
  let copy: unknown;
  if (isVector(obj)) {
    // Rebuild vector
    const arr: unknown[] = [];
    for (let i = 0; i < (obj as PersistentVector).count; i++) arr.push((obj as PersistentVector).nth(i));
    copy = vector(...arr);
  } else if (isHashMap(obj)) {
    const kvs: unknown[] = [];
    (obj as PersistentHashMap).forEach((k, v) => kvs.push(k, v));
    copy = hm(...kvs);
  } else if (isHashSet(obj)) {
    const items: unknown[] = [];
    (obj as PersistentHashSet).forEach((item) => items.push(item));
    copy = hashSet(...items);
  } else if (isList(obj)) {
    // Rebuild list
    const items: unknown[] = [];
    let s = seq(obj);
    while (s !== null) { items.push(seqFirst(s)); s = seqNext(s); }
    copy = listOf(items, cellKind(obj)!);
  } else {
    // For other objects/functions, attach directly
    copy = obj;
  }
  metaStore.set(copy as object, m);
  return copy;
}

export function vary_meta(obj: unknown, f: (...args: unknown[]) => unknown, ...args: unknown[]): unknown {
  const currentMeta = meta(obj);
  const newMeta = f(currentMeta, ...args);
  return with_meta(obj, newMeta);
}

export function alter_meta_m(ref: unknown, f: (...args: unknown[]) => unknown, ...args: unknown[]): unknown {
  if (ref === null || ref === undefined || typeof ref !== 'object') return null;
  const current = metaStore.get(ref as object) ?? null;
  const newMeta = f(current, ...args);
  metaStore.set(ref as object, newMeta);
  return newMeta;
}

export function reset_meta_m(ref: unknown, m: unknown): unknown {
  if (ref === null || ref === undefined || typeof ref !== 'object') return null;
  metaStore.set(ref as object, m);
  return m;
}

function structuralHash(key: unknown): number | undefined {
  const coll = isVector(key) || isList(key) || key instanceof LazySeq || isHashMap(key) || isSortedMap(key)
    || isHashSet(key) || isSortedSet(key) || isArrayMap(key) || key instanceof IndexedSeq;
  if (!coll) return undefined;
  const unordered = isHashMap(key) || isSortedMap(key) || isHashSet(key) || isSortedSet(key) || isArrayMap(key);
  let h = unordered ? 0 : 1;
  for (let q = seq(key); q !== null; q = seqNext(q)) {
    const eh = hashKey(seqFirst(q));
    h = unordered ? (h + eh) | 0 : (Math.imul(31, h) + eh) | 0;
  }
  return h;
}

setStructuralHooks({ hash: structuralHash, eq: equiv });
