// Expected values come from R 4.6.2.
import { describe, expect, it } from 'vitest';
import { clj_to_js, hash_map, keyword, nth } from '@thinking-functionally/kiso/runtime';
import { column, read_csv } from '@thinking-functionally/stats/src/data.cljs';
import { lm } from '@thinking-functionally/stats/src/model.cljs';
import {
  clustered_covariance, hc0, hc1, newey_west,
} from '../src/stats/econometrics/covariance.cljs';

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

  it('matches R Newey-West at lag one and reduces to HC0 at lag zero', () => {
    const model = lm(
      read_csv(`y,x,g
3.1,1,a
3.9,2,b
7.2,3,c
7.8,4,a
12.1,5,b
11.7,6,c
9.4,7,a
`),
      'y ~ x + g',
    );
    const hac = clj_to_js(newey_west(model, 1));
    expect(hac.terms).toEqual(['(Intercept)', 'x', 'gb', 'gc']);
    close(hac.matrix[0], [0.396049382716051, -0.10143518518518557,
      -0.08251929012345847, 0.05444058641975291]);
    close(hac.matrix[3], [0.05444058641975291, -0.14279899691358011,
      0.42046006944444375, 0.63219618055555482]);
    expect(clj_to_js(newey_west(model, 0)).matrix)
      .toEqual(clj_to_js(hc0(model)).matrix);
    const hac2 = clj_to_js(newey_west(model, 2));
    close(hac2.matrix[0], [0.12549154092364123, -0.03791095107453164,
      -0.1145161751257437, 0.04563243026977584]);
    close(hac2.matrix[3], [0.04563243026977584, -0.14273462505715576,
      0.7146534565043428, 0.64883098279606655]);
    expect(clj_to_js(newey_west(model)).matrix).toEqual(hac2.matrix);
    expect(() => newey_west(model, -1)).toThrow(/non-negative/);
  });

  it('matches R one-way CR1 cluster covariance', () => {
    const ds = read_csv(`y,x,g
3.1,1,a
3.9,2,b
7.2,3,c
7.8,4,a
12.1,5,b
11.7,6,c
`);
    const covariance = clj_to_js(clustered_covariance(
      lm(ds, 'y ~ x + g'),
      column(ds, keyword('g')),
    ));
    expect(covariance.terms).toEqual(['(Intercept)', 'x', 'gb', 'gc']);
    close(covariance.matrix[0], [2.50578703703704, -1.0023148148148155,
      1.0023148148148144, 2.004629629629631]);
    close(covariance.matrix[3], [2.0046296296296302, -0.8018518518518523,
      0.8018518518518514, 1.6037037037037045]);
  });

  it('aligns original-row cluster IDs after NA omission and validates them', () => {
    const ds = read_csv(`y,x,g
3.1,1,a
3.9,2,b
NA,3,c
7.8,4,a
12.1,5,b
11.7,6,c
9.4,7,a
`);
    const model = lm(ds, 'y ~ x + g');
    const original = column(ds, keyword('g'));
    const aligned = clj_to_js(model).rows.map((i) => nth(original, i));
    const fromOriginal = clj_to_js(clustered_covariance(model, original));
    const fromAligned = clj_to_js(clustered_covariance(model, aligned));
    expect(fromOriginal).toEqual(fromAligned);
    expect(() => clustered_covariance(model, ['a'])).toThrow(/align/);
    expect(() => clustered_covariance(model, [null, ...aligned.slice(1)]))
      .toThrow(/NA/);
  });
});
