import { describe, expect, it } from 'vitest';
import { clj_to_js, hash_map, keyword, vector } from '@thinking-functionally/kiso/runtime';
import { read_csv } from '../src/stats/data.cljs';
import { lm } from '../src/stats/model.cljs';
import { add_fit, render_svg, scatter, ticks } from '../src/stats/plot.cljs';

const x = keyword('x');
const y = keyword('y');
const ds = () => read_csv('x,y,z\n1,3,1\n2,5,0\n3,7,1\nNA,9,0\n5,Inf,1\n');
const circles = (svg) => svg.match(/<circle /g)?.length ?? 0;

describe('plot', () => {
  it('describes a scatter plot as data, skipping NA and non-finite points', () => {
    const spec = clj_to_js(scatter(ds(), x, y));
    expect(spec.layers).toEqual([{ type: 'points', data: [[1, 3], [2, 5], [3, 7]] }]);
    expect([spec['x-label'], spec['y-label']]).toEqual(['x', 'y']);
    expect(() => scatter(read_csv('x,y\nNA,1\n'), x, y)).toThrow(/no points/);
    expect(() => scatter(read_csv('x,y\na,1\n'), x, y)).toThrow(/numeric/);
  });

  it('adds the fitted line of a one-predictor model', () => {
    const data = read_csv('x,y,z\n1,3,1\n2,5,0\n3,7,1\n');
    const spec = clj_to_js(add_fit(scatter(data, x, y), lm(data, 'y ~ x')));
    expect(spec.layers[1].type).toBe('line');
    expect(spec.layers[1].intercept).toBeCloseTo(1, 10);
    expect(spec.layers[1].slope).toBeCloseTo(2, 10);
    expect(() => add_fit(scatter(data, x, y), lm(data, 'y ~ x + z'))).toThrow(/one numeric/);
    expect(() => add_fit(scatter(data, x, y), lm(data, 'y ~ z'))).toThrow(/one numeric/);
  });

  it('labels namespaced column keywords with their full name', () => {
    const data = read_csv('km/h,l/km\n1,3\n2,5\n3,7\n');
    const speed = keyword('h', 'km');
    const use = keyword('km', 'l');
    const formula = hash_map(keyword('response'), use, keyword('terms'), vector(speed));
    const spec = clj_to_js(add_fit(scatter(data, speed, use), lm(data, formula)));
    expect([spec['x-label'], spec['y-label']]).toEqual(['km/h', 'l/km']);
    expect(spec.layers[1].slope).toBeCloseTo(2, 10);
  });

  it('chooses round tick values', () => {
    expect(clj_to_js(ticks(0, 10))).toEqual([0, 2, 4, 6, 8, 10]);
    expect(clj_to_js(ticks(0.12, 0.58))).toEqual([0.2, 0.3, 0.4, 0.5]);
    expect(clj_to_js(ticks(-7, 13))).toEqual([-5, 0, 5, 10]);
  });

  it('renders escaped SVG, also for a single point', () => {
    const svg = render_svg(scatter(ds(), x, y, hash_map(keyword('title'), 'a < b & "c"')));
    expect(svg).toMatch(/^<svg xmlns="http:\/\/www.w3.org\/2000\/svg"/);
    expect(svg).toContain('a &lt; b &amp; &quot;c&quot;');
    expect(circles(svg)).toBe(3);
    const single = render_svg(scatter(read_csv('x,y\n1,1\n'), x, y));
    expect(circles(single)).toBe(1);
    expect(single).not.toMatch(/NaN|Infinity/);
  });
});
