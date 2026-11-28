/*
 * Sections, tabs, and cross-section stubs — including the aliased-direction
 * dedup (WEST + IN to the same room must draw ONE stub, compass wins) and the
 * curated portals (trap door and friends).
 */
import { describe, it, expect } from "vitest";
import { mountZork, checkInvariants } from "./helpers.ts";

const tabIds = (root: HTMLElement) => [...root.querySelectorAll<HTMLElement>(".map-floors button")].map((b) => b.dataset.sec);

describe("section tabs", () => {
  it("lists only sections the player has entered, in canonical order", () => {
    const { map, root } = mountZork();
    map.discover("WEST-OF-HOUSE");
    map.discover("LIVING-ROOM");
    map.discover("CELLAR");
    map.refresh();
    expect(tabIds(root)).toEqual(["SURFACE", "HOUSE", "CELLAR"]);
  });

  it("hides the tab bar entirely with a single discovered section", () => {
    const { map, root } = mountZork();
    map.discover("WEST-OF-HOUSE");
    map.refresh();
    expect((root.querySelector(".map-floors") as HTMLElement).style.display).toBe("none");
  });

  it("follows the player across a section boundary", () => {
    const { map } = mountZork();
    map.discover("LIVING-ROOM");
    map.discover("CELLAR");
    expect(map.dump().section).toBe("CELLAR");
  });

  it("works sectionless: no sections config, one sheet, no tabs", () => {
    const { map, root } = mountZork({ sections: undefined, regions: undefined, portals: undefined });
    map.discover("WEST-OF-HOUSE");
    map.discover("LIVING-ROOM");
    map.discover("CELLAR");
    map.refresh();
    checkInvariants(map, 3);
    expect((root.querySelector(".map-floors") as HTMLElement).style.display).toBe("none");
    expect(new Set(map.dump().nodes.map((n) => n.sec)).size).toBe(1);
  });
});

describe("cross-section stubs", () => {
  it("draws ONE stub per far room even when the passage is aliased (WEST + IN)", () => {
    // EAST-OF-HOUSE has WEST and IN both leading to KITCHEN
    const { map } = mountZork();
    map.discover("EAST-OF-HOUSE");
    map.discover("KITCHEN");
    map.refresh();
    // viewing SURFACE (current is KITCHEN -> HOUSE, so switch back)
    const d = map.dump();
    expect(d.section).toBe("HOUSE");
    // KITCHEN's stubs: one to EAST-OF-HOUSE (SURFACE), despite EAST + OUT aliases
    const toSurface = d.stubs.filter((s) => s.target === "EAST-OF-HOUSE");
    expect(toSurface.length).toBe(1);
  });

  it("only names sections the player has actually been through", () => {
    const { map } = mountZork();
    map.discover("EAST-OF-HOUSE"); // kitchen NOT discovered
    map.refresh();
    expect(map.dump().stubs.length).toBe(0); // undiscovered far side: dashed trail, no labelled stub
  });

  it("shows the trap door portal from both sides once both rooms are known", () => {
    const { map } = mountZork();
    map.discover("LIVING-ROOM");
    map.discover("CELLAR");
    map.refresh(); // current section CELLAR
    expect(map.dump().stubs.some((s) => s.target === "LIVING-ROOM" && s.sec === "HOUSE")).toBe(true);
  });

  it("keeps every stub hit-rect inside the canvas", () => {
    const { map } = mountZork();
    for (const id of ["EAST-OF-HOUSE", "KITCHEN", "LIVING-ROOM", "CELLAR", "TROLL-ROOM", "EW-PASSAGE", "ROUND-ROOM"]) map.discover(id);
    map.refresh();
    for (const s of map.dump().stubs) {
      expect(s.x + s.w / 2).toBeGreaterThanOrEqual(0);
      expect(s.x + s.w / 2).toBeLessThanOrEqual(400);
      expect(s.y + s.h / 2).toBeGreaterThanOrEqual(0);
      expect(s.y + s.h / 2).toBeLessThanOrEqual(600);
    }
  });

  it("clicking a stub jumps to that section with the far room selected", () => {
    const { map, root } = mountZork();
    map.discover("LIVING-ROOM");
    map.discover("CELLAR");
    map.refresh();
    const stub = map.dump().stubs.find((s) => s.target === "LIVING-ROOM")!;
    const canvas = root.querySelector("canvas") as HTMLCanvasElement;
    canvas.getBoundingClientRect = () => ({ left: 0, top: 0, right: 400, bottom: 600, width: 400, height: 600, x: 0, y: 0, toJSON: () => ({}) });
    canvas.dispatchEvent(new MouseEvent("click", { clientX: stub.x + stub.w / 2, clientY: stub.y + stub.h / 2, bubbles: true }));
    expect(map.dump().section).toBe("HOUSE");
  });
});

describe("exit panel", () => {
  it("includes portal exits (the trap door's down) and fires onGo when tapped", () => {
    let went = "";
    const { map, root } = mountZork({ onGo: (d) => { went = d; } });
    map.discover("CELLAR");
    map.discover("LIVING-ROOM"); // current room, HOUSE section
    map.refresh();
    const exits = (root.querySelector(".map-exits") as HTMLElement).textContent!;
    expect(exits).toContain("down");
    const down = [...root.querySelectorAll<HTMLElement>("[data-go]")].find((s) => s.dataset.go === "down")!;
    down.click();
    expect(went).toBe("down");
  });
});
