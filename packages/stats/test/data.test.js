// Quantiles and means come from R 4.6.2.
import { describe, expect, it } from 'vitest';
import { clj_to_js, get, keyword, name, nth, vector } from '@thinking-functionally/kiso/runtime';
import { column, dataset, ncol, nrow, read_csv, summary } from '../src/stats/data.cljs';

const col = (ds, name) => clj_to_js(column(ds, keyword(name)));

describe('dataset', () => {
  it('keeps column order and rejects unequal lengths', () => {
    const ds = dataset(vector(vector(keyword('b'), vector(1, 2)), vector(keyword('a'), vector('x', null))));
    expect([nrow(ds), ncol(ds)]).toEqual([2, 2]);
    expect(clj_to_js(summary(ds)).map((s) => s.name)).toEqual(['b', 'a']);
    expect(() => dataset(vector(vector(keyword('a'), vector(1)), vector(keyword('b'), vector(1, 2)))))
      .toThrow(/length/);
    expect(() => column(ds, keyword('zz'))).toThrow(/zz/);
  });
});

describe('read-csv', () => {
  it('infers numbers and keeps NA distinct from NaN', () => {
    const ds = read_csv('x,g\n1.5,a\nNA,b\nNaN,\n-2e3,a\n');
    expect(col(ds, 'x')).toEqual([1.5, null, NaN, -2000]);
    expect(col(ds, 'g')).toEqual(['a', 'b', null, 'a']);
  });

  it('handles quotes, embedded separators, CRLF and no final newline', () => {
    const ds = read_csv('name,note,n\r\n"Lee, A","said ""hi""\nbye",1\r\nB,0x10,2');
    expect(col(ds, 'name')).toEqual(['Lee, A', 'B']);
    expect(col(ds, 'note')).toEqual(['said "hi"\nbye', '0x10']);
    expect(col(ds, 'n')).toEqual([1, 2]);
  });

  it('rejects ragged rows, duplicate headers and unterminated quotes', () => {
    expect(() => read_csv('a,b\n1\n')).toThrow(/row 2/);
    expect(() => read_csv('a,a\n1,2\n')).toThrow(/duplicate/);
    expect(() => read_csv('a\n"1\n')).toThrow(/quote/);
  });
});

describe('column names', () => {
  it('keeps a CSV header containing a slash as the whole name', () => {
    const ds = read_csv('km/h,a/\n1,2\n');
    const names = clj_to_js(summary(ds)).map((s) => s.name);
    expect(names).toEqual(['km/h', 'a/']);
    expect(name(get(nth(summary(ds), 0), keyword('name')))).toBe('km/h');
    expect(clj_to_js(column(ds, keyword('h', 'km')))).toEqual([1]);
  });
});

describe('summary', () => {
  it('matches R for numeric columns and counts categories', () => {
    const [x, g] = clj_to_js(summary(read_csv('x,g\n2.5,a\n10,b\n4,a\nNA,a\n7.25,NA\n1,b\n8,a\n')));
    expect(x).toMatchObject({ type: 'numeric', n: 6, na: 1, min: 1, q1: 2.875, median: 5.625, q3: 7.8125, max: 10 });
    expect(x.mean).toBeCloseTo(5.45833333333333, 12);
    expect(g).toMatchObject({ type: 'categorical', n: 6, na: 1, counts: { a: 4, b: 2 } });
  });

  it('propagates NaN and tolerates an all-NA column', () => {
    const [x, y] = clj_to_js(summary(read_csv('x,y\n1,NA\nNaN,NA\n')));
    expect([x.min, x.median, x.mean]).toEqual([NaN, NaN, NaN]);
    expect(y).toMatchObject({ n: 0, na: 2 });
  });
});
