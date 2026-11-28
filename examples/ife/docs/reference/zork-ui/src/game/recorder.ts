/*
 * recorder.ts — DEV-only harness that captures the ENGINE turn stream into a
 * run document. It knows nothing about narration: it submits commands through
 * the real input path, listens to the read-only `zork-turn` feed, and records
 * { cmd, outHash, room, dt }. Narration is a wholly separate module
 * (commentary.ts). Install via installRecorder() from main.ts in DEV only.
 */
import { hashTurn, type RunDoc, type RunTurn } from "./replayCore.ts";

interface TurnDetail { cmd: string; fresh: string; room: string | null }

export interface Recorder {
  start(seed: number): void;
  cmd(command: string): Promise<RunTurn>;
  doc(): RunDoc;
  save(): string; // returns JSON and triggers a download
  turnIndex(): number;
}

export function installRecorder(input: HTMLInputElement, now: () => number = Date.now): Recorder {
  let run: RunDoc = { meta: { seed: 0, recordedBy: "Anthropic's Fable 5 model, driven through Claude Code" }, turns: [] };
  let pending: ((d: TurnDetail) => void) | null = null;
  let lastAt = now();

  window.addEventListener("zork-turn", (e) => {
    const detail = (e as CustomEvent<TurnDetail>).detail;
    if (pending) { const r = pending; pending = null; r(detail); }
  });

  const submit = (command: string) =>
    new Promise<TurnDetail>((resolve) => {
      pending = resolve;
      input.value = command;
      input.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
    });

  const rec: Recorder = {
    start(seed) { run = { meta: { seed, recordedBy: run.meta.recordedBy }, turns: [] }; lastAt = now(); },
    async cmd(command) {
      const detail = await submit(command);
      const t = now();
      const turn: RunTurn = { cmd: command, outHash: hashTurn(detail.fresh), room: detail.room, dt: (t - lastAt) / 1000 };
      lastAt = t;
      run.turns.push(turn);
      return turn;
    },
    doc: () => run,
    turnIndex: () => run.turns.length - 1,
    save() {
      const json = JSON.stringify(run, null, 2);
      downloadJson("fable-zork1.run.json", json);
      return json;
    },
  };
  return rec;
}

export function downloadJson(name: string, json: string) {
  const blob = new Blob([json], { type: "application/json" });
  const a = document.createElement("a");
  a.href = URL.createObjectURL(blob);
  a.download = name;
  a.click();
  URL.revokeObjectURL(a.href);
}
