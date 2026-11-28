/*
 * replayer.ts — spectator playback. Feeds the recorded commands into the REAL
 * engine (seeded to match), so scenes/map/audio react live and the state is
 * genuine — then any keypress hands the live session to the viewer.
 *
 * The commentary is a strictly separate layer: it renders into overlays this
 * module creates, NEVER into the transcript (#output). Delete the overlays and
 * the game is untouched — that is the honesty boundary, as code.
 *
 * Fable's thoughts render as a chat feed: each turn's deliberation streams in
 * word by word BEFORE the command is typed, the way it was written during the
 * live recording — think first, then act.
 */
import {
  watchDelay, notedDelay, typeSchedule, splitWords, streamStep, hashTurn,
  type RunDoc, type CommentaryDoc, type Note,
} from "./replayCore.ts";

interface TurnDetail { fresh: string; room: string | null }

export class Replayer {
  private speed = 1;
  private paused = false;
  private stopped = false;
  private idx = 0;
  private seekTarget = 0;
  private els: { feed: HTMLElement; controls: HTMLElement } | null = null;
  private waiters: ((d: TurnDetail) => void)[] = [];

  constructor(
    private input: HTMLInputElement,
    private terminal: HTMLElement,
    private run: RunDoc,
    private commentary: CommentaryDoc,
  ) {}

  start() {
    this.buildUi();
    // any genuine keypress = take over
    window.addEventListener("keydown", this.onTakeover, true);
    this.input.addEventListener("focus", () => { /* focus alone doesn't take over */ });
    window.addEventListener("zork-turn", this.onTurn);
    this.loop();
  }

  private onTurn = (e: Event) => {
    const detail = (e as CustomEvent<TurnDetail>).detail;
    const w = this.waiters; this.waiters = [];
    for (const r of w) r(detail);
  };
  private nextTurn(): Promise<TurnDetail> { return new Promise((r) => this.waiters.push(r)); }

  private onTakeover = (e: KeyboardEvent) => {
    if (!e.isTrusted || this.stopped) return;
    // only a deliberate plain keypress means "let me play" — modifier chords
    // (cmd+tab, option dead keys, screenshots) and lone modifiers do not
    if (e.metaKey || e.ctrlKey || e.altKey) return;
    if (["Shift", "Alt", "Meta", "Control", "CapsLock", "Escape", "Dead"].includes(e.key) || /^F\d+$/.test(e.key)) return;
    this.takeover();
  };

  private takeover() {
    this.stopped = true;
    window.removeEventListener("keydown", this.onTakeover, true);
    window.removeEventListener("zork-turn", this.onTurn);
    // the commentary layer vanishes entirely — nothing it did survives
    this.els?.feed.remove();
    this.els?.controls.remove();
    this.els = null;
    this.input.disabled = false;
    this.input.focus();
  }

  private async loop() {
    for (; this.idx < this.run.turns.length && !this.stopped; this.idx++) {
      await this.settleWhilePaused();
      if (this.stopped) return;
      const turn = this.run.turns[this.idx];
      const seeking = this.idx < this.seekTarget; // fast-forwarding to a chapter
      const note = this.commentary.byTurn[String(this.idx)];
      if (!seeking && note) await this.streamNote(note);
      if (this.stopped) return;
      if (!seeking) await this.typeOut(turn.cmd);
      if (this.stopped) return;
      const done = this.nextTurn();
      this.submit(turn.cmd);
      const detail = await done;
      // sync guard: the live output must match what was recorded, or we stop
      // and say so rather than pretend the run is still on the rails
      if (!this.checkSync(detail.fresh, this.idx)) { this.desync(); return; }
      const wait = note ? notedDelay(turn.cmd, this.speed) : watchDelay(turn.cmd, turn.dt, this.speed);
      // re-check: a chapter jump may have arrived mid-turn
      await this.delay(this.idx < this.seekTarget ? 0 : wait);
    }
    if (!this.stopped) this.finish();
  }

  private desync() {
    this.stopped = true;
    window.removeEventListener("zork-turn", this.onTurn);
    this.status("the run has drifted from its recording — press any key to take over");
  }

  // typing: animate into the real input, char by char
  private async typeOut(cmd: string) {
    this.input.value = "";
    const sched = typeSchedule(cmd);
    for (let i = 0; i < cmd.length; i++) {
      if (this.stopped) return;
      if (this.idx < this.seekTarget) { this.input.value = cmd; return; } // chapter jump: no animation
      await this.delay(sched[0]);
      this.input.value = cmd.slice(0, i + 1);
    }
    await this.delay(180);
  }

  private submit(cmd: string) {
    this.input.value = cmd;
    this.input.dispatchEvent(new KeyboardEvent("keydown", { key: "Enter", bubbles: true }));
  }

  // one chat message: FABLE tag + caption at once, then the thought streamed
  // word by word like tokens arriving. Pause and speed apply mid-stream.
  private async streamNote(note: Note) {
    if (!this.els) return;
    const msg = document.createElement("div"); msg.className = "rp-msg";
    const head = document.createElement("div");
    const tag = document.createElement("span"); tag.className = "rp-tag"; tag.textContent = "FABLE ·";
    const line = document.createElement("span"); line.className = "rp-line"; line.textContent = note.line;
    head.append(tag, line);
    const think = document.createElement("div"); think.className = "rp-think";
    const txt = document.createTextNode("");
    think.append(txt);
    msg.append(head, think);
    this.els.feed.appendChild(msg);
    this.scrollFeed();

    const words = splitWords(note.think);
    const step = streamStep(words.length);
    for (let i = 0; i < words.length; i++) {
      await this.settleWhilePaused();
      if (this.stopped || !this.els) return;
      if (this.idx < this.seekTarget) { txt.data = note.think; break; } // chapter jump: land the rest instantly
      txt.data = words.slice(0, i + 1).join(" ");
      this.scrollFeed();
      await this.delay(step / Math.max(0.1, this.speed));
    }
    this.scrollFeed();
  }

  private status(text: string) {
    if (!this.els) return;
    const s = document.createElement("div"); s.className = "rp-msg rp-status"; s.textContent = text;
    this.els.feed.appendChild(s);
    this.scrollFeed();
  }

  private scrollFeed() { if (this.els) this.els.feed.scrollTop = this.els.feed.scrollHeight; }

  private finish() {
    this.status("the lantern is yours now — press any key to play on");
  }

  private buildUi() {
    const feed = document.createElement("div"); feed.id = "replay-commentary";

    const controls = document.createElement("div"); controls.id = "replay-controls";
    const mk = (label: string, on: () => void) => { const b = document.createElement("button"); b.textContent = label; b.onclick = (e) => { e.stopPropagation(); on(); }; return b; };
    const playPause = mk("❚❚", () => { this.paused = !this.paused; playPause.textContent = this.paused ? "▶" : "❚❚"; if (!this.paused) this.releasePause(); });
    const speedBtn = mk("1×", () => { this.speed = this.speed === 1 ? 2 : this.speed === 2 ? 4 : 1; speedBtn.textContent = `${this.speed}×`; });
    const chapters = document.createElement("select");
    chapters.innerHTML = `<option value="">chapters…</option>` + this.commentary.chapters.map((c) => `<option value="${c.turn}">${c.title}</option>`).join("");
    chapters.onchange = () => { const t = Number(chapters.value); if (Number.isInteger(t)) this.jumpTo(t); };
    controls.append(playPause, speedBtn, chapters);

    const promptLine = this.terminal.querySelector("#prompt-line");
    this.terminal.insertBefore(feed, promptLine);
    this.terminal.insertBefore(controls, promptLine);
    this.input.disabled = true; // watch mode: the feeder types; a keypress re-enables via takeover
    this.els = { feed, controls };
  }

  // jump: fast-forward through intervening turns (delays collapsed, no type-out
  // or commentary), then resume normal pacing at the chapter. Ahead-only,
  // because the engine can't rewind without a full re-feed from the seed.
  private jumpTo(target: number) {
    if (target <= this.idx || this.stopped) return;
    this.seekTarget = target;
    this.paused = false;
  }

  private releasePause() { /* the settle loop polls this.paused */ }
  private async settleWhilePaused() { while (this.paused && !this.stopped) await this.delay(120); }

  private delay(ms: number): Promise<void> { return new Promise((r) => setTimeout(r, Math.max(0, ms))); }

  /** Verify a turn's live output matches the recording; returns false on drift. */
  checkSync(fresh: string, turnIdx: number): boolean {
    return hashTurn(fresh) === this.run.turns[turnIdx]?.outHash;
  }
}
