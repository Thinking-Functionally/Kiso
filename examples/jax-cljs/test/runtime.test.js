import { beforeAll, describe, expect, it } from 'vitest';
import { init } from '../src/jax/core.cljs';
import { run_check, titles } from '../src/jax/runtime_test.cljs';

// Vitest only discovers *.test.js files; titles and assertions live in Kiso.
beforeAll(() => init('wasm'));

describe('jax runtime ownership', () => {
  titles().forEach((title, i) => {
    it(title, () => expect(run_check(i)).toBe(true));
  });
});
