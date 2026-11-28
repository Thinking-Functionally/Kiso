/*
 * app.mjs — the HTTP handler behind server.js, as a factory so tests can run
 * the real routes in-process. Two jobs:
 *   1. POST/GET /presence — the ghosts endpoint (see presence.mjs)
 *   2. static serving of the built Vite app (unchanged behaviour: SPA
 *      fallback, immutable /assets/, no-cache index.html)
 */
import { readFile } from "node:fs/promises";
import { join, extname, normalize, sep } from "node:path";

const TYPES = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".mjs": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".z3": "application/octet-stream",
  ".png": "image/png",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".gif": "image/gif",
  ".svg": "image/svg+xml",
  ".ico": "image/x-icon",
  ".woff": "font/woff",
  ".woff2": "font/woff2",
  ".ttf": "font/ttf",
  ".map": "application/json; charset=utf-8",
  ".wasm": "application/wasm",
};

const BODY_LIMIT = 2048; // presence beats are ~80 bytes; 2 kB is generous

/** Read a request body, aborting past the limit. Resolves to a string or null. */
function readBody(req, limit) {
  return new Promise((resolve) => {
    let size = 0;
    const chunks = [];
    req.on("data", (c) => {
      size += c.length;
      if (size > limit) { req.destroy(); resolve(null); return; }
      chunks.push(c);
    });
    req.on("end", () => resolve(Buffer.concat(chunks).toString("utf8")));
    req.on("error", () => resolve(null));
  });
}

/** Zero-dependency per-IP token bucket, LRU-capped so memory stays bounded. */
function createRateLimiter({ perMinute = 10, maxBuckets = 5_000 } = {}) {
  const buckets = new Map(); // ip -> {tokens, ts}
  return (ip, now) => {
    let b = buckets.get(ip);
    if (b) buckets.delete(ip); // re-insert for LRU order
    else {
      if (buckets.size >= maxBuckets) buckets.delete(buckets.keys().next().value);
      b = { tokens: perMinute, ts: now };
    }
    b.tokens = Math.min(perMinute, b.tokens + ((now - b.ts) / 60_000) * perMinute);
    b.ts = now;
    buckets.set(ip, b);
    if (b.tokens < 1) return false;
    b.tokens -= 1;
    return true;
  };
}

/**
 * @param {{distDir: string, presence: import("./presence.mjs").createStore extends (...a:any)=>infer R ? R : never,
 *          env?: Record<string, string|undefined>, now?: () => number}} deps
 */
export function createApp({ distDir, presence, env = process.env, now = Date.now }) {
  const allowBeat = createRateLimiter();

  const json = (res, status, body) => {
    res.writeHead(status, { "content-type": "application/json; charset=utf-8", "cache-control": "no-store" });
    res.end(JSON.stringify(body));
  };

  return async (req, res) => {
    try {
      const pathname = decodeURIComponent(new URL(req.url, "http://localhost").pathname);

      if (pathname === "/presence") {
        if (env.PRESENCE_ENABLED === "0") return json(res, 503, { v: 1, error: "disabled" });
        // same-origin: when a browser sends Origin, it must match our host
        const origin = req.headers.origin;
        if (origin && req.headers.host && new URL(origin).host !== req.headers.host) {
          return json(res, 403, { v: 1, error: "origin" });
        }
        if (req.method === "GET") return json(res, 200, presence.aggregate(now()));
        if (req.method !== "POST") return json(res, 400, { v: 1, error: "method" });
        const ip = (req.headers["x-forwarded-for"] ?? "").split(",")[0].trim() || req.socket.remoteAddress || "?";
        if (!allowBeat(ip, now())) return json(res, 429, { v: 1, error: "rate" });
        const raw = await readBody(req, BODY_LIMIT);
        if (raw === null) return json(res, 400, { v: 1, error: "body" });
        let msg;
        try { msg = JSON.parse(raw); } catch { return json(res, 400, { v: 1, error: "json" }); }
        if (!msg || msg.v !== 1 || !presence.beat(msg.id, msg.room, now())) {
          return json(res, 400, { v: 1, error: "beat" });
        }
        return json(res, 200, presence.aggregate(now()));
      }

      // ── static app (behaviour unchanged from the original server.js) ──
      let filePath = pathname;
      if (filePath.endsWith("/")) filePath += "index.html";
      let file = normalize(join(distDir, filePath));
      // prevent path traversal outside dist/
      if (file !== distDir && !file.startsWith(distDir + sep)) {
        res.writeHead(403);
        return res.end("Forbidden");
      }
      let body;
      try {
        body = await readFile(file);
      } catch {
        file = join(distDir, "index.html"); // SPA fallback
        body = await readFile(file);
      }
      // vite hashes /assets/ filenames, so they can cache forever (and Cloudflare's
      // edge will hold them); index.html must always revalidate so deploys land.
      const cache = file.endsWith("index.html") ? "no-cache"
        : pathname.startsWith("/assets/") ? "public, max-age=31536000, immutable"
        : "public, max-age=3600";
      res.writeHead(200, {
        "content-type": TYPES[extname(file)] || "application/octet-stream",
        "cache-control": cache,
      });
      res.end(body);
    } catch (err) {
      res.writeHead(500);
      res.end("Internal Server Error");
      console.error(err);
    }
  };
}
