#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
HOST="${COLLECTOR_HOST:-root@188.245.149.147}"
SSH_KEY="${COLLECTOR_SSH_KEY:-$HOME/.ssh/hetzner_derivpricer}"
REMOTE_DIR="${COLLECTOR_REMOTE_DIR:-/opt/scalp-watch-collector}"
IMAGE_TAR="${COLLECTOR_IMAGE_TAR:-$ROOT/.artifacts/scalp-watch-collector-arm64.tar}"
SSH=(ssh -o BatchMode=yes -o StrictHostKeyChecking=yes -i "$SSH_KEY" "$HOST")
SCP=(scp -o BatchMode=yes -o StrictHostKeyChecking=yes -i "$SSH_KEY")

"$ROOT/scripts/build-collector-arm64.sh"

"${SSH[@]}" "install -d -m 0755 $REMOTE_DIR/scripts $REMOTE_DIR/collector /app/data/scalp-watch"
"${SCP[@]}" \
  "$ROOT/compose.collector.yaml" \
  "$ROOT/compose.collector.production.yaml" \
  "$HOST:$REMOTE_DIR/"
"${SCP[@]}" \
  "$ROOT/scripts/collector.mjs" \
  "$ROOT/scripts/collector-core.mjs" \
  "$ROOT/scripts/collector-stream.mjs" \
  "$ROOT/scripts/collector-event-store.mjs" \
  "$HOST:$REMOTE_DIR/scripts/"
"${SCP[@]}" "$ROOT/collector/Dockerfile" "$HOST:$REMOTE_DIR/collector/"
"${SCP[@]}" "$IMAGE_TAR" "$HOST:$REMOTE_DIR/collector-arm64.tar"

"${SSH[@]}" \
  "cd $REMOTE_DIR && \
   docker load -i collector-arm64.tar && \
   docker compose -f compose.collector.yaml -f compose.collector.production.yaml up -d --no-build && \
   docker compose -f compose.collector.yaml -f compose.collector.production.yaml ps"
