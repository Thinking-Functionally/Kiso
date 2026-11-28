/*
 * map.ts — the Zork I adapter over the extracted automap library
 * (src/automap/). This file owns everything game-specific: the section
 * tables (validated by tools/validate-ids.mjs), the curated portals, and the
 * bridge from engine RoomChange events to the library's discover() calls.
 */
import type { Room, GameObject, RoomChange } from "../engine/roomState.ts";
import { createAutomap, type Automap } from "if-automap";

const SAVE_KEY = "zork1:map";

// ── the Empire in sections, the way the Infocom hand-maps split it ──────────
// Every room belongs to exactly ONE section. Only same-section exits shape the
// layout; a passage to another section renders as a labelled stub instead, so
// the geometry of one region can never distort another.
export type SectionId = "SURFACE" | "HOUSE" | "CELLAR" | "MAZE" | "DEPTHS" | "HADES" | "DAM" | "RIVER" | "MINE";
export const SECTIONS: { id: SectionId; name: string }[] = [
  { id: "SURFACE", name: "SURFACE" }, { id: "HOUSE", name: "HOUSE" }, { id: "CELLAR", name: "CELLAR" },
  { id: "MAZE", name: "MAZE" }, { id: "DEPTHS", name: "DEPTHS" }, { id: "HADES", name: "HADES" },
  { id: "DAM", name: "DAM" }, { id: "RIVER", name: "RIVER" }, { id: "MINE", name: "MINE" },
];
// each section's canonical front door — used as the layout anchor when discovered
export const ANCHORS: Record<SectionId, string> = {
  SURFACE: "WEST-OF-HOUSE", HOUSE: "LIVING-ROOM", CELLAR: "CELLAR", MAZE: "MAZE-1", DEPTHS: "ROUND-ROOM",
  HADES: "ENTRANCE-TO-HADES", DAM: "DAM-ROOM", RIVER: "RIVER-1", MINE: "SLIDE-ROOM",
};
export const REGION: Record<string, SectionId> = {
  // surface
  "CANYON-VIEW": "SURFACE",
  "CLEARING": "SURFACE",
  "EAST-OF-HOUSE": "SURFACE",
  "FOREST-1": "SURFACE",
  "FOREST-2": "SURFACE",
  "FOREST-3": "SURFACE",
  "GRATING-CLEARING": "SURFACE",
  "MOUNTAINS": "SURFACE",
  "NORTH-OF-HOUSE": "SURFACE",
  "PATH": "SURFACE",
  "SOUTH-OF-HOUSE": "SURFACE",
  "STONE-BARROW": "SURFACE",
  "UP-A-TREE": "SURFACE",
  "WEST-OF-HOUSE": "SURFACE",
  // house
  "ATTIC": "HOUSE",
  "KITCHEN": "HOUSE",
  "LIVING-ROOM": "HOUSE",
  // cellar
  "CELLAR": "CELLAR",
  "EAST-OF-CHASM": "CELLAR",
  "GALLERY": "CELLAR",
  "STUDIO": "CELLAR",
  "TROLL-ROOM": "CELLAR",
  // maze
  "CYCLOPS-ROOM": "MAZE",
  "DEAD-END-1": "MAZE",
  "DEAD-END-2": "MAZE",
  "DEAD-END-3": "MAZE",
  "DEAD-END-4": "MAZE",
  "GRATING-ROOM": "MAZE",
  "MAZE-1": "MAZE",
  "MAZE-10": "MAZE",
  "MAZE-11": "MAZE",
  "MAZE-12": "MAZE",
  "MAZE-13": "MAZE",
  "MAZE-14": "MAZE",
  "MAZE-15": "MAZE",
  "MAZE-2": "MAZE",
  "MAZE-3": "MAZE",
  "MAZE-4": "MAZE",
  "MAZE-5": "MAZE",
  "MAZE-6": "MAZE",
  "MAZE-7": "MAZE",
  "MAZE-8": "MAZE",
  "MAZE-9": "MAZE",
  "STRANGE-PASSAGE": "MAZE",
  "TREASURE-ROOM": "MAZE",
  // depths
  "CHASM-ROOM": "DEPTHS",
  "DAMP-CAVE": "DEPTHS",
  "DEEP-CANYON": "DEPTHS",
  "DOME-ROOM": "DEPTHS",
  "EGYPT-ROOM": "DEPTHS",
  "ENGRAVINGS-CAVE": "DEPTHS",
  "EW-PASSAGE": "DEPTHS",
  "LOUD-ROOM": "DEPTHS",
  "MIRROR-ROOM-2": "DEPTHS",
  "NARROW-PASSAGE": "DEPTHS",
  "NORTH-TEMPLE": "DEPTHS",
  "NS-PASSAGE": "DEPTHS",
  "ROUND-ROOM": "DEPTHS",
  "SOUTH-TEMPLE": "DEPTHS",
  "TINY-CAVE": "DEPTHS",
  "TORCH-ROOM": "DEPTHS",
  "WINDING-PASSAGE": "DEPTHS",
  // hades
  "ENTRANCE-TO-HADES": "HADES",
  "LAND-OF-LIVING-DEAD": "HADES",
  // dam
  "DAM-BASE": "DAM",
  "DAM-LOBBY": "DAM",
  "DAM-ROOM": "DAM",
  "IN-STREAM": "DAM",
  "MAINTENANCE-ROOM": "DAM",
  "RESERVOIR": "DAM",
  "RESERVOIR-NORTH": "DAM",
  "RESERVOIR-SOUTH": "DAM",
  "STREAM-VIEW": "DAM",
  // river
  "ARAGAIN-FALLS": "RIVER",
  "CANYON-BOTTOM": "RIVER",
  "CLIFF-MIDDLE": "RIVER",
  "END-OF-RAINBOW": "RIVER",
  "ON-RAINBOW": "RIVER",
  "RIVER-1": "RIVER",
  "RIVER-2": "RIVER",
  "RIVER-3": "RIVER",
  "RIVER-4": "RIVER",
  "RIVER-5": "RIVER",
  "SANDY-BEACH": "RIVER",
  "SANDY-CAVE": "RIVER",
  "SHORE": "RIVER",
  "WHITE-CLIFFS-NORTH": "RIVER",
  "WHITE-CLIFFS-SOUTH": "RIVER",
  // mine
  "ATLANTIS-ROOM": "MINE",
  "BAT-ROOM": "MINE",
  "COLD-PASSAGE": "MINE",
  "DEAD-END-5": "MINE",
  "GAS-ROOM": "MINE",
  "LADDER-BOTTOM": "MINE",
  "LADDER-TOP": "MINE",
  "LOWER-SHAFT": "MINE",
  "MACHINE-ROOM": "MINE",
  "MINE-1": "MINE",
  "MINE-2": "MINE",
  "MINE-3": "MINE",
  "MINE-4": "MINE",
  "MINE-ENTRANCE": "MINE",
  "MIRROR-ROOM-1": "MINE",
  "SHAFT-ROOM": "MINE",
  "SLIDE-ROOM": "MINE",
  "SMALL-CAVE": "MINE",
  "SMELLY-ROOM": "MINE",
  "SQUEEKY-ROOM": "MINE",
  "TIMBER-ROOM": "MINE",
  "TWISTING-PASSAGE": "MINE",
};
// passages the game resolves in code ("routine" exits with no target in the
// data) that players still expect on a map — the classics, hand-curated. The
// maze's one-way drops are deliberately left out; the maze is meant to disorient.
export const PORTALS: [string, string, string][] = [
  ["LIVING-ROOM", "DOWN", "CELLAR"],            // the trap door
  ["GRATING-CLEARING", "DOWN", "GRATING-ROOM"], // the grating
  ["STUDIO", "UP", "KITCHEN"],                  // up the chimney
];

export class GameMap {
  private map: Automap;

  constructor(
    el: HTMLElement,
    rooms: Record<string, Room>,
    private objects: Record<string, GameObject>,
    saveKey = SAVE_KEY,
  ) {
    el.style.setProperty("--automap-font", "var(--term-font)");
    el.style.setProperty("--automap-scrollbar", "var(--term-fg-dim)");
    this.map = createAutomap(el, {
      rooms,
      sections: SECTIONS.map((s) => ({ ...s, anchor: ANCHORS[s.id] })),
      regions: REGION,
      portals: PORTALS,
      saveKey,
      onGo: (dir) => window.dispatchEvent(new CustomEvent("zork-go", { detail: dir })),
    });
    if (import.meta.env.DEV) { // dev oracle: dump layout for invariant checks
      (window as unknown as Record<string, unknown>).__mapDump = () => this.map.dump().nodes;
    }
  }

  destroy() { this.map.destroy(); }
  visited(): Set<string> { return this.map.visited(); }

  discover(c: RoomChange) {
    const items = c.contents.map((oid) => this.objects[oid]?.name ?? oid.toLowerCase().replace(/-/g, " ")).filter(Boolean);
    this.map.discover(c.room.id, items);
  }
}
