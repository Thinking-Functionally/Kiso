import { beforeAll, describe, expect, it } from 'vitest';
import { init } from '@thinking-functionally/jax-cljs/src/core.cljs';
import {
  run_suite_check,
  suite_names,
  suite_titles,
} from '../src/jax/test_suites.cljs';

// Single Vitest transport; all test suites and assertions are owned by Kiso.
beforeAll(() => init('wasm'));

suite_names().forEach((name, suiteIndex) => {
  describe(name, () => {
    suite_titles(suiteIndex).forEach((title, checkIndex) => {
      it(title, async () => {
        expect(await run_suite_check(suiteIndex, checkIndex)).toBe(true);
      });
    });
  });
});
