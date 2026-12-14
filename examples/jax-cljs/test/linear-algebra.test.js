import { beforeAll, describe, expect, it } from 'vitest';
import { init } from '../src/jax/core.cljs';
import { run_check, titles } from '../src/jax/example/mathematics/linear_algebra_test.cljs';

// Vitest only discovers *.test.js files; titles and assertions live in Kiso.
beforeAll(() => init('wasm'));

describe('D2L 21 linear algebra', () => {
  titles().forEach((title, i) => {
    it(title, () => expect(run_check(i)).toBe(true));
  });
});
