import { fork } from 'node:child_process';
import { fileURLToPath } from 'node:url';
import { join } from 'node:path';
import { root } from './build.mjs';

export function runModule(moduleName, timeoutMs = 35000) {
  if (!/^[a-zA-Z0-9_]+$/.test(moduleName)) throw new Error('Invalid module name.');
  if (!Number.isSafeInteger(timeoutMs) || timeoutMs < 1) throw new Error('Timeout must be a positive integer in milliseconds.');
  return new Promise((resolve) => {
    const started = performance.now();
    const child = fork(fileURLToPath(new URL('./worker.mjs', import.meta.url)), [
      join(root, 'dist/puzzles', `${moduleName}.js`),
    ], { cwd: root, execArgv: [], stdio: ['ignore', 'pipe', 'pipe', 'ipc'] });
    let response;
    let timedOut = false;
    let diagnostics = '';
    const capture = (chunk) => { diagnostics = (diagnostics + chunk.toString()).slice(-8000); };
    child.stdout.on('data', capture);
    child.stderr.on('data', capture);
    const timer = setTimeout(() => {
      timedOut = true;
      child.kill('SIGKILL');
    }, timeoutMs);
    child.once('message', (message) => { response = message; });
    child.once('error', (error) => { response = { status: 'error', error: error.message }; });
    child.once('close', (code, signal) => {
      clearTimeout(timer);
      resolve({
        ...(timedOut ? { status: 'timeout', error: `Exceeded ${timeoutMs} ms.` } :
          response ?? { status: 'error', error: `Worker exited without a result (code=${code}, signal=${signal}).` }),
        elapsedMs: Math.round(performance.now() - started),
        ...(diagnostics ? { diagnostics } : {}),
      });
    });
  });
}
