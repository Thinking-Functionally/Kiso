# Scalp Watch

An independently implemented OpenBell / `orb-ntfy`-style opening-range-breakout
monitor built with:

- **Kiso** for the ClojureScript strategy and browser application;
- **xterm.js** for the interactive terminal UI;
- **Miniflare / workerd** for local Worker-runtime integration tests and development;
- **Vite** for the browser.

Scalp Watch is an original implementation and non-official clone. It does not copy
OpenBell source code, GIFs, screenshots, notification text, or reference CSV files.
Its synthetic market data is generated locally and deterministically.

## Quick start

```sh
cd examples/scalp-watch
npm install
npm run dev
```

Open `http://127.0.0.1:5173`. It starts directly in the Python `orb.py demo`-style
dashboard: title/status, ORB table, positions, VWAP, volume ratio, P&L, and event
panel. The dev command starts Vite and an HTTP adapter around Miniflare at
`127.0.0.1:8787`.

Use the toolbar or type:

```text
help
demo
fake
run
pause
check
config
backtest
notify-test
clear
```

The terminal remembers the 100 most recent typed commands in browser
`localStorage`; use Up/Down to recall them and continue typing. The Events pane
likewise retains its latest 500 entries across page reloads and demo/fake/live
session switches. Mouse wheel and the Assets buttons continue to scroll the
trading-symbol list.

`demo` always uses synthetic data and does not require internet access beyond the
local Worker. The default replay is 271 one-minute bars for `NVDA.US`, `TSLA.US`,
and `AAPL.US` and does not send notifications. `fake` replays full-session scenarios including successful
breakout/breakdown, failed breakout, and range; fake alerts are prefixed `[Fake data]`.

To test the ORB algorithm against recent Yahoo history, choose the `yahoo` provider
in `config` and run `backtest`. Scalp Watch requests up to 29 days of 1-minute bars,
downloads them in Yahoo-compatible seven-day chunks, groups them by Taipei trading
day, and runs the same Kiso strategy used for live monitoring. Yahoo's intraday
retention and entitlement can change, so the returned history may be shorter.

Local development caches downloaded Yahoo bars in `.data/scalp-watch.sqlite` using
Node's built-in SQLite. The cache is refreshed after six hours and reused between
runs. Backtest runs and results are recorded in `backtest_runs`; the database is
gitignored and never sent to the browser. The UI reports whether data was
refreshed or reused.

Taiwan symbols use `2330.TW` / `6488.TWO`. US symbols can be entered as `AAPL`
or `AAPL.US`; Scalp Watch normalizes them to `AAPL.US`, uses a 09:30 America/New_York
opening range and sends plain `AAPL` to Yahoo. Futu receives `US.AAPL`.

## Features

- opening range high/low after a complete configurable window;
- volume-confirmed long/short breakout;
- `(high + low + close) / 3` volume-weighted VWAP;
- rolling 10-bar mean volume;
- range-end or midpoint stop modes;
- target-R calculation;
- conservative stop-first handling when a bar touches both exits;
- per-symbol/per-side notification deduplication and closing summary;
- synthetic replay, 20-session-per-symbol synthetic backtest, and delayed Yahoo polling;
- fake replay, Yahoo/fake/CSV-dataset backtesting, and delayed Yahoo polling;
- Hyperliquid `xyz:AAPL` 1-minute candle backtesting with trade count, notional
  volume, current spread/depth, funding and open-interest snapshots;
- xterm settings wizard, event log, and command history stored locally with
  non-secret preferences in browser `localStorage`;
- Kiso monitor state for completed bars, maximum signal age, per-day deduplication,
  failed-channel-only retry, and three-attempt abandonment;
- ntfy, Telegram, Discord, Slack, LINE, Pushover, email upstream, and allowlisted
  custom-webhook delivery;
- a server-side authenticated Futu OpenD bridge for licensed real-time data.

This project does not submit orders, track positions, account for taxes/fees/slippage,
or provide investment advice.

## Providers

### Synthetic (`demo`)

Default and safe for demos, tests, screenshots and strategy development. Every bar
is fabricated and no performance number is a real-world claim.

### Yahoo (`yahoo`)

The Worker queries Yahoo chart endpoints server-side. The UI marks this data as
delayed. The reference documentation reports approximately 20-minute Taiwan
equity delay, but users must verify the current Yahoo/exchange terms, availability,
and permission for their use. Do not redistribute provider data.

### Futu OpenD bridge (`futu`)

A browser or Cloudflare Worker does not directly speak to a private Futu OpenD
connection. Configure a separate licensed service running Futu OpenD and return:

```json
{
  "datasets": [
    {
      "symbol": "2330.TW",
      "bars": [
        {
          "time": "2026-01-05T09:00:00+08:00",
          "minute": 540,
          "open": 100.0,
          "high": 100.5,
          "low": 99.8,
          "close": 100.2,
          "volume": 1200
        }
      ]
    }
  ]
}
```

Set `FUTU_UPSTREAM_URL` to the service's exact HTTPS URL and
`FUTU_UPSTREAM_TOKEN` to its bearer token. Redirects are rejected. The Futu bridge
owns the OpenD connection and credentials and must implement authentication, rate
limits, symbol allowlist, entitlement and provider-license checks.

This repository includes the bridge:

```sh
pip install -r futu_bridge/requirements.txt
export FUTU_BRIDGE_TOKEN='replace-with-a-long-random-token'
export FUTU_OPEND_HOST=127.0.0.1
export FUTU_OPEND_PORT=11111
npm run futu
```

For local development set the same bearer token as `FUTU_UPSTREAM_TOKEN`,
`FUTU_UPSTREAM_URL=http://127.0.0.1:8799/v1/bars`, and
`FUTU_ALLOW_LOCAL_HTTP=true`. HTTP is accepted only for loopback with that explicit
flag. Production must use HTTPS through a properly secured reverse proxy or private
service. Futu/OpenD login credentials remain in the bridge machine and never enter
the browser or Worker.

### Hyperliquid (`hyperliquid`)

Select `AAPL.US` with provider `hyperliquid`. The local adapter maps it to
`xyz:AAPL`, requests public `candleSnapshot` windows at 1-minute resolution, and
caches them in SQLite. The current `metaAndAssetCtxs` and `l2Book` are stored in
`market_snapshots` with spread, spread in bps, and first-10-level depth.

This product is an HIP-3 perpetual, not Apple common stock. ORB strategy results
must be interpreted with funding, oracle/deployer risk, USDC margin, leverage,
liquidation and 24/7 trading in mind. Historical bid/ask spread cannot be
reconstructed from candles; the snapshot is point-in-time only.

The local `/api/universe/hyperliquid` endpoint stores a daily complete XYZ metadata
snapshot, computes L2 spread/depth for the top-40 volume candidates, and ranks an
eligible Top 20. It intentionally does not download 1-minute history for every
market. Use the ranked universe to choose research symbols; full candle/L2 history
is retained only for the selected symbols.

Provider symbols are not interchangeable just because they share text. For
example, Hyperliquid `xyz:CL` is WTI crude oil, while Futu `US.CL` is a US stock.
The equity/index live universe therefore excludes `xyz:CL`, and chart headers
retain the provider symbol and instrument description. Charts and their VWAP,
volume and MACD use only 09:30-16:00 America/New_York bars, matching the ORB
analysis window rather than the 09:00-16:30 download context.

### Raw collector stream

The Hetzner collector also subscribes to Hyperliquid's event-driven `l2` and
`trades` WebSocket streams for its selected markets. It keeps raw L2
snapshots/diffs (including compressed diffs as received) and sanitized trade
events in the collector SQLite database, flushes pending events every second,
and archives completed hours as replayable gzip-compressed JSONL files under
`.data/collector/raw-events` (or the configured `COLLECTOR_DATA_DIR`).

This capture is second-level or finer when the exchange emits an update; it does
not fabricate a record during an inactive second. Trade wallet addresses are
intentionally removed because they are not needed for price, size, taker-side,
or replay research. Exchange timestamps and collector receive timestamps are
both retained so disconnections, delay, and missing-event windows remain
observable. A reconnect may include a provider snapshot carrying an older
exchange timestamp; `receivedAt` distinguishes it from new data emitted after the
connection.

Configuration:

```sh
COLLECTOR_STREAM_ENABLED=true
COLLECTOR_STREAM_SYMBOLS=xyz:SP500,xyz:XYZ100,xyz:AAPL
```

Omit `COLLECTOR_STREAM_SYMBOLS` to capture every selected collector market. The
collector reconnects automatically after a WebSocket disconnect. Raw capture
starts when the collector first subscribes or reconnects; minute candles cannot
reconstruct earlier L2 or trade-stream history. The collector health endpoint
reports stream and raw-event counters at `/health`.

Phase-1 US market history batch:

```text
POST /api/history/hyperliquid/us-equities
{"days":7}
```

This selects every available `asset_class=equity-perp|index-perp` /
`market_kind=hip3-perp` market from the latest universe snapshot. It resumes via SQLite freshness,
downloads each candidate sequentially, and records successes/failures without
turning one provider failure into a global success. It intentionally excludes
index, commodity, FX, spot, synthetic-private and core-crypto products.

`POST /api/backtest/universe` has no hidden Top-N candidate cap. Omit `limit` (or
set it to `0`) to backtest every currently eligible market for the selected asset
class and liquidity gates. Symbols are processed sequentially to respect provider
rate limits and produce per-symbol progress/results. An explicit `limit` remains
available for fast diagnostics only.

Universe discovery and backtesting are deliberately sequential for provider
requests. This is slower than a parallel fan-out but avoids Hyperliquid 429 bursts
and makes partial retry/provenance reporting deterministic.

### CSV backtest

`POST /api/backtest` accepts `{ "source": "csv", "datasets": [...] }` with each
dataset containing a symbol and OHLCV bars. Filenames/sessions are grouped by the
client before submission. The same ClojureScript strategy handles CSV, Yahoo and
synthetic input.

## Configuration and secrets

Copy `.env.example` to `.dev.vars` for local development:

```sh
cp .env.example .dev.vars
```

The dev server loads `.dev.vars` into Miniflare bindings. It is gitignored. Never
paste credentials into the terminal wizard or browser code.

Notification variables:

- `NTFY_TOPIC`, optional `NTFY_TOKEN`
- `TELEGRAM_BOT_TOKEN`, `TELEGRAM_CHAT_ID`
- `DISCORD_WEBHOOK_URL`
- `SLACK_WEBHOOK_URL`
- `LINE_CHANNEL_ACCESS_TOKEN`, `LINE_TO`
- `EMAIL_UPSTREAM_URL`, `EMAIL_UPSTREAM_TOKEN`, `EMAIL_TO`
- `PUSHOVER_TOKEN`, `PUSHOVER_USER`
- `WEBHOOK_URL`, `WEBHOOK_ALLOWLIST`

`WEBHOOK_ALLOWLIST` is a comma-separated list of exact HTTPS origins. User requests
cannot submit webhook or market URLs. If `ADMIN_TOKEN` is configured,
`POST /api/notify` requires `Authorization: Bearer <ADMIN_TOKEN>`. Keep this token
out of browser storage and use trusted server-side automation for production alerts.

## Verification

```sh
npm run build
npm test
npm audit --omit=dev --audit-level=high
```

The 1-minute pullback-curl scalp hypothesis is a separate Kiso research module.
Run its complete cached-history matrix without changing baseline or paper logic:

```sh
npm run research:pullback-curl
```

The runner reads complete 09:30-16:00 Hyperliquid HIP-3 sessions from the local
SQLite cache, compiles `src/pullback_curl.cljs`, and writes a report under
`.data/pullback-curl-backtest.json`. It reports gross and 0/2/5/10 bps results,
3/5/10-minute exits, 0.5/1/1.5R targets, chronological validation, long/short,
index/non-index, drawdown and concentration summaries. This module is not wired
into the live baseline or paper portfolios.

Production ORB improvement ideas are tested independently by the Kiso
`baseline-improvements` shadow module in `src/shadow_research.cljs`. Enable it in
the normal shadow research options without changing `src/strategy.cljs`:

```json
{
  "shadowResearch": {
    "baseline-improvements": true
  }
}
```

The matrix evaluates 0/25/50/75/100 bps initial-risk floors, long/short and
index/non-index scopes, volume/VWAP/candle confirmations, and strict
SP500/XYZ100 regime gates. It reports 0/2/5/10 bps costs, rolling validation,
drawdown and symbol/day cohorts. The strict regime gates reject missing
point-in-time index bars rather than treating absence as confirmation.
Nothing in this module changes the production baseline or opens paper trades.

The `baseline-tail-close` Kiso research module evaluates production ORB exits at
15:45, 15:50, 15:55 and 16:00 using the last completed bar available at each
cutoff. Stop/target rules remain unchanged, and missing candles do not get
invented or forward-filled. It is research-only; production close remains
16:00 unless this module passes cost and walk-forward evidence.

The tests compile the Kiso strategy, run it through the JavaScript backend, bundle
the Worker, and execute it inside real Miniflare/workerd. They verify strategy edge
cases, body and symbol validation, secret redaction, admin notification auth,
synthetic feeds, and the authenticated market bridge.

The scoped Miniflare dependency is pinned and its known vulnerable transitive
`sharp`/`undici` versions are overridden in `package.json`. Do not replace this with
unbounded `npm audit fix --force`.

## API

| Method | Path | Purpose |
| --- | --- | --- |
| `GET` | `/api/health` | Runtime health |
| `GET` | `/api/config` | Public provider/channel capability list; never secrets |
| `GET` | `/api/demo?seed=42` | Deterministic synthetic datasets |
| `POST` | `/api/analyze` | Validate and analyze OHLCV bars with Kiso strategy |
| `POST` | `/api/backtest` | Synthetic backtest |
| `POST` | `/api/backtest` | fake, Yahoo, or CSV-dataset backtest |
| `POST` | `/api/monitor/tick` | Clojure monitor transition for completed bars |
| `POST` | `/api/monitor/ack` | Persist per-channel delivery results in monitor state |
| `POST` | `/api/monitor/summary` | Clojure close summary |
| `POST` | `/api/market` | Yahoo or authenticated Futu fetch |
| `POST` | `/api/notify` | Server-side notification dispatch |

Workers do not provide SMTP sockets. Email parity therefore uses an authenticated
HTTPS email-upstream service with the SMTP host, port, TLS, login, and recipients
kept server-side.

Requests use stable JSON errors. Unknown errors never include stack traces or
credentials.

## Production boundary

Miniflare validates workerd-compatible behavior, not Cloudflare account policy,
provider entitlement, availability, load, or production secret storage. Before a
real deployment:

1. configure Cloudflare secrets/bindings and `ALLOWED_ORIGIN`;
2. set and use `ADMIN_TOKEN` from trusted automation;
3. restrict egress and custom webhook origins;
4. persist monitor state in a Durable Object or external transactional store; the
   included in-memory Miniflare state adapter is intentionally not a production queue;
5. add platform rate limits and request authentication for public routes;
6. confirm Yahoo, Futu, exchange, and notification-provider terms;
7. test on Cloudflare staging and monitor provider failures.

See [SECURITY.md](./SECURITY.md) and [THIRD_PARTY_NOTICES.md](./THIRD_PARTY_NOTICES.md).

## Real-time candidate chart

Click a symbol directly in the terminal Assets list, or select one from the
top `Chart` dropdown. The `CHARTS` rail is also available below Events. The
right-side chart drawer uses zero third-party chart dependencies and is
redrawn from completed bars whenever the live monitor updates:

- price and VWAP
- opening-range high/low
- entry, stop and target levels after a signal
- one-minute volume
- MACD line, signal line and histogram

Live polling remains read-only and paper-only. The chart never creates or
changes an order, signal or baseline strategy rule.

## 24x7 collector pilot

The collector is separate from the local trading strategy. It stores all selected
Hyperliquid 1-minute candles in SQLite and writes completed UTC hours as gzip
JSONL archives.

Run the 50-market OrbStack pilot:

```bash
docker compose -f compose.collector.yaml up -d --build
curl http://127.0.0.1:8088/health
curl http://127.0.0.1:8088/metrics
```

Defaults:

- 50 highest-volume `xyz` HIP-3 markets
- pinned index markets (`SP500`, `XYZ100`, `JP225`, `KR200`, `NIFTY`,
  `DXY`, `H100`, `IBOV`), even when they fall outside the top-50 list
- 4 concurrent provider requests
- one collection cycle per minute
- universe snapshot every 15 minutes
- `127.0.0.1:8088`

Pinned index markets additionally retain minute-aligned point-in-time
microstructure in the collector SQLite database: mark, oracle, mid, funding,
open interest, best bid/ask, spread, 10-level depth, micro-price and
micro-price offset. Configure the list with `COLLECTOR_PINNED_MARKETS`.

Data is isolated in the `scalp-watch_collector-data` Docker volume. The current
pilot deliberately records missing candles as metrics gaps rather than filling
them with synthetic prices. Stop it with:

```bash
docker compose -f compose.collector.yaml down
```

### Shadow fair-value gates

Live ORB signals are evaluated independently by:

- `baseline`: existing entry with no fair-value filter
- `shadow-oracle`: directional 25 bps oracle-premium guard
- `shadow-book`: spread/depth plus micro-price direction
- `shadow-combined`: both oracle and book gates

These gates never alter baseline entries. Missing or stale snapshots are recorded
as `missing-data`, not treated as passes. Historical Hyperliquid candles can be
backfilled, but historical L2 books and complete point-in-time oracle snapshots
cannot be reconstructed from the current public API; A/B/C results therefore
begin from snapshots captured by this system.

### DLAQE shadow research

The `src/shadow_research.cljs` ClojureScript module adds five independently
switchable research-only modules to backtests:

- `parity`: checks that batch and event-driven reference exits match.
- `costs`: reports 0/2/5/10/20 bps per-side cost sensitivity in R.
- `reference-orb`: runs the article's 5-minute directional ORB at 2R/5R/10R.
- `statistics`: reports expectancy, payoff, standard error, drawdown, loss
  streak, bootstrap interval and permutation p-value.
- `early-close`: uses explicit shortened-session close times in shadow research
  rather than assuming a normal 16:00 ET close.
- `optimization`: reports loss attribution, entry-filter and exit sweeps,
  retained daily-volume liquidity quartiles, and rolling 10-day/5-day
  walk-forward validation.
- `paper-findings`: applies the PDF's 5-minute direction, 10R/EOD exits,
  14-day ATR stop sweep, 1% account risk, 4× leverage cap and
  $0.0005/share commission to isolated shadow instruments.
- `fixed-index-microstructure`: compares `SP500.US` and `XYZ100.US` using
  5m/15m OR, oracle/book gates, 2R/EOD exits, 0/2/5/10 bps costs, and rolling
  validation. It requires point-in-time snapshots no older than 60 seconds.
- `dynamic-exits`: independently compares VWAP invalidation, OR boundary
  reclaim, MACD histogram flip and a protective trail activated after +0.5R.
  These variants have no fixed profit target; the original stop remains a
  catastrophic cap. This module defaults off because early exits can remove
  profitable EOD drift.
- `entry-confirmation`: reports Volume 2×, 3-bar VWAP slope, 70% candle
  strength, every pair/triple combination, short-only cohorts and cost sweeps.
- `index-regime-exits`: compares `SP500.US`/`XYZ100.US` disagreement exits
  with 1/2/3-bar persistence and +0.25/+0.5/+0.75R activation thresholds.

The ClojureScript baseline strategy remains unchanged. Shadow modules only append
a `shadow` object to backtest responses and persist summaries under
`shadow_research_runs` in `.data/scalp-watch.sqlite`.

Use the local xterm commands:

```text
shadow
shadow on
shadow off
shadow costs off
shadow reference-orb on
```

Module choices are stored as non-secret browser preferences. The initial
configuration enables research modules individually; toggle them when measuring the
performance cost or effect of each experiment. The current shortened-session
policy includes the 2026-11-27 13:00 ET close and can receive additional
explicit dates through the shadow request configuration.

Historical fair-value gate results still require point-in-time snapshots. The
reference 5m/2R/5R/10R study uses candle history only and must be treated as
research evidence, not as a production signal or an execution guarantee.

Optimization acceptance is deliberately stricter than a positive in-sample
average: a candidate must retain positive expectancy in rolling validation,
remain positive after the configured cost sweep, and have a tolerable drawdown.
The retained-volume quartiles are a candle-data proxy only. Point-in-time
spread/depth history remains unavailable unless the collector captured it.

For the Hetzner production mount, apply the production override:

```bash
mkdir -p /app/data/scalp-watch
docker compose \
  -f compose.collector.yaml \
  -f compose.collector.production.yaml \
  up -d --build
```

Build an ARM64 image locally and deploy it without rebuilding on Hetzner:

```bash
scripts/build-collector-arm64.sh
COLLECTOR_HOST=root@188.245.149.147 \
COLLECTOR_SSH_KEY="$HOME/.ssh/hetzner_derivpricer" \
scripts/deploy-collector-hetzner.sh
```

The build uses OrbStack Buildx and exports
`.artifacts/scalp-watch-collector-arm64.tar`. Deployment loads that image on
Hetzner and starts Compose with `--no-build`. Production concurrency defaults to
one request worker to reduce Hyperliquid 429 responses on the shared server IP.
