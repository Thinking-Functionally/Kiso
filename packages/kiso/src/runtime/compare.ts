// CLJS `compare`, shared by `sort` and the sorted collections.
import { isKeyword } from './keyword.js';
import { isSymbol } from './symbol.js';
import { isVector, type PersistentVector } from './vector.js';

const order = <T>(a: T, b: T): number => (a < b ? -1 : a > b ? 1 : 0);

export function compare(a: unknown, b: unknown): number {
  if (a === b) return 0;
  if (a === null || a === undefined) return b === null || b === undefined ? 0 : -1;
  if (b === null || b === undefined) return 1;
  if (typeof a === 'number' && typeof b === 'number') return order(a, b);
  if (typeof a === 'string' && typeof b === 'string') return order(a, b);
  if ((isKeyword(a) && isKeyword(b)) || (isSymbol(a) && isSymbol(b))) return order(a.toString(), b.toString());
  if (typeof a === 'boolean' && typeof b === 'boolean') return order(Number(a), Number(b));
  if (a instanceof Date && b instanceof Date) return order(a.getTime(), b.getTime());
  if (isVector(a) && isVector(b)) {
    const va = a as PersistentVector, vb = b as PersistentVector;
    if (va.count !== vb.count) return order(va.count, vb.count);
    for (let i = 0; i < va.count; i++) {
      const c = compare(va.nth(i), vb.nth(i));
      if (c !== 0) return c;
    }
    return 0;
  }
  throw new Error(`Cannot compare ${String(a)} to ${String(b)}`);
}
