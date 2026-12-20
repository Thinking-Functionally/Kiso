FROM node:22-bookworm-slim

WORKDIR /app

COPY scripts/collector.mjs scripts/collector-core.mjs \
     scripts/collector-stream.mjs scripts/collector-event-store.mjs /app/scripts/

ENV NODE_ENV=production \
    COLLECTOR_DATA_DIR=/data \
    COLLECTOR_PORT=8080

EXPOSE 8080

CMD ["node", "--experimental-sqlite", "scripts/collector.mjs"]
