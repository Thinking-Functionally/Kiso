# Security model

## Browser boundary

- The browser receives only non-secret configuration capabilities.
- The terminal rejects control characters from untrusted output before xterm writes.
- The app does not use `innerHTML` for data.
- Strategy preferences are stored in `localStorage`; provider and notification
  credentials are never stored there.
- The page uses a restrictive CSP and does not load market data from arbitrary
  client-supplied origins.

## Worker boundary

- JSON content type, body size, symbol shape, bar schema, and numeric ranges are
  validated before work.
- Live market symbols are restricted to Taiwan Yahoo symbol syntax.
- The Worker exposes a fixed Yahoo endpoint. Redirects are rejected for the
  Futu bridge.
- User-supplied webhook URLs are not accepted. A production operator pins a custom
  webhook URL to an exact origin in `WEBHOOK_ALLOWLIST`.
- Discord and Slack webhook URLs are restricted to their official hostnames.
- Fixed provider hosts are used for Telegram, LINE, Pushover, and ntfy.
- Notification destinations require `ADMIN_TOKEN` in environments where that
  binding is set.
- Errors are stable and generic; response bodies do not include stack traces or
  injected secrets.
- In-memory rate limiting protects local/demo usage. A production deployment must
  add Cloudflare-level request authentication and rate limiting.
- Monitor transition state is passed explicitly through the local API. A production
  scheduler must persist it in a Durable Object or external transactional store;
  a Worker isolate is not a reliable dedupe ledger.

## Secrets and deployment

Never commit `.dev.vars`, `.env`, browser tokens, Shioaji credentials, webhook
URLs with embedded secrets, or provider responses containing private account data.
Use separate development/staging/production bindings and rotate any exposed value.

The Futu bridge is deliberately responsible for OpenD access,
subscription/entitlement handling, and broker credentials. Keep it private behind
an authenticated, allowlisted HTTPS endpoint.

SMTP is similarly isolated behind `EMAIL_UPSTREAM_URL`. The public Worker must not
contain SMTP passwords, unrestricted recipient input, or a generic relay endpoint.

## Financial risk

Scalp Watch is a research/notification tool. It does not place trades. Delayed
quotes, stale bars, API errors, clock drift, partial market holidays, false
signals, missing fees, taxes and slippage can produce materially misleading
results. Synthetic backtests are not performance evidence.

## Reporting

Do not open public issues containing credentials, account identifiers, private
position data, webhook URLs, or unredacted upstream responses. Revoke exposed
credentials first, then report a minimized description through the repository's
private security channel.
