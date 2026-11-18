import assert from 'node:assert/strict';
import test from 'node:test';
import * as exact from '../dist/puzzles/exact.js';
import * as z3 from '../dist/puzzles/solver.js';

test('exact primitives preserve integers beyond Number precision', () => {
  const a = exact.big('9007199254740993123456789');
  const b = exact.big('1234567890123456789');
  assert.equal(exact.add(a, b), a + b);
  assert.equal(exact.sub(a, b), a - b);
  assert.equal(exact.mul(a, b), a * b);
  assert.equal(exact.div(a, b), a / b);
  assert.equal(exact.rem(a, b), a % b);
  assert.equal(exact.neg(a), -a);
  assert.equal(exact.div(-a, b), -a / b);
  assert.equal(exact.rem(-a, b), -a % b);
  assert.equal(exact.decimal(a), '9007199254740993123456789');
  assert.equal(exact.big(a), a);
  assert.equal(exact.big(Number.MAX_SAFE_INTEGER), 9007199254740991n);
  assert.equal(exact.big(Number.MIN_SAFE_INTEGER), -9007199254740991n);
  for (const value of [Number.MAX_SAFE_INTEGER + 1, Number.MIN_SAFE_INTEGER - 1, 0.5, NaN, Infinity, -Infinity]) {
    assert.throws(() => exact.big(value), RangeError);
  }
  assert.throws(() => exact.div(a, 0n), RangeError);
});

test('solver context initialization, satisfiability, and optimization', async () => {
  const pending = z3.context();
  const otherPending = z3.context();
  const [ctx, other] = await Promise.all([pending, otherPending]);
  assert.notEqual(ctx, other);
  assert.equal(typeof other.Solver, 'function');

  const x = z3.integer(ctx, 'adapter-x');
  const solver = z3.solver(ctx);
  z3.assert(solver, [z3.eq(x, -7)]);
  assert.equal(z3.value(await z3.check(solver), x), -7);
  z3.assert(solver, [z3.gt(x, 0)]);
  await assert.rejects(z3.check(solver), { code: 'UNSAT' });

  const optimizer = z3.optimize(ctx);
  z3.assert(optimizer, [z3.ge(x, 0), z3.le(x, 9)]);
  optimizer.maximize(x);
  assert.equal(z3.value(await z3.check(optimizer), x), 9);
});

test('CP-SAT solves locally without fetch and certifies integer optimization and infeasibility', { timeout: 30000 }, async (t) => {
  t.mock.method(globalThis, 'fetch', () => { throw new Error('Network access is forbidden for local solving.'); });
  const { CpModel, CpSat, setCloudNoticeEnabled, terminateLoadedRuntimeThreads } = await import('cp-sat-wasm');
  setCloudNoticeEnabled(false);
  try {
    const model = new CpModel();
    const x = model.newIntVar(0, 10, 'x');
    const y = model.newIntVar(0, 10, 'y');
    model.addAllDifferent([x, y]);
    model.add(x.plus(y).eq(14));
    model.maximize(x);
    const options = { executor: 'direct', numWorkers: 2, maxTimeInSeconds: 10 };
    const optimum = await CpSat.solve(model, options);
    assert.equal(optimum.statusName(), 'OPTIMAL');
    assert.equal(optimum.hasSolution, true);
    assert.equal(optimum.value(x), 10n);
    assert.equal(optimum.value(y), 4n);
    assert.equal(optimum.objectiveValue, 10);
    assert.equal(optimum.bestObjectiveBound, 10);
    model.add(x.eq(y));
    const impossible = await CpSat.solve(model, options);
    assert.equal(impossible.statusName(), 'INFEASIBLE');
    assert.equal(impossible.hasSolution, false);
    assert.equal(optimum.value(x), 10n);
  } finally {
    await terminateLoadedRuntimeThreads();
  }
});
