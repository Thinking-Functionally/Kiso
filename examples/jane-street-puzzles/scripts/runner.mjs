import { fileURLToPath } from 'node:url';
import { join } from 'node:path';
import { Worker } from 'node:worker_threads';
import { root } from './build.mjs';

export function runModule(moduleName, timeoutMs = 35000) {
  if (!/^[a-zA-Z0-9_]+$/.test(moduleName)) throw new Error('Invalid module name.');
  if (!Number.isSafeInteger(timeoutMs) || timeoutMs < 1) throw new Error('Timeout must be a positive integer in milliseconds.');
  return new Promise((resolve) => {
    const started = performance.now();
    const child = new Worker(fileURLToPath(new URL('./puzzle-thread.mjs', import.meta.url)), {
      workerData: { modulePath: join(root, 'dist/puzzles', `${moduleName}.js`) },
      stderr: true,
      stdout: true,
    });
    let response;
    let timedOut = false;
    let diagnostics = '';
    const capture = (chunk) => { diagnostics = (diagnostics + chunk.toString()).slice(-8000); };
    child.stdout.on('data', capture);
    child.stderr.on('data', capture);
    const timer = setTimeout(() => {
      timedOut = true;
      child.terminate();
    }, timeoutMs);
    child.once('message', (message) => { response = message; });
    child.once('error', (error) => { response = { status: 'error', error: error.message }; });
    child.once('exit', (code) => {
      clearTimeout(timer);
      resolve({
        ...(timedOut ? { status: 'timeout', error: `Exceeded ${timeoutMs} ms.` } :
          response ?? { status: 'error', error: `Worker exited without a result (code=${code}).` }),
        elapsedMs: Math.round(performance.now() - started),
        ...(diagnostics ? { diagnostics } : {}),
      });
    });
  });
}

export function isTransientSolverCrash(result) {
  if (!['error', 'unknown'].includes(result?.status)) return false;
  const diagnostic = `${result.error ?? ''}\n${result.diagnostics ?? ''}`;
  return /corrupted its heap memory|memory access out of bounds|ASSERTION VIOLATION|UNEXPECTED CODE WAS REACHED|Sort mismatch.*supplied sort is null|Solver returned unknown: unreachable/i
    .test(diagnostic);
}

export async function runModuleWithRecovery(moduleName, timeoutMs = 35000, maxAttempts = 2) {
  if (!Number.isSafeInteger(maxAttempts) || maxAttempts < 1 || maxAttempts > 3) {
    throw new Error('Recovery attempts must be an integer between one and three.');
  }
  let totalElapsedMs = 0;
  for (let attempt = 1; attempt <= maxAttempts; attempt++) {
    const result = await runModule(moduleName, timeoutMs);
    totalElapsedMs += result.elapsedMs ?? 0;
    if (!isTransientSolverCrash(result) || attempt === maxAttempts) {
      return attempt === 1 ? result : { ...result, attempts: attempt, elapsedMs: totalElapsedMs };
    }
  }
  throw new Error('unreachable');
}
