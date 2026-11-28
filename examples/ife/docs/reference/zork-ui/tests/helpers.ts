import { readFileSync } from "node:fs";
import { createAutomap, type AutomapOptions, type Automap, type AutomapRoom } from "if-automap";
import { SECTIONS, ANCHORS, REGION, PORTALS } from "../src/ui/map.ts";

export const ZORK_ROOMS: Record<string, AutomapRoom> = JSON.parse(readFileSync("public/rooms.json", "utf8"));

export const ZORK_CONFIG = {
  sections: SECTIONS.map((s) => ({ ...s, anchor: ANCHORS[s.id] })),
  regions: REGION as Record<string, string>,
  portals: PORTALS,
};

export const secOf = (id: string) => (REGION as Record<string, string>)[id] ?? "SURFACE";

/** Mount an automap in jsdom with a working stage size. */
export function mount(opts: Partial<AutomapOptions> & { rooms: AutomapOptions["rooms"] }): { map: Automap; el: HTMLElement; root: HTMLElement } {
  const el = document.createElement("div");
  document.body.appendChild(el);
  const map = createAutomap(el, { heartbeatMs: 0, saveKey: null, ...opts });
  const root = (el.shadowRoot?.firstElementChild ?? el) as HTMLElement;
  const stage = root.querySelector(".map-stage") as HTMLElement;
  Object.defineProperty(stage, "clientWidth", { value: 400, configurable: true });
  Object.defineProperty(stage, "clientHeight", { value: 600, configurable: true });
  return { map, el, root };
}

export function mountZork(extra: Partial<AutomapOptions> = {}) {
  return mount({ rooms: ZORK_ROOMS, ...ZORK_CONFIG, ...extra });
}

/** Deterministic PRNG so fuzz failures are reproducible. */
export function rng(seed: number) {
  let st = seed >>> 0;
  return () => { st = (st * 1664525 + 1013904223) >>> 0; return st / 2 ** 32; };
}

export function shuffled<T>(arr: T[], rand: () => number): T[] {
  const a = [...arr];
  for (let i = a.length - 1; i > 0; i--) { const j = Math.floor(rand() * (i + 1)); [a[i], a[j]] = [a[j], a[i]]; }
  return a;
}

/** Assert the three layout invariants; returns nodes for further checks. */
export function checkInvariants(map: Automap, expectedCount: number) {
  const { nodes } = map.dump();
  if (nodes.length !== expectedCount) throw new Error(`placed ${nodes.length}/${expectedCount}`);
  const cells = new Map<string, string>();
  for (const n of nodes) {
    if (!Number.isFinite(n.x) || !Number.isFinite(n.y)) throw new Error(`bad coords ${n.id}`);
    const k = `${n.sec}:${n.x},${n.y}`;
    const prev = cells.get(k);
    if (prev) throw new Error(`overlap ${n.id} & ${prev} at ${k}`);
    cells.set(k, n.id);
  }
  return nodes;
}
