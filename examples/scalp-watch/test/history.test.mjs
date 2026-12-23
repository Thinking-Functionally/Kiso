import assert from 'node:assert/strict';
import { mkdtemp, readFile, rm, writeFile } from 'node:fs/promises';
import { join } from 'node:path';
import { test } from 'node:test';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { compile } from '@thinking-functionally/kiso/compiler';

const source = await readFile(new URL('../src/history.cljs', import.meta.url), 'utf8');

async function loadHistory() {
  const directory = await mkdtemp(fileURLToPath(new URL('../.history-test-', import.meta.url)));
  const file = join(directory, 'history.mjs');
  try {
    await writeFile(file, compile(source, { filename: 'scalp-watch/history.cljs' }).code);
    return await import(`${pathToFileURL(file).href}?${Date.now()}`);
  } finally {
    await rm(directory, { recursive: true, force: true });
  }
}

test('bounded UI history retains events and recalls commands across reloads', async () => {
  const { append_event_json, recall_command_json, record_command_json } = await loadHistory();
  const events = Array.from({ length: 500 }, (_, index) => ({ text: `event-${index}`, kind: 'dim' }));

  assert.deepEqual(
    JSON.parse(append_event_json(
      JSON.stringify(events),
      JSON.stringify({ text: 'event-500', kind: 'success' }),
    )),
    events.slice(1).concat({ text: 'event-500', kind: 'success' }),
  );

  const recorded = JSON.parse(record_command_json(
    JSON.stringify(['demo', 'check']),
    'backtest',
    100,
  ));
  assert.deepEqual(recorded, ['demo', 'check', 'backtest']);
  assert.deepEqual(JSON.parse(recall_command_json(JSON.stringify(recorded), -1, 'older')), {
    command: 'backtest',
    index: 2,
  });
  assert.deepEqual(JSON.parse(recall_command_json(JSON.stringify(recorded), 2, 'older')), {
    command: 'check',
    index: 1,
  });
  assert.deepEqual(JSON.parse(recall_command_json(JSON.stringify(recorded), 1, 'newer')), {
    command: 'backtest',
    index: 2,
  });
  assert.deepEqual(JSON.parse(recall_command_json(JSON.stringify(recorded), 2, 'newer')), {
    command: '',
    index: -1,
  });
});
