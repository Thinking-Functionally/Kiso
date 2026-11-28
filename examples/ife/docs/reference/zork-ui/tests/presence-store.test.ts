// @vitest-environment node
/*
 * Domain tests for the ghosts' ledger: TTL, capacity, validation, counts.
 */
import { describe, it, expect } from "vitest";
// @ts-expect-error plain-JS server module without declarations
import { createStore } from "../server/presence.mjs";

const ROOMS = new Set(["WEST-OF-HOUSE", "CELLAR", "ROUND-ROOM"]);
const uid = (n: number) => `aaaa${String(n).padStart(4, "0")}-bea1`;

describe("presence store", () => {
  it("counts sessions per room and in total", () => {
    const s = createStore(ROOMS);
    s.beat(uid(1), "WEST-OF-HOUSE", 1000);
    s.beat(uid(2), "WEST-OF-HOUSE", 1000);
    s.beat(uid(3), "CELLAR", 1000);
    expect(s.aggregate(1000)).toEqual({ v: 1, n: 3, rooms: { "WEST-OF-HOUSE": 2, "CELLAR": 1 } });
  });

  it("expires a session after the TTL, tolerating one lost beat", () => {
    const s = createStore(ROOMS, { ttlMs: 75_000 });
    s.beat(uid(1), "CELLAR", 0);
    expect(s.aggregate(74_000).n).toBe(1);  // one missed 30s beat: still there
    expect(s.aggregate(76_000).n).toBe(0);  // past TTL: the ghost fades
  });

  it("moves a session between rooms without double-counting", () => {
    const s = createStore(ROOMS);
    s.beat(uid(1), "WEST-OF-HOUSE", 0);
    s.beat(uid(1), "CELLAR", 1000);
    expect(s.aggregate(1000)).toEqual({ v: 1, n: 1, rooms: { "CELLAR": 1 } });
  });

  it("rejects invalid ids, invalid rooms, and unknown rooms", () => {
    const s = createStore(ROOMS);
    expect(s.beat("<script>", "CELLAR", 0)).toBe(false);
    expect(s.beat("x", "CELLAR", 0)).toBe(false);              // too short
    expect(s.beat(uid(1), "NOT-A-ROOM", 0)).toBe(false);
    expect(s.beat(uid(1), 42 as unknown as string, 0)).toBe(false);
    expect(s.aggregate(0).n).toBe(0);
  });

  it("caps sessions: the cap-plus-first id is ignored, existing ones may re-beat", () => {
    const s = createStore(ROOMS, { cap: 3 });
    for (let i = 0; i < 3; i++) expect(s.beat(uid(i), "CELLAR", 0)).toBe(true);
    expect(s.beat(uid(99), "CELLAR", 0)).toBe(false);   // over cap: ignored
    expect(s.beat(uid(0), "ROUND-ROOM", 1)).toBe(true); // existing: fine
    expect(s.aggregate(1).n).toBe(3);
  });

  it("frees capacity once ghosts expire", () => {
    const s = createStore(ROOMS, { cap: 1, ttlMs: 10 });
    expect(s.beat(uid(1), "CELLAR", 0)).toBe(true);
    expect(s.beat(uid(2), "CELLAR", 5)).toBe(false);
    expect(s.beat(uid(2), "CELLAR", 20)).toBe(true); // first one expired
  });
});
