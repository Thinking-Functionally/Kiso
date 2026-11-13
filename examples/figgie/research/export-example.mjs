import { createReadStream } from 'node:fs';
import { writeFile } from 'node:fs/promises';
import { createInterface } from 'node:readline';
import { parseArgs } from 'node:util';
import { basename } from 'node:path';
import { bookPoint } from './data.mjs';

const { values } = parseArgs({ options: { data: { type: 'string' } } });
if (!values.data) throw new Error('Supply --data path/to/20260929.json');
const input = createReadStream(values.data);
const lines = createInterface({ input, crlfDelay: Infinity });
let exported = false;
try {
  for await (const line of lines) {
    const row = JSON.parse(line);
    bookPoint(row);
    const convert = side => side.map(x => ({ price: Number(x.px), size: Number(x.sz), orders: x.n }));
    const example = {
      source: { file: basename(values.data), line: 1, exchangeTime: new Date(row.raw.data.time).toISOString(), coin: row.raw.data.coin },
      bids: convert(row.raw.data.levels[0]), asks: convert(row.raw.data.levels[1]),
    };
    await writeFile(new URL('../research-results/example-book.json', import.meta.url), `${JSON.stringify(example, null, 2)}\n`);
    exported = true;
    break;
  }
} finally {
  lines.close();
  input.destroy();
}
if (!exported) throw new Error('Input contains no snapshot to export');
