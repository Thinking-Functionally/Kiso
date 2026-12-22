// Keyword — Interned, callable, immutable name with optional namespace.
//
// Keywords are interned: keyword('foo') === keyword('foo').
// Keywords implement IFn: keyword('foo')(map) performs lookup.
// Hash uses seed 0x9e3779b9 (from CW hash.zig).

import { hashString } from './hash.js';
import { Sym } from './symbol.js';
import { isHashMap, PersistentHashMap } from './hash-map.js';

const KW_HASH_SEED = 0x9e3779b9;
const KW_TAG = Symbol.for('kiso.keyword');

/** A keyword is a callable function that performs map lookup. */
export interface Keyword {
  (coll: unknown, notFound?: unknown): unknown;
  readonly _tag: symbol;
  readonly ns: string | null;
  readonly name: string;
  readonly hash: number;
  toString(): string;
}

function computeKeywordHash(name: string, ns: string | null): number {
  let h = KW_HASH_SEED;
  if (ns !== null) {
    h = (Math.imul(h, 31) + hashString(ns)) | 0;
  }
  h = (Math.imul(h, 31) + hashString(name)) | 0;
  return h;
}

// Intern table: "ns/name" or "name" → Keyword
const INTERN = new Map<string, Keyword>();

function internKey(name: string, ns: string | null): string {
  return ns ? `${ns}/${name}` : name;
}

let keywordLookup: ((coll: unknown, key: unknown, notFound: unknown) => unknown) | null = null;
/** Registered by core.ts (which depends on this module) to avoid an import cycle. */
export function setKeywordLookup(f: (coll: unknown, key: unknown, notFound: unknown) => unknown): void { keywordLookup = f; }

/** Get or create an interned keyword. Callable as a map lookup function. */
export function keyword(name: string, ns?: string): Keyword {
  if (ns === undefined) {
    const slash = name.indexOf('/');
    if (slash > 0) return keyword(name.slice(slash + 1), name.slice(0, slash));
  }
  const nsVal = ns ?? null;
  const key = internKey(name, nsVal);
  const existing = INTERN.get(key);
  if (existing) return existing;

  const hash = computeKeywordHash(name, nsVal);

  // Create callable keyword — (:foo m) ≡ (get m :foo)
  const fn = function kwFn(coll: unknown, notFound?: unknown): unknown {
    const defaultVal = notFound !== undefined ? notFound : null;
    if (coll === null || coll === undefined) return defaultVal;
    if (isHashMap(coll)) {
      const v = (coll as PersistentHashMap).get(fn);
      return v !== undefined ? v : defaultVal;
    }
    // Other lookup-capable collections (records, sorted maps/sets, ...) go through core `get`.
    return keywordLookup ? keywordLookup(coll, fn, defaultVal) : defaultVal;
  } as unknown as Keyword;

  Object.defineProperty(fn, '_tag', { value: KW_TAG });
  Object.defineProperty(fn, 'ns', { value: nsVal });
  Object.defineProperty(fn, 'name', { value: name, configurable: true });
  Object.defineProperty(fn, 'hash', { value: hash });
  fn.toString = () => nsVal ? `:${nsVal}/${name}` : `:${name}`;

  INTERN.set(key, fn);
  return fn;
}

/** ClojureScript `keyword`: `(keyword x)` or `(keyword ns name)`. Compiled user code calls this; literals use `keyword`. */
export function keyword_of(...args: unknown[]): Keyword | null {
  if (args.length === 2) return keyword(args[1] as string, (args[0] as string | null) ?? undefined);
  const x = args[0];
  if (isKeyword(x)) return x;
  if (x instanceof Sym) return keyword(x.name, x.ns ?? undefined);
  return typeof x === 'string' ? keyword(x) : null;
}

export function isKeyword(x: unknown): x is Keyword {
  return typeof x === 'function' && (x as unknown as Record<string, unknown>)._tag === KW_TAG;
}
