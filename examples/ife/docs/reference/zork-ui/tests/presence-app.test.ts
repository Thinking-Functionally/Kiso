// @vitest-environment node
/*
 * Route-level integration: the REAL handler on an ephemeral port, exercised
 * with real fetch — contract shape, abuse controls, kill switch, and a
 * regression guard that the static app still serves exactly as before.
 */
import { describe, it, expect, beforeAll, afterAll } from "vitest";
import http from "node:http";
import { mkdtempSync, writeFileSync, mkdirSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
// @ts-expect-error plain-JS server modules without declarations
import { createStore } from "../server/presence.mjs";
// @ts-expect-error plain-JS server modules without declarations
import { createApp } from "../server/app.mjs";

const ROOMS = new Set(["WEST-OF-HOUSE", "CELLAR"]);
const uid = (n: number) => `aaaa${String(n).padStart(4, "0")}-bea1`;

let base = "";
let server: http.Server;
let env: Record<string, string | undefined>;

const beat = (body: unknown, headers: Record<string, string> = {}) =>
  fetch(`${base}/presence`, { method: "POST", headers: { "content-type": "application/json", ...headers }, body: typeof body === "string" ? body : JSON.stringify(body) });

beforeAll(async () => {
  const dist = mkdtempSync(join(tmpdir(), "zork-dist-"));
  writeFileSync(join(dist, "index.html"), "<h1>zork</h1>");
  mkdirSync(join(dist, "assets"));
  writeFileSync(join(dist, "assets", "a.js"), "// hashed asset");
  env = {};
  const handler = createApp({ distDir: dist, presence: createStore(ROOMS), env });
  server = http.createServer(handler);
  await new Promise<void>((r) => server.listen(0, "127.0.0.1", r));
  const addr = server.address() as { port: number };
  base = `http://127.0.0.1:${addr.port}`;
});
afterAll(() => new Promise<void>((r) => server.close(() => r())));

describe("POST /presence", () => {
  it("accepts a beat and answers the aggregate contract", async () => {
    const res = await beat({ v: 1, id: uid(1), room: "WEST-OF-HOUSE" });
    expect(res.status).toBe(200);
    expect(res.headers.get("cache-control")).toBe("no-store");
    const body = await res.json();
    expect(body.v).toBe(1);
    expect(body.n).toBeGreaterThanOrEqual(1);
    expect(body.rooms["WEST-OF-HOUSE"]).toBeGreaterThanOrEqual(1);
  });

  it("rejects junk, bad versions, and unknown rooms with 400", async () => {
    expect((await beat("not json")).status).toBe(400);
    expect((await beat({ v: 2, id: uid(2), room: "CELLAR" })).status).toBe(400);
    expect((await beat({ v: 1, id: uid(2), room: "NOT-A-ROOM" })).status).toBe(400);
  });

  it("rejects a foreign Origin with 403 but accepts our own", async () => {
    const forged = await beat({ v: 1, id: uid(3), room: "CELLAR" }, { origin: "https://evil.example" });
    expect(forged.status).toBe(403);
    const own = await beat({ v: 1, id: uid(3), room: "CELLAR" }, { origin: base });
    expect(own.status).toBe(200);
  });

  it("rate-limits a single IP with 429", async () => {
    let last = 0;
    for (let i = 0; i < 15; i++) {
      const res = await beat({ v: 1, id: uid(10 + i), room: "CELLAR" }, { "x-forwarded-for": "203.0.113.9" });
      last = res.status;
      if (last === 429) break;
    }
    expect(last).toBe(429);
  });

  it("answers 503 when the kill switch is thrown", async () => {
    env.PRESENCE_ENABLED = "0";
    expect((await beat({ v: 1, id: uid(40), room: "CELLAR" })).status).toBe(503);
    delete env.PRESENCE_ENABLED;
  });
});

describe("GET /presence", () => {
  it("reads the aggregate without registering", async () => {
    const before = (await (await fetch(`${base}/presence`)).json()).n;
    const after = (await (await fetch(`${base}/presence`)).json()).n;
    expect(after).toBe(before);
  });
});

describe("static serving (regression guard for the refactor)", () => {
  it("serves index.html with no-cache and SPA fallback", async () => {
    const root = await fetch(`${base}/`);
    expect(root.status).toBe(200);
    expect(root.headers.get("cache-control")).toBe("no-cache");
    const spa = await fetch(`${base}/some/deep/route`);
    expect(await spa.text()).toContain("zork");
  });

  it("serves hashed assets as immutable", async () => {
    const res = await fetch(`${base}/assets/a.js`);
    expect(res.status).toBe(200);
    expect(res.headers.get("cache-control")).toContain("immutable");
  });
});
