import { createServer } from 'vite';

const storage = new Map();
globalThis.localStorage = {
  getItem: (key) => storage.get(key) ?? null,
  setItem: (key, value) => storage.set(key, value),
};

const server = await createServer({
  server: { middlewareMode: true },
  appType: 'custom',
});

try {
  const tests = await server.ssrLoadModule('/tests/model_test.cljs');
  const result = tests.run();

  if (result !== 'ok') {
    throw new Error(`MVU model smoke test failed: ${result}`);
  }

  const storeResult = tests.run_store();
  if (storeResult !== 'ok') {
    throw new Error(`MVU store smoke test failed: ${storeResult}`);
  }

  console.log('MVU model smoke test passed');
  console.log('MVU store smoke test passed');
} finally {
  await server.close();
}
