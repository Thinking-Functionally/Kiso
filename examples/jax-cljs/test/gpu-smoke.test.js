import { beforeAll, describe, expect, it } from 'vitest';
import { get, keyword } from '@thinking-functionally/kiso/runtime';
import { run_smoke, run_throughput } from '../src/jax/example/gpu_smoke.cljs';

// Node cannot validate WebGPU/WebGL, so these tests pin the workload contract
// and WASM correctness. The same exported runners are exercised on real browser
// devices by gpu.html for hardware/backend coverage.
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

  it('measures bounded in-flight throughput separately', async () => {
    const report = await run_throughput('wasm', 64, 4);

    expect(get(report, keyword('mode'))).toBe('throughput');
    expect(get(report, keyword('queue-depth'))).toBe(4);
    expect(get(report, keyword('iterations'))).toBe(12);
    expect(get(report, keyword('correct'))).toBe(true);
    expect(get(report, keyword('throughput-gflops'))).toBeGreaterThan(0);
  });

  it('rejects invalid queue depths', () => {
    expect(() => run_throughput('wasm', 64, 0)).toThrow(/queue depth/);
    expect(() => run_throughput('wasm', 64, 17)).toThrow(/queue depth/);
  });
});
