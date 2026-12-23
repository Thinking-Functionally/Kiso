import { describe, expect, it } from 'vitest';
import { clj_to_js } from '@thinking-functionally/kiso/runtime';
import { read_csv } from '../src/stats/data.cljs';
import { model_matrix, parse_formula } from '../src/stats/formula.cljs';

describe('parse-formula', () => {
  it('parses additive terms, an explicit intercept, and slash names', () => {
    expect(clj_to_js(parse_formula('km/h ~ 0 + market/x + size'))).toEqual({
      response: 'km/h',
      terms: ['market/x', 'size'],
      intercept: false,
    });
    expect(clj_to_js(parse_formula('y ~ x - 1'))).toEqual({
      response: 'y',
      terms: ['x'],
      intercept: false,
    });
  });

  it('builds treatment-coded columns and records complete-case rows', () => {
    const matrix = clj_to_js(model_matrix(
      read_csv('y,x,g\n1,1,a\n2,2,b\nNA,3,a\n4,4,b\n'),
      'y ~ x + g',
    ));
    expect(matrix.columns).toEqual(['(Intercept)', 'x', 'gb']);
    expect(matrix.rows).toEqual([0, 1, 3]);
    expect(matrix['n-omitted']).toBe(1);
    expect(Array.from(matrix.y)).toEqual([1, 2, 4]);
    expect(matrix.x.map((column) => Array.from(column)))
      .toEqual([[1, 1, 1], [1, 2, 4], [0, 1, 1]]);
  });
});
