import { beforeAll, describe, expect, it } from 'vitest';
import { get, keyword } from '@thinking-functionally/kiso/runtime';
import { run_smoke } from '../src/jax/example/gpu_smoke.cljs';

beforeAll(() => {});

describe('GPU smoke workload', () => {
  it('runs the WASM correctness and benchmark baseline', async () => {
    const report = await run_smoke('wasm', 64);

    expect(get(report, keyword('backend'))).toBe('wasm');
    expect(get(report, keyword('device'))).toBe('wasm');
    expect(get(report, keyword('correct'))).toBe(true);
    expect(get(report, keyword('matrix-bytes'))).toBeGreaterThan(0);
    expect(get(report, keyword('matmul-ms'))).toBeGreaterThanOrEqual(0);
    expect(get(report, keyword('iterations'))).toBe(3);
    expect(get(report, keyword('average-ms'))).toBeGreaterThanOrEqual(0);
    expect(get(report, keyword('conv-correct'))).toBe(true);
    expect(get(report, keyword('attention-correct'))).toBe(true);
  });
});
