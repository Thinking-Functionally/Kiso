import { beforeAll, describe, expect, it } from 'vitest';
import { init } from '../src/jax/core.cljs';
import { run_check, titles } from '../src/jax/example/mathematics/information_test.cljs';

// Vitest only discovers *.test.js files; titles and assertions live in Kiso.
beforeAll(() => init('wasm'));

describe('Kiso D2L information theory tests', () => {
  titles().forEach((title, i) => {
    it(`implements ${title} in Kiso source`, () => expect(run_check(i)).toBe(true));
  });
});
