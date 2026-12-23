// Expected values come from R 4.6.2 (lm, summary.lm, confint; datasets::longley).
import { describe, expect, it } from 'vitest';
import { clj_to_js, hash_map, keyword, vector } from '@thinking-functionally/kiso/runtime';
import { read_csv } from '../src/stats/data.cljs';
import {
  coef, confint, fitted, fitted_values, lm, predict, residuals, vcov,
} from '../src/stats/model.cljs';

const close = (actual, expected, tolerance = 1e-9) => {
  expect(actual.length).toBe(expected.length);
  expected.forEach((e, i) =>
    expect(Math.abs(actual[i] / e - 1), `${actual[i]} != ${e}`).toBeLessThan(tolerance));
};

const data = () => read_csv(`y,x,g
3.1,1,a
3.9,2,b
7.2,3,c
7.8,4,a
12.1,5,b
11.7,6,c
NA,7,a
9.4,8,b
6.0,NA,c
`);
const fit = (formula, ds = data()) => clj_to_js(lm(ds, formula));
const field = (result, key) => result.coefficients.map((c) => c[key]);

describe('lm', () => {
  it('matches R with a numeric and a categorical term, omitting NA rows', () => {
    const m = fit('y ~ x + g');
    expect(field(m, 'term')).toEqual(['(Intercept)', 'x', 'gb', 'gc']);
    close(field(m, 'estimate'), [2.64444444444444, 1.12222222222222, 0.211111111111111, 1.75555555555556]);
    close(field(m, 'std-error'), [2.32098141580459, 0.52226162183918, 2.80031597276541, 2.90782964614999]);
    close(field(m, 't'), [1.13936476459365, 2.1487740536443, 0.0753883180199238, 0.603733976603456]);
    close(field(m, 'p'), [0.337288962128445, 0.120847633515004, 0.944651528860057, 0.588615938245285]);
    close(m.fitted, [3.76666666666667, 5.1, 7.76666666666667, 7.13333333333333,
      8.46666666666667, 11.1333333333333, 11.8333333333333]);
    close([m.sigma, m['r-squared'], m['adj-r-squared'], m.f.value, m.f.p],
      [2.71375099160635, 0.700910239550295, 0.401820479100591, 2.34347788602466, 0.251254051012066]);
    expect([m.f.df1, m.f.df2, m['df-residual'], m.n, m['n-omitted']]).toEqual([3, 3, 3, 7, 2]);
    expect(m.rows).toEqual([0, 1, 2, 3, 4, 5, 7]);
  });

  it('exposes R-like fitted-model accessors and covariance terms', () => {
    const model = lm(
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
    close(clj_to_js(coef(model)), [0.6166666666666649, 1.9333333333333333,
      0.6166666666666665, 0.1333333333333334], 10);
    expect(clj_to_js(fitted_values(model)).length).toBe(6);
    expect(clj_to_js(fitted(model))).toEqual(clj_to_js(fitted_values(model)));
    expect(clj_to_js(residuals(model))).toHaveLength(6);
    const covariance = clj_to_js(vcov(model));
    expect(covariance.terms).toEqual(['(Intercept)', 'x', 'gb', 'gc']);
    close(covariance.matrix[0], [2.0848148148148158, -0.4009259259259261,
      -0.6815740740740738, -0.280648148148148], 10);
    close(covariance.matrix[3], [-0.280648148148148, -0.3207407407407408,
      1.4032407407407406, 2.8064814814814816], 10);
  });

  it('predicts R-like response values from a new dataset', () => {
    const model = lm(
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
    close(clj_to_js(predict(model, read_csv('x,g\n2.5,a\n7,c\n'))),
      [5.449999999999998, 14.283333333333331], 10);
    expect(clj_to_js(predict(model, read_csv('x,g\nNA,a\n')))).toEqual([null]);
    expect(clj_to_js(predict(model))).toEqual(clj_to_js(fitted_values(model)));
    expect(() => predict(model, read_csv('x,g\n2,new\n')))
      .toThrow(/factor level/);
  });

  it('fits without an intercept from a data formula', () => {
    const m = fit(hash_map(keyword('response'), keyword('y'), keyword('terms'), vector(keyword('x')),
      keyword('intercept'), false));
    const asString = fit('y ~ 0 + x');
    expect(field(asString, 'estimate')).toEqual(field(m, 'estimate'));
    expect(field(m, 'term')).toEqual(['x']);
    close(field(m, 'estimate'), [1.73935483870968]);
    close(field(m, 'std-error'), [0.207985564748968]);
    close([m['r-squared'], m['adj-r-squared'], m.f.value], [0.920987635549, 0.9078189081405, 69.937481958548]);
  });

  it('gives R confidence intervals', () => {
    const ci = clj_to_js(confint(lm(data(), 'y ~ x + g')));
    close(ci.map((c) => c.lower), [-4.74195428691503, -0.539847346591352, -8.70074411004313, -7.49845615822893]);
    close(ci.map((c) => c.upper), [10.0308431758039, 2.7842917910358, 9.12296633226535, 11.00956726934]);
  });

  it('fits weighted least squares like R lm with zero weights', () => {
    const ds = read_csv(`y,x,g,w
1,1,a,1
2,2,b,2
6,3,a,3
4,4,b,4
9,5,b,0
`);
    const m = clj_to_js(lm(
      ds,
      'y ~ x + g',
      hash_map(keyword('weights'), keyword('w')),
    ));
    close(field(m, 'estimate'), [0.9, 1.54, -2.7], 12);
    close(field(m, 'std-error'), [2.0784609690826521, 0.72, 1.4696938456699062], 12);
    close(m.residuals, [-1.44, 0.72, 0.48, -0.36, 3.1], 12);
    expect([m['df-residual'], m.n, m['n-positive-weights']]).toEqual([1, 5, 4]);
    close([m.sigma, m['r-squared'], m['adj-r-squared']],
      [2.0784609690826521, 0.8505190311418687, 0.5515570934256060], 12);
  });

  it('rejects invalid and missing weights before fitting', () => {
    expect(() => lm(
      read_csv('y,x,w\n1,1,1\n2,2,-1\n'),
      'y ~ x',
      hash_map(keyword('weights'), keyword('w')),
    )).toThrow(/non-negative/);
    expect(() => lm(
      read_csv('y,x,w\n1,1,1\n2,2,NA\n'),
      'y ~ x',
      hash_map(keyword('weights'), keyword('missing')),
    )).toThrow(/no column/);
  });

  it('stays accurate on the ill-conditioned longley data', () => {
    const longley = read_csv(`GNP.deflator,GNP,Unemployed,Armed.Forces,Population,Year,Employed
83,234.289,235.6,159,107.608,1947,60.323
88.5,259.426,232.5,145.6,108.632,1948,61.122
88.2,258.054,368.2,161.6,109.773,1949,60.171
89.5,284.599,335.1,165,110.929,1950,61.187
96.2,328.975,209.9,309.9,112.075,1951,63.221
98.1,346.999,193.2,359.4,113.27,1952,63.639
99,365.385,187,354.7,115.094,1953,64.989
100,363.112,357.8,335,116.219,1954,63.761
101.2,397.469,290.4,304.8,117.388,1955,66.019
104.6,419.18,282.2,285.7,118.734,1956,67.857
108.4,442.769,293.6,279.8,120.445,1957,68.169
110.8,444.546,468.1,263.7,121.95,1958,66.513
112.6,482.704,381.3,255.2,123.366,1959,68.655
114.2,502.601,393.1,251.4,125.368,1960,69.564
115.7,518.173,480.6,257.2,127.852,1961,69.331
116.9,554.894,400.7,282.7,130.081,1962,70.551
`);
    const m = fit('Employed ~ GNP.deflator + GNP + Unemployed + Armed.Forces + Population + Year', longley);
    close(field(m, 'estimate'), [-3482.25863459581, 0.0150618722713726, -0.035819179292591,
      -0.0202022980381682, -0.0103322686717359, -0.0511041056535796, 1.82915146461355], 1e-7);
    close(field(m, 'std-error'), [890.420383607376, 0.0849149257747674, 0.0334910077722434,
      0.00488399681651703, 0.00214274163161676, 0.226073200069373, 0.455478499142214], 1e-7);
  });

  it('labels namespaced column keywords with their full name', () => {
    const ds = read_csv('y,a/x,b/x,c/g\n1,1,2,p\n3,2,1,q\n4,3,5,p\n8,4,4,q\n7,5,7,p\n');
    const terms = vector(keyword('x', 'a'), keyword('x', 'b'), keyword('g', 'c'));
    const m = fit(hash_map(keyword('response'), keyword('y'), keyword('terms'), terms), ds);
    expect(field(m, 'term')).toEqual(['(Intercept)', 'a/x', 'b/x', 'c/gq']);
  });

  it('marks aliased terms and rejects input it cannot model', () => {
    const ds = read_csv('y,x,z,s,one,bad\n1,1,2,a,k,1\n3,2,4,b,k,Inf\n2,3,6,a,k,3\n5,4,8,b,k,4\n');
    expect(Number.isNaN(fit('y ~ x + z', ds).coefficients[2].estimate)).toBe(true);
    expect(() => lm(ds, 's ~ x')).toThrow(/numeric/);
    expect(() => lm(ds, 'y ~ one')).toThrow(/level/);
    expect(() => lm(ds, 'y ~ bad')).toThrow(/finite/);
    expect(() => lm(ds, 'y ~ x * z')).toThrow(/unsupported/);
  });
});
