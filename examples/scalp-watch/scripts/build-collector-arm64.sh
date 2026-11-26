#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
OUTPUT="${COLLECTOR_IMAGE_TAR:-$ROOT/.artifacts/scalp-watch-collector-arm64.tar}"

mkdir -p "$(dirname "$OUTPUT")"

if ! docker buildx inspect scalp-arm64-builder >/dev/null 2>&1; then
  docker buildx create --name scalp-arm64-builder --driver docker-container
fi
docker buildx inspect --bootstrap scalp-arm64-builder >/dev/null

docker buildx build \
  --builder scalp-arm64-builder \
  --platform linux/arm64 \
  --file "$ROOT/collector/Dockerfile" \
  --tag scalp-watch-collector:arm64 \
  --output "type=docker,dest=$OUTPUT" \
  "$ROOT"

printf 'Built ARM64 image: %s\n' "$OUTPUT"
