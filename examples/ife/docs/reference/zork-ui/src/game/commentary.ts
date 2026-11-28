/*
 * commentary.ts — the ISOLATED narration layer. It never touches the engine,
 * the story file, or the transcript node. On the RECORDING side it collects
 * Fable's thoughts keyed by turn index; on the REPLAY side (phase C) it owns
 * its own overlay DOM. The game runs identically whether this layer exists or
 * not — that is the whole point, and replayCore's separation validators
 * enforce it.
 */
import { downloadJson } from "./recorder.ts";
import type { CommentaryDoc, Note } from "./replayCore.ts";

const HONESTY =
  "Written turn by turn by Anthropic's Fable 5 model as it played, each thought committed " +
  "before the command was sent and its outcome known — the model's own words at the moment " +
  "of choice, not a raw readout of internal tokens. The model knows this game; RNG is live " +
  "and seeded for faithful replay; no retakes, so deaths and wrong turns stay in.";

export interface CommentaryRecorder {
  note(turnIndex: number, line: string, think: string): void;
  mark(turnIndex: number, title: string): void;
  doc(): CommentaryDoc;
  save(): string;
}

export function installCommentaryRecorder(): CommentaryRecorder {
  const doc: CommentaryDoc = { honesty: HONESTY, chapters: [], byTurn: {} };
  return {
    note(turnIndex, line, think) {
      const n: Note = { line, think };
      doc.byTurn[String(turnIndex)] = n;
    },
    mark(turnIndex, title) { doc.chapters.push({ turn: turnIndex, title }); },
    doc: () => doc,
    save() {
      const json = JSON.stringify(doc, null, 2);
      downloadJson("fable-zork1.commentary.json", json);
      return json;
    },
  };
}
