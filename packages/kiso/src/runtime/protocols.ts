// Protocol System — Symbol-based dispatch on prototypes.
//
// Protocols define named method slots backed by unique JS Symbols.
// Protocol functions dispatch via the Symbol key on the first argument.
// extend-type adds Symbol methods to prototypes; deftype/defrecord
// define classes with Symbol methods directly.

import { isKeyword } from './keyword.js';
import { isVector } from './vector.js';
import { isPersistentList } from './list.js';
import { isHashMap } from './hash-map.js';
import { isHashSet } from './hash-set.js';
import { isSortedMap } from './sorted-map.js';
import { isSortedSet } from './sorted-set.js';

export type Protocol = {
  name: string;
  methods: Record<string, symbol>;
  satisfies: symbol;
  /** Implementations registered with `(extend-type nil ...)`. */
  nil?: Record<symbol, (...args: any[]) => any>;
  /** `extend-type` on built-in type names. Kept here, not on JS prototypes: keywords are functions, for one. */
  builtins?: Map<string, Impls>;
};

type Impls = Record<symbol, (...args: any[]) => any>;

const isPlainObject = (x: unknown) => typeof x === 'object' && x !== null && Object.getPrototypeOf(x) === Object.prototype;

/** The built-in names `extend-type` accepts besides `default`/`Object`. Same names as the AS backend, plus JS `array`/`object`. */
const BUILTIN_TYPES: [names: string[], test: (x: unknown) => boolean][] = [
  [['number', 'Number'], (x) => typeof x === 'number'],
  [['string', 'String'], (x) => typeof x === 'string'],
  [['boolean', 'Boolean'], (x) => typeof x === 'boolean'],
  [['Keyword'], isKeyword],
  [['function', 'Function', 'fn', 'Fn'], (x) => typeof x === 'function' && !isKeyword(x)],
  [['vector', 'Vector', 'PersistentVector'], isVector],
  [['list', 'List', 'PersistentList'], isPersistentList],
  [['map', 'Map', 'PersistentHashMap', 'PersistentArrayMap'], (x) => isHashMap(x) || isSortedMap(x)],
  [['set', 'Set', 'PersistentHashSet'], (x) => isHashSet(x) || isSortedSet(x)],
  [['array'], Array.isArray],
  [['object'], isPlainObject],
];

export function extend_type(proto: Protocol, type: string, impls: Impls): void {
  const builtins = (proto.builtins ??= new Map());
  const key = type === 'Object' ? 'default' : (BUILTIN_TYPES.find(([names]) => names.includes(type))?.[0][0] ?? type);
  builtins.set(key, { ...builtins.get(key), ...impls });
}

/** Own method, then the matching built-in type, then `default`. */
export function findMethod(proto: Protocol, sym: symbol, target: unknown): ((...args: any[]) => any) | undefined {
  if (target != null) {
    const own = (target as Impls)[sym];
    if (typeof own === 'function') return own;
  }
  if (proto.builtins) {
    if (target != null) {
      for (const [names, test] of BUILTIN_TYPES) {
        const fn = proto.builtins.get(names[0]!)?.[sym];
        if (fn && test(target)) return fn;
      }
    }
  }
  return (target == null ? proto.nil?.[sym] : undefined) ?? proto.builtins?.get('default')?.[sym];
}

export function defprotocol(name: string, methodNames: string[] | { nth(i: number): unknown; count: number }): Protocol {
  const methods: Record<string, symbol> = {};
  // Accept either JS array or PersistentVector
  if (Array.isArray(methodNames)) {
    for (const m of methodNames) {
      methods[m] = Symbol(`${name}.${m}`);
    }
  } else {
    for (let i = 0; i < methodNames.count; i++) {
      const m = methodNames.nth(i) as string;
      methods[m] = Symbol(`${name}.${m}`);
    }
  }
  return { name, methods, satisfies: Symbol(`${name}?`) };
}

export function protocolFn(proto: Protocol, methodName: string): (...args: any[]) => any {
  const sym = proto.methods[methodName]!;
  return function (target: any, ...args: any[]) {
    const fn = findMethod(proto, sym, target);
    if (fn) return fn.call(target, ...args);
    throw new Error(`No protocol method ${proto.name}.${methodName} for type ${typeof target}`);
  };
}
