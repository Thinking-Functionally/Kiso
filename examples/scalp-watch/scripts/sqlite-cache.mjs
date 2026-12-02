import { DatabaseSync } from 'node:sqlite';
import { mkdirSync } from 'node:fs';
import { dirname } from 'node:path';

export class ScalpWatchCache {
  constructor(path) {
    // Node owns this database; the browser and Miniflare Worker never open it.
    // Optional fields remain nullable so Yahoo/Futu rows remain compatible when a
    // venue does not expose trade count, spread or depth.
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
        minute_role TEXT NOT NULL DEFAULT 'regular',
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
      CREATE TABLE IF NOT EXISTS shadow_research_runs (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        backtest_run_id INTEGER,
        started_at TEXT NOT NULL,
        source TEXT NOT NULL,
        symbols TEXT NOT NULL,
        config TEXT NOT NULL,
        result_json TEXT NOT NULL,
        FOREIGN KEY (backtest_run_id) REFERENCES backtest_runs(id)
      );
      CREATE TABLE IF NOT EXISTS paper_trades (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        day TEXT NOT NULL,
        symbol TEXT NOT NULL,
        side TEXT NOT NULL,
        signal_minute INTEGER NOT NULL,
        entry REAL NOT NULL,
        stop REAL NOT NULL,
        target REAL NOT NULL,
        quantity REAL NOT NULL,
        status TEXT NOT NULL DEFAULT 'open',
        exit_price REAL,
        exit_minute INTEGER,
        reason TEXT,
        r REAL,
        pnl REAL,
        updated_at TEXT NOT NULL,
        UNIQUE(day, symbol, side, signal_minute)
      );
      CREATE INDEX IF NOT EXISTS market_bars_symbol_day
        ON market_bars(symbol, source, day);
      CREATE TABLE IF NOT EXISTS market_snapshots (
        symbol TEXT NOT NULL,
        source TEXT NOT NULL,
        captured_at TEXT NOT NULL,
        mark_px REAL,
        oracle_px REAL,
        mid_px REAL,
        funding REAL,
        open_interest REAL,
        day_notional_volume REAL,
        spread REAL,
        spread_bps REAL,
        depth_qty REAL,
        depth_notional REAL,
        book_json TEXT,
        PRIMARY KEY (symbol, source, captured_at)
      );
      CREATE TABLE IF NOT EXISTS shadow_gate_events (
        id INTEGER PRIMARY KEY AUTOINCREMENT,
        day TEXT NOT NULL,
        symbol TEXT NOT NULL,
        side TEXT NOT NULL,
        signal_minute INTEGER NOT NULL,
        portfolio TEXT NOT NULL,
        decision TEXT NOT NULL,
        reason TEXT NOT NULL,
        oracle_premium_bps REAL,
        micro_offset_bps REAL,
        spread_bps REAL,
        depth_notional REAL,
        snapshot_age_ms REAL,
        updated_at TEXT NOT NULL,
        UNIQUE(day, symbol, side, signal_minute, portfolio)
      );
      CREATE TABLE IF NOT EXISTS market_universe (
        symbol TEXT NOT NULL,
        source TEXT NOT NULL,
        snapshot_day TEXT NOT NULL,
        provider_symbol TEXT NOT NULL,
        name TEXT,
        asset_class TEXT NOT NULL DEFAULT 'unknown',
        dex TEXT NOT NULL DEFAULT 'xyz',
        market_kind TEXT NOT NULL DEFAULT 'hip3-perp',
        latest REAL,
        change_pct REAL,
        day_notional_volume REAL,
        day_base_volume REAL,
        open_interest REAL,
        funding REAL,
        mark_px REAL,
        oracle_px REAL,
        mid_px REAL,
        spread REAL,
        spread_bps REAL,
        depth_qty REAL,
        depth_notional REAL,
        max_leverage REAL,
        eligible INTEGER NOT NULL DEFAULT 0,
        rank INTEGER,
        PRIMARY KEY (symbol, source, snapshot_day, dex, market_kind)
      );
    `);
    // In-place migration for databases created before liquidity columns existed.
    // Adding nullable columns preserves cached history and avoids destructive rebuilds.
    const columns = new Set(
      this.db.prepare('PRAGMA table_info(market_bars)').all().map((row) => row.name),
    );
    for (const [name, type] of [
      ['trade_count', 'INTEGER'], ['notional', 'REAL'], ['spread', 'REAL'], ['depth_qty', 'REAL'],
      ['minute_role', 'TEXT NOT NULL DEFAULT regular'],
    ]) {
      if (!columns.has(name)) this.db.exec(`ALTER TABLE market_bars ADD COLUMN ${name} ${type}`);
    }
    const snapshotColumns = new Set(
      this.db.prepare('PRAGMA table_info(market_snapshots)').all().map((row) => row.name),
    );
    for (const [name, type] of [['micro_price', 'REAL'], ['micro_offset_bps', 'REAL']]) {
      if (!snapshotColumns.has(name)) this.db.exec(`ALTER TABLE market_snapshots ADD COLUMN ${name} ${type}`);
    }
    const universeColumns = new Set(
      this.db.prepare('PRAGMA table_info(market_universe)').all().map((row) => row.name),
    );
    if (!universeColumns.has('asset_class')) {
      this.db.exec("ALTER TABLE market_universe ADD COLUMN asset_class TEXT NOT NULL DEFAULT 'unknown'");
    }
    if (!universeColumns.has('dex')) this.db.exec("ALTER TABLE market_universe ADD COLUMN dex TEXT NOT NULL DEFAULT 'xyz'");
    if (!universeColumns.has('market_kind')) this.db.exec("ALTER TABLE market_universe ADD COLUMN market_kind TEXT NOT NULL DEFAULT 'hip3-perp'");
    const universePrimaryKey = this.db.prepare('PRAGMA table_info(market_universe)').all()
      .filter((row) => row.pk)
      .map((row) => row.name);
    if (!universePrimaryKey.includes('dex') || !universePrimaryKey.includes('market_kind')) {
      this.db.exec('DROP TABLE market_universe');
      this.db.exec(`
        CREATE TABLE market_universe (
          symbol TEXT NOT NULL,
          source TEXT NOT NULL,
          snapshot_day TEXT NOT NULL,
          provider_symbol TEXT NOT NULL,
          name TEXT,
          asset_class TEXT NOT NULL DEFAULT 'unknown',
          dex TEXT NOT NULL DEFAULT 'xyz',
          market_kind TEXT NOT NULL DEFAULT 'hip3-perp',
          latest REAL,
          change_pct REAL,
          day_notional_volume REAL,
          day_base_volume REAL,
          open_interest REAL,
          funding REAL,
          mark_px REAL,
          oracle_px REAL,
          mid_px REAL,
          spread REAL,
          spread_bps REAL,
          depth_qty REAL,
          depth_notional REAL,
          max_leverage REAL,
          eligible INTEGER NOT NULL DEFAULT 0,
          rank INTEGER,
          PRIMARY KEY (symbol, source, snapshot_day, dex, market_kind)
        )
      `);
    }
    const paperColumns = new Set(
      this.db.prepare('PRAGMA table_info(paper_trades)').all().map((row) => row.name),
    );
    if (!paperColumns.has('portfolio')) {
      this.db.exec('ALTER TABLE paper_trades RENAME TO paper_trades_v1');
      this.db.exec(`
        CREATE TABLE paper_trades (
          id INTEGER PRIMARY KEY AUTOINCREMENT,
          portfolio TEXT NOT NULL DEFAULT 'baseline',
          day TEXT NOT NULL,
          symbol TEXT NOT NULL,
          side TEXT NOT NULL,
          signal_minute INTEGER NOT NULL,
          entry REAL NOT NULL,
          stop REAL NOT NULL,
          target REAL NOT NULL,
          quantity REAL NOT NULL,
          status TEXT NOT NULL DEFAULT 'open',
          exit_price REAL,
          exit_minute INTEGER,
          reason TEXT,
          r REAL,
          pnl REAL,
          updated_at TEXT NOT NULL,
          UNIQUE(day, portfolio, symbol, side, signal_minute)
        );
        INSERT INTO paper_trades
          (id, portfolio, day, symbol, side, signal_minute, entry, stop, target, quantity,
           status, exit_price, exit_minute, reason, r, pnl, updated_at)
        SELECT id, 'baseline', day, symbol, side, signal_minute, entry, stop, target, quantity,
               status, exit_price, exit_minute, reason, r, pnl, updated_at
        FROM paper_trades_v1;
        DROP TABLE paper_trades_v1;
      `);
    }
    this.upsert = this.db.prepare(`
      INSERT INTO market_bars
        (symbol, source, day, minute, time, open, high, low, close, volume, fetched_at, trade_count, notional, spread, depth_qty, minute_role)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
      ON CONFLICT(symbol, source, day, minute) DO UPDATE SET
        time=excluded.time, open=excluded.open, high=excluded.high,
        low=excluded.low, close=excluded.close, volume=excluded.volume,
        fetched_at=excluded.fetched_at, trade_count=excluded.trade_count,
        notional=excluded.notional, spread=excluded.spread, depth_qty=excluded.depth_qty,
        minute_role=excluded.minute_role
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
            Number.isFinite(bar.tradeCount) ? bar.tradeCount : null,
            Number.isFinite(bar.notional) ? bar.notional : null,
            Number.isFinite(bar.spread) ? bar.spread : null,
            Number.isFinite(bar.depthQty) ? bar.depthQty : null,
            Number.isFinite(bar.minute)
              ? bar.minute < 570
                ? 'pre'
                : bar.minute >= 960
                  ? 'post'
                  : 'regular'
              : 'regular',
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
        SELECT day, time, minute, open, high, low, close, volume,
               trade_count, notional, spread, depth_qty, minute_role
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
          tradeCount: row.trade_count,
          notional: row.notional,
          spread: row.spread,
          depthQty: row.depth_qty,
          minuteRole: row.minute_role,
        });
      }
      return [...grouped].map(([day, bars]) => ({ symbol, day, bars }));
    });
  }

  readyDatasetCount(symbols, source, day) {
    if (!symbols.length) return 0;
    const placeholders = symbols.map(() => '?').join(',');
    return this.db.prepare(`
      SELECT COUNT(DISTINCT symbol) AS ready
      FROM market_bars
      WHERE symbol IN (${placeholders}) AND source = ? AND day = ?
    `).get(...symbols, source, day).ready;
  }

  recordRun(input, result) {
    const record = this.db.prepare(`
      INSERT INTO backtest_runs
        (started_at, source, symbols, options, sessions, signals, win_rate, total_r, average_r)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
    `);
    const startedAt = new Date().toISOString();
    const inserted = record.run(
      startedAt,
      input.source,
      JSON.stringify(input.symbols),
      JSON.stringify(input.options ?? {}),
      result.days ?? 0,
      result.signals ?? 0,
      result.winRate ?? result['win-rate'] ?? 0,
      result.totalR ?? result['total-r'] ?? 0,
      result.averageR ?? result['average-r'] ?? 0,
    );
    if (result.shadow) {
      this.db.prepare(`
        INSERT INTO shadow_research_runs
          (backtest_run_id, started_at, source, symbols, config, result_json)
        VALUES (?, ?, ?, ?, ?, ?)
      `).run(
        Number(inserted.lastInsertRowid),
        startedAt,
        input.source,
        JSON.stringify(input.symbols ?? []),
        JSON.stringify(input.options?.shadowResearch ?? {}),
        JSON.stringify(result.shadow),
      );
    }
  }

  shadowResearchRuns(limit = 20) {
    const bounded = Math.max(1, Math.min(Number(limit) || 20, 100));
    return this.db.prepare(`
      SELECT id, backtest_run_id, started_at, source, symbols, config, result_json
      FROM shadow_research_runs
      ORDER BY id DESC
      LIMIT ?
    `).all(bounded).map((row) => ({
      ...row,
      symbols: JSON.parse(row.symbols),
      config: JSON.parse(row.config),
      result: JSON.parse(row.result_json),
    }));
  }

  snapshotsForSymbols(symbols, source, cutoffDay) {
    if (!symbols.length) return [];
    const placeholders = symbols.map(() => '?').join(',');
    return this.db.prepare(`
      SELECT symbol, captured_at, mark_px, oracle_px, mid_px, funding,
             spread_bps, depth_notional, micro_price, micro_offset_bps
      FROM market_snapshots
      WHERE source = ? AND symbol IN (${placeholders})
        AND substr(captured_at, 1, 10) >= ?
      ORDER BY symbol, captured_at
    `).all(source, ...symbols, cutoffDay).map((row) => ({
      symbol: row.symbol,
      capturedAt: row.captured_at,
      markPx: row.mark_px,
      oraclePx: row.oracle_px,
      midPx: row.mid_px,
      funding: row.funding,
      spreadBps: row.spread_bps,
      depthNotional: row.depth_notional,
      microPrice: row.micro_price,
      microOffsetBps: row.micro_offset_bps,
    }));
  }

  openPaperTrade(trade) {
    this.db.prepare(`
      INSERT OR IGNORE INTO paper_trades
        (portfolio, day, symbol, side, signal_minute, entry, stop, target, quantity, updated_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    `).run(
      trade.portfolio ?? 'baseline',
      trade.day,
      trade.symbol,
      trade.side,
      trade.signalMinute,
      trade.entry,
      trade.stop,
      trade.target,
      trade.quantity ?? 1,
      new Date().toISOString(),
    );
  }

  recordShadowGate(event) {
    this.db.prepare(`
      INSERT OR IGNORE INTO shadow_gate_events
        (day, symbol, side, signal_minute, portfolio, decision, reason,
         oracle_premium_bps, micro_offset_bps, spread_bps, depth_notional,
         snapshot_age_ms, updated_at)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    `).run(
      event.day,
      event.symbol,
      event.side,
      event.signalMinute,
      event.portfolio,
      event.decision,
      event.reason,
      event.oraclePremiumBps ?? null,
      event.microOffsetBps ?? null,
      event.spreadBps ?? null,
      event.depthNotional ?? null,
      event.snapshotAgeMs ?? null,
      new Date().toISOString(),
    );
  }

  shadowGateSummary(day = null) {
    const where = day ? 'WHERE day = ?' : '';
    return this.db.prepare(`
      SELECT portfolio,
             COUNT(*) AS signals,
             SUM(CASE WHEN decision = 'pass' THEN 1 ELSE 0 END) AS passed,
             SUM(CASE WHEN decision = 'exclude' THEN 1 ELSE 0 END) AS excluded,
             SUM(CASE WHEN reason = 'missing-data' THEN 1 ELSE 0 END) AS missing_data
      FROM shadow_gate_events ${where}
      GROUP BY portfolio
    `).all(...(day ? [day] : []));
  }

  closePaperTrade(id, exit) {
    const row = this.db.prepare("SELECT * FROM paper_trades WHERE id = ? AND status = 'open'").get(id);
    if (!row) return false;
    const direction = row.side === 'long' ? 1 : -1;
    const risk = Math.abs(row.entry - row.stop);
    const r = risk > 0 ? ((exit.price - row.entry) * direction) / risk : 0;
    const pnl = (exit.price - row.entry) * direction * row.quantity;
    this.db.prepare(`
      UPDATE paper_trades
      SET status = 'closed', exit_price = ?, exit_minute = ?, reason = ?,
          r = ?, pnl = ?, updated_at = ?
      WHERE id = ?
    `).run(exit.price, exit.minute, exit.reason, r, pnl, new Date().toISOString(), id);
    return true;
  }

  openPaperTrades(day = null, portfolio = null) {
    const filters = ["status = 'open'"];
    const values = [];
    if (day) { filters.push('day = ?'); values.push(day); }
    if (portfolio) { filters.push('portfolio = ?'); values.push(portfolio); }
    return this.db.prepare(`SELECT * FROM paper_trades WHERE ${filters.join(' AND ')} ORDER BY id`).all(...values);
  }

  closedPaperTrades(day = null, portfolio = null) {
    const filters = ["status = 'closed'"];
    const values = [];
    if (day) { filters.push('day = ?'); values.push(day); }
    if (portfolio) { filters.push('portfolio = ?'); values.push(portfolio); }
    return this.db.prepare(`SELECT * FROM paper_trades WHERE ${filters.join(' AND ')} ORDER BY id`).all(...values);
  }

  paperSummary(day = null, portfolio = null) {
    const filters = [];
    const values = [];
    if (day) { filters.push('day = ?'); values.push(day); }
    if (portfolio) { filters.push('portfolio = ?'); values.push(portfolio); }
    const where = filters.length ? `WHERE ${filters.join(' AND ')}` : '';
    return this.db.prepare(`
      SELECT COUNT(CASE WHEN status != 'void' THEN 1 END) AS trades,
             COALESCE(SUM(CASE WHEN status = 'open' THEN 1 ELSE 0 END), 0) AS open_trades,
             COALESCE(SUM(r), 0) AS total_r,
             COALESCE(SUM(pnl), 0) AS total_pnl,
             COALESCE(SUM(CASE WHEN r > 0 THEN 1 ELSE 0 END), 0) AS wins
      FROM paper_trades ${where}
    `).get(...values);
  }

  latestCachedBar(symbol, source, day) {
    return this.db.prepare(`
      SELECT close, minute
      FROM market_bars
      WHERE symbol = ? AND source = ? AND day = ?
      ORDER BY minute DESC
      LIMIT 1
    `).get(symbol, source, day);
  }

  closingCachedBar(symbol, source, day) {
    return this.db.prepare(`
      SELECT close, minute
      FROM market_bars
      WHERE symbol = ? AND source = ? AND day = ? AND minute < 960
        AND minute >= 570
      ORDER BY minute DESC
      LIMIT 1
    `).get(symbol, source, day);
  }

  storeSnapshot(snapshot) {
    // Candle archives and order-book/context snapshots have different temporal
    // semantics, so snapshots use their own table keyed by capture time. A current
    // spread must never be presented as the historical spread of old candles.
    this.db.prepare(`
      INSERT OR REPLACE INTO market_snapshots
        (symbol, source, captured_at, mark_px, oracle_px, mid_px, funding,
         open_interest, day_notional_volume, spread, spread_bps,
         depth_qty, depth_notional, book_json, micro_price, micro_offset_bps)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    `).run(
      snapshot.symbol,
      snapshot.source,
      snapshot.capturedAt,
      snapshot.markPx ?? null,
      snapshot.oraclePx ?? null,
      snapshot.midPx ?? null,
      snapshot.funding ?? null,
      snapshot.openInterest ?? null,
      snapshot.dayNotionalVolume ?? null,
      snapshot.spread ?? null,
      snapshot.spreadBps ?? null,
      snapshot.depthQty ?? null,
      snapshot.depthNotional ?? null,
      JSON.stringify(snapshot.book ?? null),
      snapshot.microPrice ?? null,
      snapshot.microOffsetBps ?? null,
    );
  }

  storeUniverse(snapshotDay, rows, source = 'hyperliquid') {
    const insert = this.db.prepare(`
      INSERT OR REPLACE INTO market_universe
        (symbol, source, snapshot_day, provider_symbol, name, asset_class, dex, market_kind, latest, change_pct,
         day_notional_volume, day_base_volume, open_interest, funding, mark_px,
         oracle_px, mid_px, spread, spread_bps, depth_qty, depth_notional,
         max_leverage, eligible, rank)
      VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
    `);
    this.db.exec('BEGIN');
    try {
      for (const row of rows) {
        insert.run(
          row.symbol,
          source,
          snapshotDay,
          row.providerSymbol,
          row.name ?? null,
          row.assetClass ?? 'unknown',
          row.dex ?? 'xyz',
          row.marketKind ?? 'hip3-perp',
          row.latest ?? null,
          row.changePct ?? null,
          row.dayNotionalVolume ?? null,
          row.dayBaseVolume ?? null,
          row.openInterest ?? null,
          row.funding ?? null,
          row.markPx ?? null,
          row.oraclePx ?? null,
          row.midPx ?? null,
          row.spread ?? null,
          row.spreadBps ?? null,
          row.depthQty ?? null,
          row.depthNotional ?? null,
          row.maxLeverage ?? null,
          row.eligible ? 1 : 0,
          row.rank ?? null,
        );
      }
      this.db.exec('COMMIT');
    } catch (error) {
      this.db.exec('ROLLBACK');
      throw error;
    }
  }

  universe(day, limit = 20) {
    return this.db.prepare(`
      SELECT symbol, provider_symbol, name, asset_class, dex, market_kind, latest, change_pct,
             day_notional_volume, day_base_volume, open_interest, funding,
             mark_px, oracle_px, mid_px, spread, spread_bps, depth_qty,
             depth_notional, max_leverage, eligible, rank
      FROM market_universe
      WHERE snapshot_day = ? AND source = 'hyperliquid'
      ORDER BY eligible DESC, rank ASC, day_notional_volume DESC
      LIMIT ?
    `).all(day, limit);
  }

  candidateUniverse(day, {
    assetClass = 'equity-perp',
    marketKind = 'hip3-perp',
    limit = null,
    minVolume = 100_000,
    maxSpreadBps = 25,
    minDepthNotional = 10_000,
  } = {}) {
    const bounded = limit !== null && Number(limit) > 0;
    const sql = `
      SELECT symbol, provider_symbol, dex, market_kind, asset_class,
             day_notional_volume, open_interest, spread_bps, depth_notional,
             mark_px, oracle_px, rank
      FROM market_universe
      WHERE snapshot_day = ?
        AND source = 'hyperliquid'
        AND asset_class = ?
        AND market_kind = ?
        AND dex = 'xyz'
        AND eligible = 1
        AND day_notional_volume >= ?
        AND (spread_bps IS NULL OR spread_bps <= ?)
        AND (depth_notional IS NULL OR depth_notional >= ?)
      ORDER BY day_notional_volume DESC
      ${bounded ? 'LIMIT ?' : ''}
    `;
    const values = [day, assetClass, marketKind, minVolume, maxSpreadBps, minDepthNotional];
    if (bounded) values.push(Number(limit));
    return this.db.prepare(sql).all(...values);
  }

  close() {
    this.db.close();
  }
}
