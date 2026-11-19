import { DatabaseSync } from 'node:sqlite';
import { mkdirSync } from 'node:fs';
import { dirname } from 'node:path';

export class ScalpWatchCache {
  constructor(path) {
    mkdirSync(dirname(path), { recursive: true });
    this.db = new DatabaseSync(path);
    this.db.exec(`
      PRAGMA journal_mode = WAL;
      PRAGMA foreign_keys = ON;
      CREATE TABLE IF NOT EXISTS market_bars (
        symbol TEXT NOT NULL,
        source TEXT NOT NULL,
        day TEXT NOT NULL,
        minute INTEGER NOT NULL,
        time TEXT NOT NULL,
        open REAL NOT NULL,
        high REAL NOT NULL,
        low REAL NOT NULL,
        close REAL NOT NULL,
        volume REAL NOT NULL,
        fetched_at TEXT NOT NULL,
        PRIMARY KEY (symbol, source, day, minute)
      );
      CREATE TABLE IF NOT EXISTS backtest_runs (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        started_at TEXT NOT NULL,
        source TEXT NOT NULL,
        symbols TEXT NOT NULL,
        options TEXT NOT NULL,
        sessions INTEGER NOT NULL,
        signals INTEGER NOT NULL,
        win_rate REAL NOT NULL,
        total_r REAL NOT NULL,
        average_r REAL NOT NULL
      );
      CREATE INDEX IF NOT EXISTS market_bars_symbol_day
        ON market_bars(symbol, source, day);
    `);
    this.upsert = this.db.prepare(`
      INSERT INTO market_bars
        (symbol, source, day, minute, time, open, high, low, close, volume, fetched_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      ON CONFLICT(symbol, source, day, minute) DO UPDATE SET
        time=excluded.time, open=excluded.open, high=excluded.high,
        low=excluded.low, close=excluded.close, volume=excluded.volume,
        fetched_at=excluded.fetched_at
    `);
  }

  isFresh(symbol, source, maxAgeHours = 6) {
    const row = this.db.prepare(`
      SELECT MAX(fetched_at) AS fetched_at
      FROM market_bars
      WHERE symbol = ? AND source = ?
    `).get(symbol, source);
    if (!row?.fetched_at) return false;
    return Date.now() - Date.parse(row.fetched_at) < maxAgeHours * 3600_000;
  }

  upsertDatasets(datasets, source) {
    const fetchedAt = new Date().toISOString();
    this.db.exec('BEGIN');
    try {
      for (const dataset of datasets) {
        for (const bar of dataset.bars ?? []) {
          this.upsert.run(
            dataset.symbol,
            source,
            dataset.day || bar.time.slice(0, 10),
            bar.minute,
            bar.time,
            bar.open,
            bar.high,
            bar.low,
            bar.close,
            bar.volume,
            fetchedAt,
          );
        }
      }
      this.db.exec('COMMIT');
    } catch (error) {
      this.db.exec('ROLLBACK');
      throw error;
    }
  }

  datasets(symbols, source, cutoffDay) {
    return symbols.flatMap((symbol) => {
      const rows = this.db.prepare(`
        SELECT day, time, minute, open, high, low, close, volume
        FROM market_bars
        WHERE symbol = ? AND source = ? AND day >= ?
        ORDER BY day, minute
      `).all(symbol, source, cutoffDay);
      const grouped = new Map();
      for (const row of rows) {
        if (!grouped.has(row.day)) grouped.set(row.day, []);
        grouped.get(row.day).push({
          time: row.time,
          minute: row.minute,
          open: row.open,
          high: row.high,
          low: row.low,
          close: row.close,
          volume: row.volume,
        });
      }
      return [...grouped].map(([day, bars]) => ({ symbol, day, bars }));
    });
  }

  recordRun(input, result) {
    this.db.prepare(`
      INSERT INTO backtest_runs
        (started_at, source, symbols, options, sessions, signals, win_rate, total_r, average_r)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
    `).run(
      new Date().toISOString(),
      input.source,
      JSON.stringify(input.symbols),
      JSON.stringify(input.options ?? {}),
      result.days ?? 0,
      result.signals ?? 0,
      result.winRate ?? 0,
      result.totalR ?? 0,
      result.averageR ?? 0,
    );
  }

  close() {
    this.db.close();
  }
}
