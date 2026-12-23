// Expected values come from R 4.6.2.
import { describe, expect, it } from 'vitest';
import { clj_to_js, hash_map, keyword } from '@thinking-functionally/kiso/runtime';
import { read_csv } from '@thinking-functionally/stats/src/data.cljs';
import { lm } from '@thinking-functionally/stats/src/model.cljs';
import { hc0, hc1 } from '../src/stats/econometrics/covariance.cljs';

const close = (actual, expected, tolerance = 1e-10) => {
  expect(actual.length).toBe(expected.length);
  expected.forEach((e, i) =>
    expect(Math.abs(actual[i] - e), `${actual[i]} != ${e}`)
      .toBeLessThan(tolerance * Math.abs(e) + 1e-12));
};

const fitted = () => lm(
  read_csv(`y,x,g
3.1,1,a
3.9,2,b
7.2,3,c
7.8,4,a
12.1,5,b
11.7,6,c
`),
  'y ~ x + g',
);

describe('heteroskedasticity-robust covariance', () => {
  it('matches R HC0 and HC1 sandwich matrices', () => {
    const h0 = clj_to_js(hc0(fitted()));
    const h1 = clj_to_js(hc1(fitted()));
    expect(h0.terms).toEqual(['(Intercept)', 'x', 'gb', 'gc']);
    close(h0.matrix[0], [0.48535493827160464, -0.13364197530864197,
      -0.01760802469135816, 0.11603395061728451]);
    close(h0.matrix[3], [0.11603395061728451, -0.10691358024691348,
      0.25816358024691233, 0.5763271604938268]);
    close(h1.matrix[0], [1.45606481481481387, -0.4009259259259259,
      -0.05282407407407448, 0.34810185185185355]);
    close(h1.matrix[3], [0.34810185185185355, -0.3207407407407404,
      0.7744907407407378, 1.7289814814814806]);
  });

  it('rejects weighted models until a weighted sandwich is specified', () => {
    const model = lm(
      read_csv('y,x,w\n1,1,1\n2,2,2\n4,3,3\n'),
      'y ~ x',
      hash_map(keyword('weights'), keyword('w')),
    );
    expect(() => hc0(model)).toThrow(/unweighted/);
  });
});
