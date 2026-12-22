// PersistentList — Cons-cell based immutable linked list.
//
// Simple and efficient for Clojure's list semantics:
// - O(1) cons, first, rest
// - O(n) count, nth
// - Structural sharing via immutable cons cells
//
// The same cells carry both Clojure lists and other seqs (`cons`, `range`, `sort`, ...).
// Like CLJS, only `list` and what grows or shrinks from it is `list?`; `_proper` records that.

const LIST_TAG = Symbol.for('kiso.list');

class Cons {
  readonly _tag = LIST_TAG;
  readonly _first: unknown;
  readonly _rest: List;
  readonly _count: number;
  readonly _proper: boolean;

  constructor(first: unknown, rest: List, proper = false) {
    this._proper = proper;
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
}

type List = Cons | EmptyList;

export const EMPTY_LIST: List = new EmptyList();

/** `cons`: a seq, not a list, whatever it is built on. */
export function cons(x: unknown, coll: List): List {
  return new Cons(x, coll);
}

/** `conj` onto list cells: stays a list if `coll` was one. */
export function conjList(x: unknown, coll: List): List {
  return new Cons(x, coll, isPersistentList(coll));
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
    result = new Cons(args[i], result, true);
  }
  return result;
}

/** Build list cells from an array without spreading (spread overflows the call stack on large arrays). */
export function listOf(items: ArrayLike<unknown>, proper = false): List {
  let result: List = EMPTY_LIST;
  for (let i = items.length - 1; i >= 0; i--) result = new Cons(items[i], result, proper);
  return result;
}

/** Whether `x` is made of list cells: a list, or a seq built from them. */
export function isList(x: unknown): x is List {
  return x instanceof Cons || x instanceof EmptyList;
}

/** CLJS `list?`. */
export function isPersistentList(x: unknown): boolean {
  return x instanceof EmptyList || (x instanceof Cons && x._proper);
}

/** Rest-parameter packing: nil when no extra args, otherwise a list (Clojure semantics). */
export function restArgs(args: unknown[]): List | null {
  return args.length === 0 ? null : listOf(args);
}
