import { parentPort, workerData } from 'node:worker_threads';
import { pathToFileURL } from 'node:url';
import { cljToJs } from '@thinking-functionally/kiso/runtime';

function serialize(value) {
  const converted = cljToJs(value);
  return JSON.parse(JSON.stringify(converted, (_key, item) => {
    if (typeof item === 'bigint') return item.toString();
    if (typeof item === 'number' && !Number.isFinite(item)) {
      throw new Error('A result contains a non-finite number.');
    }
    return item;
  }));
}

try {
  const module = await import(pathToFileURL(workerData.modulePath).href);
  if (typeof module.solve !== 'function') throw new Error('Puzzle module does not export solve().');
  const result = serialize(await module.solve());
  if (!result || typeof result !== 'object' || Array.isArray(result) || !result.status) {
    throw new Error('solve() must return a result map with an explicit status.');
  }
  if (!['solved', 'given-solution', 'approximate', 'incomplete', 'not-ported', 'no-solution', 'unknown', 'timeout'].includes(result.status)) {
    throw new Error(`Unknown result status: ${result.status}`);
  }
  if (['solved', 'given-solution', 'approximate'].includes(result.status) && !Object.hasOwn(result, 'answer')) {
    throw new Error('A successful result must contain an answer.');
  }
  parentPort.postMessage({ ...result, info: module.info ? serialize(module.info) : null });
} catch (error) {
  const status = { UNSAT: 'no-solution', TIMEOUT: 'timeout', UNKNOWN: 'unknown' }[error.code] ?? 'error';
  parentPort.postMessage({ status, error: error.message, stack: error.stack });
}
