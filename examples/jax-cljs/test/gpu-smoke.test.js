import { describe, expect, it } from 'vitest';
import { run_check, titles } from '../src/jax/example/gpu_smoke_test.cljs';

// Vitest only discovers *.test.js files; titles and assertions live in Kiso.
// The runners initialize their own backend, as in the original test.
describe('GPU smoke workload', () => {
  titles().forEach((title, i) => {
    it(title, async () => expect(await run_check(i)).toBe(true));
  });
});
