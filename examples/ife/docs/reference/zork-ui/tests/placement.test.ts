/*
 * Placement semantics on small hand-built worlds: direction-true layout,
 * collision push along the exit's own direction, stairs flattened to
 * diagonals, one-way reverse hangs, self-loops, unknown rooms.
 */
import { describe, it, expect } from "vitest";
import type { AutomapRoom } from "if-automap";
import { mount, checkInvariants } from "./helpers.ts";

const world = (defs: Record<string, Record<string, string>>): Record<string, AutomapRoom> =>
  Object.fromEntries(Object.entries(defs).map(([id, exits]) => [id, {
    id, name: id.toLowerCase().replace(/-/g, " "),
    exits: Object.fromEntries(Object.entries(exits).map(([d, to]) => [d, { to }])),
  }]));

const at = (map: ReturnType<typeof mount>["map"], id: string) => {
  const n = map.dump().nodes.find((n) => n.id === id);
  if (!n) throw new Error(`${id} not placed`);
  return n;
};

describe("direction-true placement", () => {
  it("puts a north exit's room north, east east, and diagonals diagonal", () => {
    const rooms = world({
      HUB: { NORTH: "N", EAST: "E", SW: "D" },
      N: { SOUTH: "HUB" }, E: { WEST: "HUB" }, D: { NE: "HUB" },
    });
    const { map } = mount({ rooms });
    for (const id of ["HUB", "N", "E", "D"]) map.discover(id);
    expect([at(map, "N").x, at(map, "N").y]).toEqual([0, -1]);
    expect([at(map, "E").x, at(map, "E").y]).toEqual([1, 0]);
    expect([at(map, "D").x, at(map, "D").y]).toEqual([-1, 1]);
  });

  it("pushes further along the SAME direction when the cell is taken", () => {
    // HUB has two norths (via alias dirs NORTH and NE->... use two rooms both north of hub via chain)
    const rooms = world({
      A: { EAST: "B", SE: "C" },
      B: { WEST: "A", SOUTH: "C2" },
      C: { NW: "A" },
      C2: { NORTH: "B" },
    });
    // C wants (1,1); C2 (from B at (1,0), SOUTH) also wants (1,1): pushed to (1,2) or C parked later
    const { map } = mount({ rooms });
    for (const id of ["A", "B", "C", "C2"]) map.discover(id);
    const nodes = checkInvariants(map, 4);
    const c = nodes.find((n) => n.id === "C")!, c2 = nodes.find((n) => n.id === "C2")!;
    const cells = new Set([`${c.x},${c.y}`, `${c2.x},${c2.y}`]);
    expect(cells.size).toBe(2);
    // both stay on the south-east side of A, never drifting to an unrelated side
    expect(c.y).toBeGreaterThan(0);
    expect(c2.y).toBeGreaterThan(0);
  });

  it("flattens stairs onto the sheet as diagonals", () => {
    const rooms = world({ TOP: { DOWN: "BOTTOM" }, BOTTOM: { UP: "TOP" } });
    const { map } = mount({ rooms });
    map.discover("TOP"); map.discover("BOTTOM");
    expect([at(map, "BOTTOM").x, at(map, "BOTTOM").y]).toEqual([1, 1]); // DOWN -> SE
  });

  it("hangs a one-way-entered room off its known neighbour", () => {
    // SLIDE drops one-way into PIT; PIT has no exit back
    const rooms = world({ START: { EAST: "SLIDE" }, SLIDE: { WEST: "START", DOWN: "PIT" }, PIT: {} });
    const { map } = mount({ rooms });
    map.discover("START"); map.discover("SLIDE"); map.discover("PIT");
    const p = at(map, "PIT");
    const s = at(map, "SLIDE");
    expect([p.x - s.x, p.y - s.y]).toEqual([1, 1]); // hung SE of the slide, stair-style
  });

  it("survives self-loop exits", () => {
    const rooms = world({ LOOP: { NORTH: "LOOP", EAST: "OUT" }, OUT: { WEST: "LOOP" } });
    const { map } = mount({ rooms });
    map.discover("LOOP"); map.discover("OUT");
    checkInvariants(map, 2);
  });

  it("places rooms missing from the room data (parked, named by id)", () => {
    const rooms = world({ KNOWN: {} });
    const { map } = mount({ rooms });
    map.discover("KNOWN");
    map.discover("GHOST-ROOM");
    const nodes = checkInvariants(map, 2);
    expect(nodes.some((n) => n.id === "GHOST-ROOM")).toBe(true);
  });
});
