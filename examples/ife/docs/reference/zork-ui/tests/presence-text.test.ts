/*
 * The whisper composer: every priority branch, the spoiler law, pluralization,
 * rotation, and DOM safety.
 */
import { describe, it, expect } from "vitest";
import { presenceLine, type PresenceLineInput } from "../src/game/presenceText.ts";

const agg = (n: number, rooms: Record<string, number> = {}) => ({ v: 1 as const, n, rooms });
const ALL = new Set(["SURFACE", "HOUSE", "CELLAR", "MAZE", "DEPTHS", "HADES", "DAM", "RIVER", "MINE"]);

const compose = (over: Partial<PresenceLineInput> & { agg: PresenceLineInput["agg"] }) =>
  presenceLine({ prev: null, here: null, seenSections: ALL, lastSection: null, ...over });

describe("gating", () => {
  it("hides below two adventurers, whatever the rooms say", () => {
    expect(compose({ agg: agg(0) })).toBeNull();
    expect(compose({ agg: agg(1, { "WEST-OF-HOUSE": 1 }) })).toBeNull();
  });
});

describe("company (priority 1)", () => {
  it("whispers about a companion in your room", () => {
    const r = compose({ agg: agg(2, { "CELLAR": 2 }), here: "CELLAR" })!;
    expect(r.html).toContain("another adventurer is here with you");
  });
  it("pluralizes companions", () => {
    expect(compose({ agg: agg(3, { "CELLAR": 3 }), here: "CELLAR" })!.html).toContain("two others are here with you");
    expect(compose({ agg: agg(5, { "CELLAR": 5 }), here: "CELLAR" })!.html).toContain("4 others are here with you");
  });
  it("beats a simultaneous arrival event", () => {
    const r = compose({ agg: agg(3, { "CELLAR": 2, "MAZE-1": 1 }), prev: agg(2), here: "CELLAR" })!;
    expect(r.html).toContain("here with you");
  });
});

describe("events (priority 2)", () => {
  it("announces an arrival", () => {
    expect(compose({ agg: agg(3, { "MAZE-1": 3 }), prev: agg(2) })!.html).toContain("a new lantern has been lit");
  });
  it("announces a departure", () => {
    expect(compose({ agg: agg(2, { "MAZE-1": 2 }), prev: agg(3) })!.html).toContain("a lantern has gone out");
  });
  it("announces a descent when totals hold steady", () => {
    const prev = agg(2, { "WEST-OF-HOUSE": 2 });
    const now = agg(2, { "WEST-OF-HOUSE": 1, "CELLAR": 1 });
    expect(compose({ agg: now, prev })!.html).toContain("one has just gone below");
  });
  it("stays quiet on the very first beat", () => {
    const r = compose({ agg: agg(3, { "MAZE-1": 3 }), prev: null })!;
    expect(r.html).not.toContain("lantern");
  });
});

describe("region flavor (priority 3)", () => {
  it("names a discovered region in the narrator's voice", () => {
    const r = compose({ agg: agg(2, { "MAZE-1": 1, "WEST-OF-HOUSE": 1 }), here: "WEST-OF-HOUSE" })!;
    expect(r.html).toContain("one is lost in the maze");
    expect(r.section).toBe("MAZE");
  });
  it("never names a region the player has not discovered (the spoiler law)", () => {
    const r = compose({ agg: agg(2, { "TREASURE-ROOM": 1, "WEST-OF-HOUSE": 1 }), here: "WEST-OF-HOUSE", seenSections: new Set(["SURFACE"]) })!;
    expect(r.html).not.toContain("maze");
    expect(r.html).toContain("the others are somewhere in the dark below");
  });
  it("skips your own section — you know where you are", () => {
    const r = compose({ agg: agg(2, { "MAZE-1": 1, "MAZE-3": 1 }), here: "MAZE-5" })!;
    expect(r.html).not.toContain("lost in the maze"); // both ghosts share your section
  });
  it("rotates between occupied sections, never repeating when there are alternatives", () => {
    const world = { agg: agg(3, { "MAZE-1": 1, "CELLAR": 1, "WEST-OF-HOUSE": 1 }), here: "WEST-OF-HOUSE" };
    const first = compose({ ...world, lastSection: null })!;
    const second = compose({ ...world, lastSection: first.section })!;
    const third = compose({ ...world, lastSection: second.section })!;
    expect(first.section).not.toBe(second.section);
    expect([first.section, second.section].sort()).toEqual(["CELLAR", "MAZE"]);
    expect(third.section).toBe(first.section); // full cycle of the two
  });
  it("pluralizes region flavor", () => {
    expect(compose({ agg: agg(3, { "MAZE-1": 2, "WEST-OF-HOUSE": 1 }), here: "WEST-OF-HOUSE" })!.html).toContain("two are lost in the maze");
    expect(compose({ agg: agg(4, { "MAZE-1": 3, "WEST-OF-HOUSE": 1 }), here: "WEST-OF-HOUSE" })!.html).toContain("3 are lost in the maze");
  });
});

describe("rumors and fallback (priorities 4-5)", () => {
  it("keeps surface strangers vague when nothing is discovered", () => {
    const r = compose({ agg: agg(2, { "FOREST-1": 2 }), here: null, seenSections: new Set() })!;
    expect(r.html).toContain("the others are out there somewhere");
  });
  it("falls back to the plain split with empty room data", () => {
    const r = compose({ agg: agg(2, {}) })!;
    expect(r.html).toBe(`<span class="pb-n">2</span> adventurers wander the Empire`);
  });
});

describe("DOM safety", () => {
  it("never leaks room ids into the visible text", () => {
    const r = compose({ agg: agg(2, { "TREASURE-ROOM": 1, "SQUEEKY-ROOM": 1 }), seenSections: new Set() })!;
    expect(r.html).not.toContain("TREASURE");
    expect(r.html).not.toContain("SQUEEKY");
  });
});
