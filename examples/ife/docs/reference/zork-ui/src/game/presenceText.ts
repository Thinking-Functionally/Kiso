/*
 * presenceText.ts — the whisper composer. Turns two presence aggregates
 * (this beat, last beat) into one line of narrator copy. Pure function, all
 * the voice lives here, every branch unit-tested.
 *
 * Spoiler law: a region is named ONLY if this player has discovered it
 * (seenSections). Ghosts in places you haven't found stay a rumor. Your own
 * room is always fair game. Nothing client-supplied reaches the DOM: the
 * output is built from fixed strings and integers.
 */
import { REGION } from "../ui/map.ts";
import type { PresenceAggregate } from "./presence.ts";

const BELOW = new Set(["CELLAR", "MAZE", "DEPTHS", "HADES", "DAM", "RIVER", "MINE"]);

// [one of them, two of them] — counts past two reuse the plural with a digit
const FLAVOR: Record<string, [string, string]> = {
  SURFACE: ["one wanders the forest above", "two wander the forest above"],
  HOUSE: ["one is inside the white house", "two are inside the white house"],
  CELLAR: ["one lingers in the cellar", "two linger in the cellar"],
  MAZE: ["one is lost in the maze", "two are lost in the maze"],
  DEPTHS: ["one walks the deep halls", "two walk the deep halls"],
  HADES: ["one stands at the gates of Hades", "two stand at the gates of Hades"],
  DAM: ["one is up at the Dam", "two are up at the Dam"],
  RIVER: ["one braves the Frigid River", "two brave the Frigid River"],
  MINE: ["one digs through the coal mine", "two dig through the coal mine"],
};

export interface PresenceLineInput {
  agg: PresenceAggregate;
  prev: PresenceAggregate | null;
  here: string | null;
  seenSections: ReadonlySet<string>;
  lastSection: string | null;
}

const secOf = (room: string): string | undefined => (REGION as Record<string, string>)[room];

function sectionCounts(agg: PresenceAggregate): Record<string, number> {
  const out: Record<string, number> = {};
  for (const [room, c] of Object.entries(agg.rooms)) {
    const sec = secOf(room);
    if (sec) out[sec] = (out[sec] ?? 0) + c;
  }
  return out;
}

const belowCount = (agg: PresenceAggregate) =>
  Object.entries(sectionCounts(agg)).reduce((sum, [sec, c]) => sum + (BELOW.has(sec) ? c : 0), 0);

/** Compose the strip's line, or null to hide it. */
export function presenceLine({ agg, prev, here, seenSections, lastSection }: PresenceLineInput): { html: string; section: string | null } | null {
  if (!agg || agg.n < 2) return null;
  const count = `<span class="pb-n">${agg.n}</span> adventurers wander the Empire`;
  const line = (whisper: string, section: string | null = lastSection) => ({ html: `${count} · ${whisper}`, section });

  // 1 — company: someone is standing in YOUR room
  const hereCount = here ? (agg.rooms[here] ?? 0) : 0;
  if (hereCount >= 2) {
    const others = hereCount - 1;
    return line(others === 1 ? "another adventurer is here with you"
      : others === 2 ? "two others are here with you"
      : `${others} others are here with you`);
  }

  // 2 — events: what changed since the last beat
  if (prev) {
    if (agg.n > prev.n) return line("a new lantern has been lit");
    if (agg.n < prev.n) return line("a lantern has gone out");
    if (belowCount(agg) > belowCount(prev)) return line("one has just gone below");
  }

  // 3 — region flavor: rotate over occupied sections you have DISCOVERED
  const secCount = sectionCounts(agg);
  const mySec = here ? secOf(here) : undefined;
  const candidates = Object.keys(secCount).filter((s) => s !== mySec && seenSections.has(s) && FLAVOR[s]).sort();
  if (candidates.length) {
    const idx = (candidates.indexOf(lastSection ?? "") + 1) % candidates.length;
    const sec = candidates[idx];
    const c = secCount[sec];
    const [one, two] = FLAVOR[sec];
    return { html: `${count} · ${c <= 1 ? one : c === 2 ? two : two.replace(/^two/, String(c))}`, section: sec };
  }

  // 4 — ghosts only in places you haven't found: keep them a rumor
  const unknownOccupied = Object.keys(secCount).filter((s) => s !== mySec);
  if (unknownOccupied.length) {
    return line(unknownOccupied.some((s) => BELOW.has(s))
      ? "the others are somewhere in the dark below"
      : "the others are out there somewhere");
  }

  // 5 — nothing to whisper: the plain split
  const below = belowCount(agg);
  return { html: below > 0 ? `${count} · ${below} below ground` : count, section: lastSection };
}
