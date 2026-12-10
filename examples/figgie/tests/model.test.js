import assert from 'node:assert/strict';
import { readFile, mkdir, writeFile, rm } from 'node:fs/promises';
import { test } from 'node:test';
import { compile } from '@thinking-functionally/kiso/compiler';
import { get, keyword, toArray, jsToClj } from '@thinking-functionally/kiso/runtime';

const directory = new URL('../.compiled-tests/model/', import.meta.url);
await mkdir(directory, { recursive: true });
const filename = new URL('model.mjs', directory);
const source = await readFile(new URL('../src/figgie/model.cljs', import.meta.url), 'utf8');
await writeFile(filename, compile(source, { filename: 'figgie/model.cljs' }).code);
const model = await import(filename.href);
await rm(directory, { recursive: true });

const f = (value, key) => get(value, keyword(key));
const cljs = value => jsToClj(value, keyword('keywordize-keys'), true);
const close = (actual, expected, tolerance = 1e-10) => assert.ok(
  Math.abs(actual - expected) < tolerance, `${actual} != ${expected}`,
);
const example = JSON.parse(await readFile(new URL('../research-results/example-book.json', import.meta.url)));

test('Bayes normalizes, respects prior extremes and adverse-selection conditioning', () => {
  const result = model.bayes(.5, .6, .4);
  close(f(result, 'up'), .6);
  close(f(result, 'up') + f(result, 'down'), 1);
  close(f(model.bayes(.5, .2, .8), 'up'), .2);
  assert.equal(f(model.bayes(0, .4, .6), 'up'), 0);
  assert.equal(f(model.bayes(1, .4, .6), 'up'), 1);
  for (const args of [[.5, 0, 0], [NaN, .5, .5], [1.1, .5, .5], [.5, -1, .5]]) {
    assert.ok(f(model.bayes(...args), 'error'));
    assert.equal(f(model.bayes(...args), 'up'), null);
  }
});

test('real 20-layer BTC snapshot features match independent formulas', () => {
  const book = cljs(example), feature = model.features(book);
  assert.equal(f(feature, 'error'), null);
  const b = example.bids[0], a = example.asks[0];
  close(f(feature, 'mid'), (b.price + a.price) / 2);
  close(f(feature, 'spread'), a.price - b.price);
  close(f(feature, 'microprice'), (a.price * b.size + b.price * a.size) / (b.size + a.size));
  const bd = example.bids.reduce((s, x) => s + x.size, 0), ad = example.asks.reduce((s, x) => s + x.size, 0);
  close(f(feature, 'imbalance'), (bd - ad) / (bd + ad));
  const bad = structuredClone(example); bad.bids[0].size = -1;
  assert.ok(f(model.features(cljs(bad)), 'error'));
  const crossed = structuredClone(example); crossed.bids[0].price = crossed.asks[0].price;
  assert.ok(f(model.features(cljs(crossed)), 'error'));
});

test('sweep consumes visible levels, conserves quantity and rejects hidden extrapolation', () => {
  const levels = cljs([{ price: 100, size: 2, orders: 1 }, { price: 102, size: 3, orders: 2 }]);
  const result = model.sweep(levels, 3);
  close(f(result, 'cost'), 302);
  close(f(result, 'vwap'), 302 / 3);
  assert.equal(f(result, 'levels'), 2);
  assert.equal(f(result, 'worst'), 102);
  close(f(model.sweep(levels, 2), 'cost'), 200);
  close(f(model.sweep(levels, 5), 'cost'), 506);
  for (const q of [0, -1, NaN, Infinity, 5.01]) assert.ok(f(model.sweep(levels, q), 'error'));
  const actual = model.sweep(cljs(example.asks), .25);
  close(f(actual, 'vwap'), example.asks[0].price);

  const decimalLevels = [{ price: 100, size: .1, orders: 1 }, { price: 102, size: .2, orders: 1 }];
  const quantity = decimalLevels.reduce((sum, level) => sum + level.size, 0);
  const decimal = model.sweep(cljs(decimalLevels), quantity);
  assert.equal(f(decimal, 'quantity'), quantity);
  assert.equal(f(decimal, 'levels'), 2);
  assert.equal(f(decimal, 'worst'), 102);
  close(f(decimal, 'cost'), 30.4);
  close(f(decimal, 'vwap'), 30.4 / quantity);
  assert.equal(f(model.sweep(cljs(decimalLevels), .3000000000000001), 'available'), quantity);

  let seed = 42;
  for (let sample = 0; sample < 20; sample++) {
    const depth = Array.from({ length: 20 }, (_, i) => {
      seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0;
      return { price: 100 + i, size: (seed % 999 + 1) / 1000, orders: 1 };
    });
    const total = depth.reduce((sum, level) => sum + level.size, 0);
    const cost = depth.reduce((sum, level) => sum + level.size * level.price, 0);
    const full = model.sweep(cljs(depth), total);
    assert.equal(f(full, 'quantity'), total);
    assert.equal(f(full, 'levels'), 20);
    assert.equal(f(full, 'worst'), 119);
    close(f(full, 'cost'), cost);
    close(f(full, 'vwap'), cost / total);
  }
});

test('conditional expected value includes current execution cost and exposes invalid assumptions', () => {
  const result = model.expected_markout(.5, 10, 100, 101);
  close(f(result, 'future-mid'), 100);
  close(f(result, 'bps'), (100 / 101 - 1) * 1e4);
  close(f(model.expected_markout(1, 10, 100, 100), 'future-mid'), 100.1);
  close(f(model.expected_markout(0, 9999, 100, 100), 'future-mid'), .01);
  close(f(model.expected_markout(1, 9999, 100, 100), 'future-mid'), 199.99);
  close(f(model.expected_markout(0, 0, 100, 100), 'future-mid'), 100);
  for (const move of [-1, 10000, 10001]) {
    for (const posterior of [0, .5, 1]) {
      const invalid = model.expected_markout(posterior, move, 100, 101);
      assert.ok(f(invalid, 'error'));
      assert.equal(f(invalid, 'future-mid'), null);
    }
  }
  assert.deepEqual(toArray(model.horizons), ['5m', '10m', '15m', '30m', '1h', '4h', '24h', '7d']);
});

test('half spread in bps is spread/2/mid (regression: three-argument division)', () => {
  const book = cljs({
    bids: [{ price: 99, size: 1, orders: 1 }],
    asks: [{ price: 101, size: 1, orders: 1 }],
  });
  close(model.half_spread_bps(model.features(book)), 100);
  const real = model.features(cljs(example));
  close(model.half_spread_bps(real), 10000 * (example.asks[0].price - example.bids[0].price) / 2 / f(real, 'mid'));
});

test('Figgie hand posterior sums to one and favours the suit you hold most of', () => {
  const result = model.suit_posterior(cljs([5, 2, 2, 1]));
  const twelve = suit => f(f(result, 'twelve'), suit);
  const goal = suit => f(f(result, 'goal'), suit);
  close(['spade', 'club', 'heart', 'diamond'].reduce((sum, s) => sum + twelve(s), 0), 1);
  close(['spade', 'club', 'heart', 'diamond'].reduce((sum, s) => sum + goal(s), 0), 1);
  assert.ok(twelve('spade') > twelve('club') && twelve('spade') > twelve('heart'));
  assert.ok(goal('club') > goal('spade'));
  const symmetric = model.suit_posterior(cljs([3, 3, 2, 2]));
  close(f(f(symmetric, 'twelve'), 'spade'), f(f(symmetric, 'twelve'), 'club'));
  assert.ok(f(model.suit_posterior(cljs([5, 2, 2, 2])), 'error'));
  assert.ok(f(model.suit_posterior(cljs([-1, 5, 3, 3])), 'error'));
});
