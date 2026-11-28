/*
 * replayCore.ts — the pure, DOM-free, engine-free heart of record/replay.
 * Everything here is a plain function so the whole thing is unit-tested with
 * no browser: output normalization + hashing (the sync guard), playback
 * pacing, and the run/commentary separation validators.
 *
 * Deliberately holds NO narration logic and NO engine access — it only knows
 * about turn text and timing.
 */

// ── types: two deliberately separate documents ──────────────────────────────
export interface RunTurn { cmd: string; outHash: string; room: string | null; dt: number }
export interface RunDoc { meta: { seed: number; recordedBy: string }; turns: RunTurn[] }

export interface Note { line: string; think: string }
export interface CommentaryDoc {
  honesty: string;
  chapters: { turn: number; title: string }[];
  byTurn: Record<string, Note>;
}

// ── the sync guard: normalize, then hash ────────────────────────────────────
/** Collapse cosmetic differences (whitespace, the status line, trailing prompt)
 *  so the hash reflects game CONTENT, not layout. */
export function normalizeOutput(raw: string): string {
  return raw
    .replace(/\r/g, "")
    .replace(/[ \t]+/g, " ")
    .replace(/ *\n */g, "\n")
    .replace(/\n{2,}/g, "\n")
    .replace(/^>+ */gm, "")
    .trim()
    .toLowerCase();
}

/** FNV-1a 32-bit — synchronous and deterministic (crypto.subtle is async and
 *  overkill for a drift check). Returns 8-hex-char digest. */
export function hashText(s: string): string {
  let h = 0x811c9dc5;
  for (let i = 0; i < s.length; i++) {
    h ^= s.charCodeAt(i);
    h = Math.imul(h, 0x01000193);
  }
  return (h >>> 0).toString(16).padStart(8, "0");
}

export const hashTurn = (raw: string): string => hashText(normalizeOutput(raw));

// ── playback pacing ─────────────────────────────────────────────────────────
export const PACE_MIN = 1500;
export const PACE_MAX = 6000;

/** How long to wait after a turn, honouring the recorded thinking time but
 *  clamped to a watchable range and divided by the speed multiplier. */
export function paceDelay(dt: number, speed: number): number {
  const clamped = Math.min(PACE_MAX, Math.max(PACE_MIN, dt * 1000));
  return Math.round(clamped / Math.max(0.1, speed));
}

// Pure movement commands are travel, not drama: a watchable run breezes past
// them and spends its seconds on combat, treasure, and real decisions.
const MOVE_CMDS = new Set([
  "n", "s", "e", "w", "ne", "nw", "se", "sw", "u", "d", "up", "down",
  "north", "south", "east", "west", "northeast", "northwest", "southeast", "southwest",
  "enter", "in", "out", "exit", "cross", "climb",
]);
export const TRAVEL_PACE = 900;

export function isTravel(cmd: string): boolean {
  return MOVE_CMDS.has(cmd.trim().toLowerCase());
}

/** Pace a turn for watchability: travel turns get a short fixed beat; anything
 *  with a real decision, fight, or item gets the full recorded pacing. */
export function watchDelay(cmd: string, dt: number, speed: number): number {
  if (isTravel(cmd)) return Math.round(TRAVEL_PACE / Math.max(0.1, speed));
  return paceDelay(dt, speed);
}

/** Type-out schedule for a command: ms offset for each character. */
export function typeSchedule(cmd: string, msPerChar = 52): number[] {
  return Array.from({ length: cmd.length }, (_, i) => (i + 1) * msPerChar);
}

// ── thought streaming ───────────────────────────────────────────────────────
// A noted turn streams the thought word by word (like tokens arriving in a
// chat) BEFORE the command is typed — deliberation visibly precedes action.
export const STREAM_MS_PER_WORD = 123;
export const STREAM_MAX_MS = 11600;
export const NOTE_BEAT = 2200;

export function splitWords(text: string): string[] {
  const t = text.trim();
  return t ? t.split(/\s+/) : [];
}

/** Per-word reveal interval for an n-word thought: nominal chat cadence,
 *  compressed so even a long thought lands inside STREAM_MAX_MS. */
export function streamStep(wordCount: number, msPerWord = STREAM_MS_PER_WORD): number {
  if (wordCount <= 0) return 0;
  return Math.round(Math.min(msPerWord, STREAM_MAX_MS / wordCount));
}

/** Post-turn beat for a turn that carried a streamed thought. The recorded dt
 *  is Fable's live authoring time (often minutes) — meaningless for pacing —
 *  so the beat is a fixed reading pause for the game's response instead. */
export function notedDelay(cmd: string, speed: number): number {
  return Math.round((isTravel(cmd) ? TRAVEL_PACE : NOTE_BEAT) / Math.max(0.1, speed));
}

// ── separation validators (the boundary as code) ────────────────────────────
/** The run document must be a PURE engine artifact: no narration fields. */
export function assertRunClean(run: unknown): asserts run is RunDoc {
  const r = run as RunDoc;
  if (!r || !Array.isArray(r.turns)) throw new Error("run: missing turns[]");
  for (const [i, t] of r.turns.entries()) {
    if (typeof t.cmd !== "string" || typeof t.outHash !== "string") throw new Error(`run turn ${i}: missing cmd/outHash`);
    if ("line" in t || "think" in t || "chapters" in t) throw new Error(`run turn ${i}: narration leaked into the run file`);
  }
}

/** The commentary must hold ONLY narration and reference real turns. */
export function assertCommentaryClean(comm: unknown, run: RunDoc): asserts comm is CommentaryDoc {
  const c = comm as CommentaryDoc;
  if (!c || typeof c.byTurn !== "object") throw new Error("commentary: missing byTurn");
  for (const [k, note] of Object.entries(c.byTurn)) {
    const idx = Number(k);
    if (!Number.isInteger(idx) || idx < 0 || idx >= run.turns.length) throw new Error(`commentary turn ${k}: no such run turn`);
    if ("cmd" in note || "outHash" in note) throw new Error(`commentary turn ${k}: engine data leaked into narration`);
    if (typeof note.line !== "string" || typeof note.think !== "string") throw new Error(`commentary turn ${k}: missing line/think`);
  }
  for (const ch of c.chapters ?? []) {
    if (!Number.isInteger(ch.turn) || ch.turn < 0 || ch.turn >= run.turns.length) throw new Error(`chapter "${ch.title}": out-of-range turn`);
  }
}
