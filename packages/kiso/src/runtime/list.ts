// PersistentList — Cons-cell based immutable linked list.
//
// Simple and efficient for Clojure's list semantics:
// - O(1) cons, first, rest
// - O(n) count, nth
// - Structural sharing via immutable cons cells
//
// The same cells carry both Clojure lists and other seqs (`cons`, `range`, `sort`, ...), so each
// records which CLJS seq type it stands for.

const LIST_TAG = Symbol.for('kiso.list');

/** Which CLJS seq type a seq stands for; the collection predicates answer from this. */
export const KIND = {
  LIST: 0, // PersistentList: list?, counted?, supports peek/pop
  CONS: 1, // Cons: list?
  INDEXED: 2, // IndexedSeq: counted?, indexed?, reversible?
  RANGE: 3, // Range: counted?, indexed?
  COUNTED: 4, // RSeq, seq of a map: counted?
  PLAIN: 5, // KeySeq, ValSeq
} as const;
export type Kind = (typeof KIND)[keyof typeof KIND];

class Cons {
  readonly _tag = LIST_TAG;
  readonly _first: unknown;
  readonly _rest: List;
  readonly _count: number;
  readonly _kind: Kind;

  constructor(first: unknown, rest: List, kind: Kind) {
    this._kind = kind;
    this._first = first;
    this._rest = rest;
    // -1 marks a non-list (seq/lazy) tail whose length is unknown
    const rc = (rest as { _count?: number })._count;
    this._count = typeof rc === 'number' && rc >= 0 ? rc + 1 : -1;
  }
}

class EmptyList {
  readonly _tag = LIST_TAG;
  readonly _count = 0;
  readonly _kind = KIND.LIST;
}

type List = Cons | EmptyList;

export const EMPTY_LIST: List = new EmptyList();

/** A cell of a realized lazy seq: a Cons, whatever it is built on. */
export function cell(x: unknown, coll: List): List {
  return new Cons(x, coll, KIND.CONS);
}

/** CLJS `cons`: onto nil it makes a list, otherwise a Cons. */
export function cons(x: unknown, coll: List | null): List {
  return coll === null ? new Cons(x, EMPTY_LIST, KIND.LIST) : new Cons(x, coll, KIND.CONS);
}

/** `conj` onto list cells: stays a list if `coll` was one. */
export function conjList(x: unknown, coll: List): List {
  return new Cons(x, coll, isPersistentList(coll) ? KIND.LIST : KIND.CONS);
}

export function first(l: List): unknown {
  if (l instanceof Cons) return l._first;
  return null;
}

export function rest(l: List): List {
  if (l instanceof Cons) return l._rest;
  return EMPTY_LIST;
}

export function count(l: List): number {
  return l._count;
}

export function list(...args: unknown[]): List {
  let result: List = EMPTY_LIST;
  for (let i = args.length - 1; i >= 0; i--) {
    result = new Cons(args[i], result, KIND.LIST);
  }
  return result;
}

/** Build list cells from an array without spreading (spread overflows the call stack on large arrays). */
export function listOf(items: ArrayLike<unknown>, kind: Kind = KIND.PLAIN): List {
  let result: List = EMPTY_LIST;
  for (let i = items.length - 1; i >= 0; i--) result = new Cons(items[i], result, kind);
  return result;
}

/** Whether `x` is made of list cells: a list, or a seq built from them. */
export function isList(x: unknown): x is List {
  return x instanceof Cons || x instanceof EmptyList;
}

/** Whether `x` is a CLJS PersistentList (or the empty list). */
export function isPersistentList(x: unknown): boolean {
  return x instanceof EmptyList || (x instanceof Cons && x._kind === KIND.LIST);
}

/** The kind of list cells, or null when `x` is not made of them. */
export function cellKind(x: unknown): Kind | null {
  return x instanceof Cons || x instanceof EmptyList ? x._kind : null;
}

/** Rest-parameter packing: nil when no extra args, otherwise a list (Clojure semantics). */
export function restArgs(args: unknown[]): List | null {
  return args.length === 0 ? null : listOf(args, KIND.INDEXED);
}
