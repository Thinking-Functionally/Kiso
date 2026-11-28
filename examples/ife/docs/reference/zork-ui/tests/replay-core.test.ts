// @vitest-environment node
/*
 * Pure record/replay core: normalization + hashing (the sync guard), pacing,
 * and the run/commentary separation validators.
 */
import { describe, it, expect } from "vitest";
import { readFileSync } from "node:fs";
import {
  normalizeOutput, hashTurn, hashText, paceDelay, typeSchedule, PACE_MIN, PACE_MAX,
  isTravel, watchDelay, TRAVEL_PACE,
  splitWords, streamStep, notedDelay, STREAM_MS_PER_WORD, STREAM_MAX_MS, NOTE_BEAT,
  assertRunClean, assertCommentaryClean, type RunDoc,
} from "../src/game/replayCore.ts";

describe("sync guard (normalize + hash)", () => {
  it("ignores whitespace, prompts, and case", () => {
    const a = "West of House\n>  You are standing in an OPEN field.\n\n";
    const b = ">West of House\nYou   are standing in an open field.";
    expect(normalizeOutput(a)).toBe(normalizeOutput(b));
    expect(hashTurn(a)).toBe(hashTurn(b));
  });
  it("changes when the game content changes", () => {
    expect(hashTurn("You are in the cellar.")).not.toBe(hashTurn("You are in the attic."));
  });
  it("is a stable 8-hex digest", () => {
    expect(hashText("open mailbox")).toMatch(/^[0-9a-f]{8}$/);
    expect(hashText("open mailbox")).toBe(hashText("open mailbox"));
  });
});

describe("pacing", () => {
  it("clamps recorded think-time to a watchable window", () => {
    expect(paceDelay(0.1, 1)).toBe(PACE_MIN);
    expect(paceDelay(100, 1)).toBe(PACE_MAX);
    expect(paceDelay(3, 1)).toBe(3000);
  });
  it("divides by the speed multiplier", () => {
    expect(paceDelay(4, 2)).toBe(2000);
    expect(paceDelay(4, 4)).toBe(1000);
  });
  it("schedules a type-out across the command length", () => {
    expect(typeSchedule("go", 40)).toEqual([40, 80]);
    expect(typeSchedule("")).toEqual([]);
  });
});

describe("watchability pacing", () => {
  it("classifies pure movement as travel", () => {
    for (const c of ["n", "north", "se", "up", "down", "enter", "west"]) expect(isTravel(c)).toBe(true);
    for (const c of ["take painting", "kill troll with sword", "open window", "move rug"]) expect(isTravel(c)).toBe(false);
  });
  it("breezes past travel turns and lingers on real beats", () => {
    expect(watchDelay("north", 100, 1)).toBe(TRAVEL_PACE);           // long recorded dt ignored for travel
    expect(watchDelay("take painting", 4, 1)).toBe(paceDelay(4, 1)); // a beat keeps full pacing
    expect(watchDelay("north", 100, 3)).toBe(Math.round(TRAVEL_PACE / 3)); // speed still divides travel
  });
});

describe("thought streaming", () => {
  it("splits a thought into words, empty-safe", () => {
    expect(splitWords("  the troll  falls\nhard ")).toEqual(["the", "troll", "falls", "hard"]);
    expect(splitWords("   ")).toEqual([]);
    expect(splitWords("")).toEqual([]);
  });
  it("streams short thoughts at the nominal chat cadence", () => {
    expect(streamStep(10)).toBe(STREAM_MS_PER_WORD);
    expect(streamStep(0)).toBe(0);
  });
  it("compresses long thoughts to land inside the cap", () => {
    const n = 200;
    const step = streamStep(n);
    expect(step).toBeLessThan(STREAM_MS_PER_WORD);
    expect(step * n).toBeLessThanOrEqual(STREAM_MAX_MS + n); // rounding slack
  });
  it("paces noted turns with a fixed reading beat, not the recorded dt", () => {
    expect(notedDelay("take painting", 1)).toBe(NOTE_BEAT);
    expect(notedDelay("north", 1)).toBe(TRAVEL_PACE); // travel stays brisk even when noted
    expect(notedDelay("take painting", 2)).toBe(NOTE_BEAT / 2);
  });
});

const runDoc = (): RunDoc => ({
  meta: { seed: 1980, recordedBy: "Anthropic's Fable 5 model, driven through Claude Code" },
  turns: [
    { cmd: "open mailbox", outHash: "abcd1234", room: "WEST-OF-HOUSE", dt: 6.5 },
    { cmd: "read leaflet", outHash: "ef567890", room: "WEST-OF-HOUSE", dt: 4 },
  ],
});

describe("separation validators", () => {
  it("accepts a clean run and clean commentary", () => {
    const run = runDoc();
    expect(() => assertRunClean(run)).not.toThrow();
    expect(() => assertCommentaryClean({ honesty: "x", chapters: [{ turn: 1, title: "the leaflet" }], byTurn: { "0": { line: "ritual", think: "the leaflet first" } } }, run)).not.toThrow();
  });
  it("rejects narration leaking into the run file", () => {
    const run = runDoc();
    (run.turns[0] as unknown as Record<string, unknown>).think = "leaked";
    expect(() => assertRunClean(run)).toThrow(/narration leaked/);
  });
  it("rejects engine data leaking into commentary", () => {
    const run = runDoc();
    expect(() => assertCommentaryClean({ honesty: "x", chapters: [], byTurn: { "0": { line: "a", think: "b", cmd: "open mailbox" } } }, run)).toThrow(/engine data leaked/);
  });
  it("rejects commentary pointing at a nonexistent turn", () => {
    const run = runDoc();
    expect(() => assertCommentaryClean({ honesty: "x", chapters: [], byTurn: { "9": { line: "a", think: "b" } } }, run)).toThrow(/no such run turn/);
  });
  it("rejects an out-of-range chapter", () => {
    const run = runDoc();
    expect(() => assertCommentaryClean({ honesty: "x", chapters: [{ turn: 99, title: "nope" }], byTurn: {} }, run)).toThrow(/out-of-range/);
  });
});

describe("the committed Fable recording", () => {
  const run = JSON.parse(readFileSync("public/replay/fable-zork1.run.json", "utf8"));
  const commentary = JSON.parse(readFileSync("public/replay/fable-zork1.commentary.json", "utf8"));

  it("is a clean engine artifact with no narration leaked in", () => {
    expect(() => assertRunClean(run)).not.toThrow();
    expect(run.meta.seed).toBe(2026);
  });
  it("keeps commentary separate and pointing only at real turns", () => {
    expect(() => assertCommentaryClean(commentary, run)).not.toThrow();
  });
  it("has a note for every turn (this run is fully narrated)", () => {
    expect(Object.keys(commentary.byTurn).length).toBe(run.turns.length);
  });
});
