# Third-party and IP notices

## OpenBell / orb-ntfy reference

The local `docs/reference/OpenBell/README.md` describes an MIT-licensed project
and its documented ORB rules. Scalp Watch is a clean reimplementation of public
behavioral specifications. No Python implementation, GIF, PNG, CSV fixture,
notification copy, logo, or upstream package text is copied into the application.
The reference directory's README is retained only as research context.

The application uses the independent `Scalp Watch` name and marks the behavior as
non-official/inspired by. It does not claim endorsement by or affiliation with the
reference project or its author.

## Runtime and browser dependencies

- `@thinking-functionally/kiso` is provided by this repository and is MIT licensed.
- `@xterm/xterm` and `@xterm/addon-fit` are used through package dependencies and
  retain their package licenses.
- Miniflare, Vite and esbuild are used through package dependencies and retain their
  package licenses.
- Exact dependency versions and transitive integrity metadata are recorded in
  `package-lock.json`.

No third-party source is vendored into this directory. License texts installed by
npm are governed by each dependency's package metadata.

## Market data and notifications

Provider data remains subject to each exchange/provider's redistribution,
display, storage, and commercial-use terms. Yahoo access through a convenience
HTTP endpoint does not grant exchange entitlement. A Shioaji integration requires
the operator's own account and agreement. Scalp Watch's supported live provider is a
separate Futu OpenD bridge; its account, SDK, subscription and redistribution terms
must be verified by the operator.

Synthetic datasets are fabricated by Scalp Watch for testing and do not originate
from the reference CSV files. Notification providers require separate account
terms; their tokens and webhook URLs are secrets.
