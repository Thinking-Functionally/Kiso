/*
 * Persistence and lifecycle: save/load roundtrip through an injected storage,
 * disabled persistence, corrupted saves, and destroy() cleanup.
 */
import { describe, it, expect, vi } from "vitest";
import { mount, mountZork, ZORK_ROOMS, ZORK_CONFIG, checkInvariants } from "./helpers.ts";
import { createAutomap } from "if-automap";

const memStorage = () => {
  const m = new Map<string, string>();
  return {
    getItem: (k: string) => m.get(k) ?? null,
    setItem: (k: string, v: string) => { m.set(k, v); },
    raw: m,
  };
};

describe("persistence", () => {
  it("round-trips discovered rooms, items, and current through storage", () => {
    const storage = memStorage();
    const a = mountZork({ saveKey: "t:map", storage });
    a.map.discover("WEST-OF-HOUSE", ["small mailbox"]);
    a.map.discover("NORTH-OF-HOUSE");
    const b = mount({ rooms: ZORK_ROOMS, ...ZORK_CONFIG, saveKey: "t:map", storage });
    const nodes = checkInvariants(b.map, 2);
    expect(nodes.find((n) => n.id === "WEST-OF-HOUSE")!.items).toEqual(["small mailbox"]);
    expect(b.map.dump().section).toBe("SURFACE"); // resumed at current room's section
    expect(b.map.visited()).toEqual(new Set(["WEST-OF-HOUSE", "NORTH-OF-HOUSE"]));
  });

  it("saves nothing when saveKey is null", () => {
    const storage = memStorage();
    const { map } = mountZork({ saveKey: null, storage });
    map.discover("WEST-OF-HOUSE");
    expect(storage.raw.size).toBe(0);
  });

  it("ignores a corrupted save", () => {
    const storage = memStorage();
    storage.setItem("t:map", "{not json");
    const { map } = mountZork({ saveKey: "t:map", storage });
    expect(map.visited().size).toBe(0);
  });
});

describe("lifecycle", () => {
  it("destroy() stops the heartbeat and drops the resize listener", () => {
    vi.useFakeTimers();
    const el = document.createElement("div");
    document.body.appendChild(el);
    const removeSpy = vi.spyOn(window, "removeEventListener");
    const map = createAutomap(el, { rooms: ZORK_ROOMS, heartbeatMs: 50, saveKey: null });
    map.discover("WEST-OF-HOUSE");
    map.destroy();
    const timers = vi.getTimerCount();
    vi.advanceTimersByTime(500);
    expect(vi.getTimerCount()).toBeLessThanOrEqual(timers); // no re-armed beat
    expect(removeSpy).toHaveBeenCalledWith("resize", expect.any(Function));
    vi.useRealTimers();
  });

  it("shows the explore hint before anything is discovered", () => {
    const { root } = mountZork();
    expect((root.querySelector(".map-info") as HTMLElement).textContent).toContain("Explore");
  });
});
