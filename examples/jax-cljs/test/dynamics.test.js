import { beforeAll, describe, expect, it } from 'vitest';
import { init } from '../src/jax/core.cljs';
import { run_check, titles } from '../src/jax/example/mathematics/dynamics_test.cljs';

// Vitest only discovers *.test.js files; titles and assertions live in Kiso.
beforeAll(() => init('wasm'));

describe('D2L 26 dynamics and flows', () => {
  titles().forEach((title, i) => {
    it(title, () => expect(run_check(i)).toBe(true));
  });
});
