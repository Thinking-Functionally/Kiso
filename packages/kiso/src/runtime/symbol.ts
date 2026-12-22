// Symbol — Immutable name with optional namespace. NOT interned.
//
// Unlike keywords, symbols are not interned (each call creates a new instance).
// Hash uses seed 0x517cc1b7 (from CW hash.zig).

import { hashString } from './hash.js';

const SYM_HASH_SEED = 0x517cc1b7;
const SYM_TAG = Symbol.for('kiso.symbol');

export class Sym {
  readonly _tag = SYM_TAG;
  readonly ns: string | null;
  readonly name: string;
  readonly hash: number;

  constructor(name: string, ns: string | null) {
    this.name = name;
    this.ns = ns;
    this.hash = computeSymbolHash(name, ns);
  }

  toString(): string {
    return this.ns ? `${this.ns}/${this.name}` : this.name;
  }
}

function computeSymbolHash(name: string, ns: string | null): number {
  let h = SYM_HASH_SEED;
  if (ns !== null) {
    h = (Math.imul(h, 31) + hashString(ns)) | 0;
  }
  h = (Math.imul(h, 31) + hashString(name)) | 0;
  return h;
}

// Checked by tag: keyword.ts imports this module, so it cannot be imported back.
const KW_TAG = Symbol.for('kiso.keyword');

/** ClojureScript `symbol`: `(symbol x)` or `(symbol ns name)`. Symbols are not interned. */
export function symbol(nsOrName: unknown, name?: string): Sym {
  if (name !== undefined) return new Sym(name, (nsOrName as string | null) ?? null);
  if (nsOrName instanceof Sym) return nsOrName;
  if (typeof nsOrName === 'function') {
    const kw = nsOrName as unknown as { _tag: symbol; ns: string | null; name: string };
    if (kw._tag === KW_TAG) return new Sym(kw.name, kw.ns);
  }
  const s = nsOrName as string;
  const i = s.indexOf('/');
  return i > 0 && i < s.length - 1 ? new Sym(s.slice(i + 1), s.slice(0, i)) : new Sym(s, null);
}

export function isSymbol(x: unknown): x is Sym {
  return x instanceof Sym;
}
