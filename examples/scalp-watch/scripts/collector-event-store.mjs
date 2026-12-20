import { mkdir, rename, writeFile } from 'node:fs/promises';
import { dirname, join } from 'node:path';
import { promisify } from 'node:util';
import { gzip } from 'node:zlib';

const gzipAsync = promisify(gzip);

export class RawEventStore {
  constructor({ db, archiveDir }) {
    this.db = db;
    this.archiveDir = archiveDir;
    this.pending = [];
    this.metrics = {
      inserted: 0,
      duplicates: 0,
      archived: 0,
      flushes: 0,
      lastFlushAt: null,
      lastArchiveAt: null,
    };
    db.exec(`
      CREATE TABLE IF NOT EXISTS stream_events (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        provider_symbol TEXT NOT NULL,
        channel TEXT NOT NULL,
        event_time INTEGER NOT NULL,
        event_key TEXT NOT NULL UNIQUE,
        received_at INTEGER NOT NULL,
        payload_json TEXT NOT NULL
      );
      CREATE INDEX IF NOT EXISTS stream_events_time ON stream_events(event_time, id);
      CREATE INDEX IF NOT EXISTS stream_events_symbol_time
        ON stream_events(provider_symbol, event_time);
    `);
    this.insert = db.prepare(`
      INSERT INTO stream_events
        (provider_symbol, channel, event_time, event_key, received_at, payload_json)
      VALUES (?, ?, ?, ?, ?, ?)
      ON CONFLICT(event_key) DO NOTHING
    `);
    this.delete = db.prepare('DELETE FROM stream_events WHERE id = ?');
  }

  enqueue(event) {
    this.pending.push(event);
  }

  flush() {
    if (!this.pending.length) return 0;
    const pending = this.pending;
    this.pending = [];
    this.db.exec('BEGIN');
    let inserted = 0;
    try {
      for (const event of pending) {
        const result = this.insert.run(
          event.providerSymbol,
          event.channel,
          event.eventTime,
          event.eventKey,
          event.receivedAt,
          JSON.stringify(event.payload),
        );
        inserted += result.changes;
      }
      this.db.exec('COMMIT');
    } catch (error) {
      this.db.exec('ROLLBACK');
      this.pending.unshift(...pending);
      throw error;
    }
    this.metrics.inserted += inserted;
    this.metrics.duplicates += pending.length - inserted;
    this.metrics.flushes += 1;
    this.metrics.lastFlushAt = Date.now();
    return inserted;
  }

  async archiveCompletedHours(now = Date.now()) {
    this.flush();
    const cutoff = Math.floor(now / 3_600_000) * 3_600_000;
    const rows = this.db.prepare(`
      SELECT id, provider_symbol, channel, event_time, event_key, received_at, payload_json
      FROM stream_events
      WHERE event_time < ?
      ORDER BY event_time, id
    `).all(cutoff);
    const groups = new Map();
    for (const row of rows) {
      const key = new Date(row.event_time).toISOString().slice(0, 13);
      if (!groups.has(key)) groups.set(key, []);
      groups.get(key).push(row);
    }

    const paths = [];
    for (const [hour, hourRows] of groups) {
      const firstId = hourRows[0].id;
      const lastId = hourRows[hourRows.length - 1].id;
      const path = join(
        this.archiveDir,
        hour.slice(0, 10),
        `${hour.slice(11)}-${firstId}-${lastId}.jsonl.gz`,
      );
      await mkdir(dirname(path), { recursive: true });
      const body = `${hourRows.map((row) => JSON.stringify({
        providerSymbol: row.provider_symbol,
        channel: row.channel,
        eventTime: row.event_time,
        eventKey: row.event_key,
        receivedAt: row.received_at,
        payload: JSON.parse(row.payload_json),
      })).join('\n')}\n`;
      await writeFile(`${path}.tmp`, await gzipAsync(body));
      await rename(`${path}.tmp`, path);
      this.db.exec('BEGIN');
      try {
        for (const row of hourRows) this.delete.run(row.id);
        this.db.exec('COMMIT');
      } catch (error) {
        this.db.exec('ROLLBACK');
        throw error;
      }
      this.metrics.archived += hourRows.length;
      paths.push(path);
    }
    this.metrics.lastArchiveAt = Date.now();
    return paths;
  }
}
