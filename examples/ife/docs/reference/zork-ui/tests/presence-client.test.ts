/*
 * Client heartbeat tests: cadence, visibility pausing, room-change nudges,
 * backoff, and the n>=2 gating rule for the UI callback.
 */
import { describe, it, expect, vi, beforeEach, afterEach } from "vitest";
import { startPresence, type PresenceAggregate } from "../src/game/presence.ts";

let fetchMock: ReturnType<typeof vi.fn>;
let stop: (() => void) | null = null;

const ok = (n: number, rooms: Record<string, number> = {}) =>
  Promise.resolve({ ok: true, json: () => Promise.resolve({ v: 1, n, rooms }) });

beforeEach(() => {
  vi.useFakeTimers();
  fetchMock = vi.fn(() => ok(1));
  vi.stubGlobal("fetch", fetchMock);
  sessionStorage.clear();
});
afterEach(() => {
  stop?.(); stop = null;
  vi.unstubAllGlobals();
  vi.useRealTimers();
});

const flush = async () => { await Promise.resolve(); await Promise.resolve(); await Promise.resolve(); };

describe("heartbeat", () => {
  it("beats immediately, then on a jittered ~30s cadence", async () => {
    stop = startPresence(() => "WEST-OF-HOUSE", () => {});
    await flush();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    const body = JSON.parse(fetchMock.mock.calls[0][1].body);
    expect(body).toMatchObject({ v: 1, room: "WEST-OF-HOUSE" });
    expect(body.id).toMatch(/^[a-f0-9-]{8,40}$/);
    await vi.advanceTimersByTimeAsync(36_000); // 30s + max 5s jitter + slack
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("reuses one tab id across beats", async () => {
    stop = startPresence(() => "WEST-OF-HOUSE", () => {});
    await flush();
    await vi.advanceTimersByTimeAsync(36_000);
    const ids = fetchMock.mock.calls.map((c) => JSON.parse(c[1].body).id);
    expect(new Set(ids).size).toBe(1);
  });

  it("beats promptly on a room change, but never within the 5s floor", async () => {
    stop = startPresence(() => "WEST-OF-HOUSE", () => {});
    await flush();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    window.dispatchEvent(new CustomEvent("zork-presence-room"));
    await vi.advanceTimersByTimeAsync(1_000);
    expect(fetchMock).toHaveBeenCalledTimes(1); // still inside the floor
    await vi.advanceTimersByTimeAsync(4_500);
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("pauses while hidden and resumes with an immediate beat", async () => {
    stop = startPresence(() => "WEST-OF-HOUSE", () => {});
    await flush();
    Object.defineProperty(document, "hidden", { value: true, configurable: true });
    document.dispatchEvent(new Event("visibilitychange"));
    await vi.advanceTimersByTimeAsync(120_000);
    expect(fetchMock).toHaveBeenCalledTimes(1); // silence while hidden
    Object.defineProperty(document, "hidden", { value: false, configurable: true });
    document.dispatchEvent(new Event("visibilitychange"));
    await flush();
    expect(fetchMock).toHaveBeenCalledTimes(2);
  });

  it("backs off on failure (doubling) and reports unavailable", async () => {
    const updates: (PresenceAggregate | null)[] = [];
    fetchMock.mockImplementation(() => Promise.reject(new Error("down")));
    stop = startPresence(() => "WEST-OF-HOUSE", (a) => updates.push(a));
    await flush();
    expect(updates).toEqual([null]);
    await vi.advanceTimersByTimeAsync(30_000); await flush();  // retry 1 after 30s
    expect(fetchMock).toHaveBeenCalledTimes(2);
    await vi.advanceTimersByTimeAsync(30_000); await flush();  // next retry needs 60s
    expect(fetchMock).toHaveBeenCalledTimes(2);
    await vi.advanceTimersByTimeAsync(30_000); await flush();
    expect(fetchMock).toHaveBeenCalledTimes(3);
  });

  it("recovers after a successful beat", async () => {
    const updates: (PresenceAggregate | null)[] = [];
    fetchMock.mockImplementationOnce(() => Promise.reject(new Error("down"))).mockImplementation(() => ok(3));
    stop = startPresence(() => "WEST-OF-HOUSE", (a) => updates.push(a));
    await flush();
    await vi.advanceTimersByTimeAsync(30_000); await flush();
    expect(updates).toEqual([null, expect.objectContaining({ n: 3 })]);
  });

  it("skips the network entirely when no room is known yet", async () => {
    stop = startPresence(() => null, () => {});
    await flush();
    expect(fetchMock).not.toHaveBeenCalled();
  });
});
