/*
 * Boots the authentic Z-machine: loads the real Zork I story file and runs it
 * through ifvms' ZVM, driven by the genuine GlkApi and our custom WebGlkOte.
 * Nothing here reimplements game logic — it is the original game, skinned.
 */
import ZVM from "ifvms/dist/zvm.js";
import { WebGlkOte, type WebGlkOteHooks } from "./glkoteWeb.ts";
import { LocalDialog } from "./dialog.ts";

// glkapi.js is loaded as a classic <script> (see index.html) and exposes window.Glk.
const Glk: any = (globalThis as any).Glk;
if (!Glk) throw new Error("GlkApi (window.Glk) not loaded — check vendor/glkapi.js script tag");

export interface BootedGame {
  vm: any;
  glk: any;
  glkote: WebGlkOte;
  dialog: LocalDialog;
}

export async function bootZork(opts: {
  storyUrl: string;
  output: HTMLElement;
  input: HTMLInputElement;
  hooks?: WebGlkOteHooks;
  /**
   * Optional deterministic RNG seed (record/replay only). ifvms' ZVM ships a
   * xorshift32 generator for the Z-machine RANDOM opcode; a non-zero seed
   * switches it off Math.random onto a reproducible stream, so the same seed
   * plus the same commands replays bit-for-bit. Seeding the interpreter is a
   * standard feature (cf. Frotz's -s); the story file stays untouched.
   */
  seed?: number;
}): Promise<BootedGame> {
  const resp = await fetch(opts.storyUrl);
  if (!resp.ok) throw new Error(`Failed to load story file: ${resp.status}`);
  const storyBytes = new Uint8Array(await resp.arrayBuffer());

  const vm = new ZVM();
  const dialog = new LocalDialog();
  const glkote = new WebGlkOte({
    output: opts.output,
    input: opts.input,
    hooks: opts.hooks,
  });

  const options = {
    vm,
    Glk,
    GlkOte: glkote,
    Dialog: dialog,
  };

  // Same handshake as the reference ifvms driver:
  // prepare() loads the story, Glk.init() boots the display and calls vm.init().
  vm.prepare(storyBytes, options);
  Glk.init(options);

  // Seed AFTER boot so the deterministic stream begins at the first turn,
  // regardless of any RANDOM the story runs during its own init.
  if (opts.seed != null && opts.seed !== 0) vm.xorshift_seed = opts.seed | 0;

  return { vm, glk: Glk, glkote, dialog };
}
