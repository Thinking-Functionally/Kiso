/*
 * Layout invariants over the REAL Zork I room graph: every discovered room is
 * placed exactly once, never two rooms on one cell of a section, regardless of
 * discovery order or subset. This is the fuzz that reviewed the extraction —
 * now it runs on every deploy.
 */
import { describe, it, expect } from "vitest";
import { ZORK_ROOMS, mountZork, rng, shuffled, checkInvariants, secOf } from "./helpers.ts";

const ALL_IDS = Object.keys(ZORK_ROOMS);

describe("layout invariants (real Zork graph)", () => {
  it("places all 110 rooms with no overlaps when fully discovered", () => {
    const { map } = mountZork();
    for (const id of ALL_IDS) map.discover(id);
    checkInvariants(map, ALL_IDS.length);
  });

  it("holds under 40 shuffled discovery orders", () => {
    const rand = rng(1234);
    for (let round = 0; round < 40; round++) {
      const { map, el } = mountZork();
      for (const id of shuffled(ALL_IDS, rand)) map.discover(id);
      checkInvariants(map, ALL_IDS.length);
      el.remove();
    }
  });

  it("holds under 150 random subsets", () => {
    const rand = rng(99);
    for (let round = 0; round < 150; round++) {
      const subset = ALL_IDS.filter(() => rand() < 0.35);
      if (!subset.length) continue;
      const { map, el } = mountZork();
      for (const id of subset) map.discover(id);
      checkInvariants(map, subset.length);
      el.remove();
    }
  });

  it("holds under 60 random walks from West of House over real exits", () => {
    const rand = rng(4242);
    for (let round = 0; round < 60; round++) {
      const { map, el } = mountZork();
      let at = "WEST-OF-HOUSE";
      const seen = new Set([at]);
      map.discover(at);
      for (let step = 0; step < 80; step++) {
        const exits = Object.values(ZORK_ROOMS[at]?.exits ?? {}).map((e) => e.to).filter((to): to is string => !!to && !!ZORK_ROOMS[to]);
        if (!exits.length) break;
        at = exits[Math.floor(rand() * exits.length)];
        seen.add(at);
        map.discover(at);
      }
      checkInvariants(map, seen.size);
      el.remove();
    }
  });

  it("is deterministic when every section anchor is discovered", () => {
    const rand = rng(7);
    const base = (() => {
      const { map } = mountZork();
      for (const id of ALL_IDS) map.discover(id);
      return new Map(map.dump().nodes.map((n) => [n.id, `${n.x},${n.y}`]));
    })();
    for (let round = 0; round < 5; round++) {
      const { map, el } = mountZork();
      for (const id of shuffled(ALL_IDS, rand)) map.discover(id);
      for (const n of map.dump().nodes) expect(`${n.id}@${n.x},${n.y}`).toBe(`${n.id}@${base.get(n.id)}`);
      el.remove();
    }
  });

  it("never lets another section shift a section's anchor from the origin", () => {
    const { map } = mountZork();
    for (const id of ALL_IDS) map.discover(id);
    const at = new Map(map.dump().nodes.map((n) => [n.id, n]));
    // every canonical anchor sits at its own section's (0,0)
    for (const [sec, anchor] of [["HOUSE", "LIVING-ROOM"], ["CELLAR", "CELLAR"], ["MAZE", "MAZE-1"], ["DEPTHS", "ROUND-ROOM"]] as const) {
      const n = at.get(anchor)!;
      expect(`${n.sec}:${n.x},${n.y}`).toBe(`${sec}:0,0`);
    }
  });

  it("parks a room with no same-section connection instead of losing it", () => {
    const { map } = mountZork();
    map.discover("MAZE-1");
    map.discover("TREASURE-ROOM"); // no discovered connection to MAZE-1
    const nodes = checkInvariants(map, 2);
    const tr = nodes.find((n) => n.id === "TREASURE-ROOM")!;
    expect(tr.sec).toBe("MAZE");
    expect(tr.y).toBeGreaterThan(0); // parked south of the section cloud
  });

  it("keeps every room in its assigned section", () => {
    const { map } = mountZork();
    for (const id of ALL_IDS) map.discover(id);
    for (const n of map.dump().nodes) expect(n.sec).toBe(secOf(n.id));
  });
});
