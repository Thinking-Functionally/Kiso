/*
 * presence.ts — the ghosts' heartbeat. Tells the server "a tab is alive in
 * room X" every ~30 s and hands back the anonymous aggregate so the UI can
 * whisper "you are not alone". Design rules:
 *  - a random per-TAB id (sessionStorage, dies with the tab; not slot-scoped
 *    because it is tab identity, not game data)
 *  - beats pause entirely while the tab is hidden, so idle tabs never hold
 *    the Railway app awake
 *  - any failure (dev server, adblock, kill switch) means silence: backoff
 *    doubles to a 5 min cap, the UI shows nothing, the game never notices
 */

export interface PresenceAggregate { v: 1; n: number; rooms: Record<string, number> }

const BEAT_MS = 30_000;
const JITTER_MS = 5_000;
const MIN_GAP_MS = 5_000;    // floor between beats (room-change bursts)
const BACKOFF_MAX_MS = 300_000;

function tabId(): string {
  try {
    let id = sessionStorage.getItem("zork1:presence-id");
    if (!id) { id = crypto.randomUUID(); sessionStorage.setItem("zork1:presence-id", id); }
    return id;
  } catch {
    return crypto.randomUUID(); // storage blocked: a per-load id still works
  }
}

export function startPresence(
  getRoom: () => string | null,
  onUpdate: (agg: PresenceAggregate | null) => void,
): () => void {
  const id = tabId();
  let timer = 0;
  let backoff = 0;              // 0 = healthy
  let lastBeatAt = 0;
  let stopped = false;

  const schedule = (ms: number) => {
    clearTimeout(timer);
    if (!stopped) timer = window.setTimeout(beat, ms) as unknown as number;
  };

  const beat = async () => {
    if (stopped || document.hidden) return; // paused: visibilitychange rearms
    const room = getRoom();
    if (!room) { schedule(BEAT_MS); return; }
    lastBeatAt = Date.now();
    try {
      const res = await fetch("/presence", {
        method: "POST",
        headers: { "content-type": "application/json" },
        body: JSON.stringify({ v: 1, id, room }),
      });
      if (!res.ok) throw new Error(String(res.status));
      const agg = (await res.json()) as PresenceAggregate;
      backoff = 0;
      onUpdate(agg);
      schedule(BEAT_MS + Math.random() * JITTER_MS);
    } catch {
      backoff = Math.min(backoff ? backoff * 2 : BEAT_MS, BACKOFF_MAX_MS);
      onUpdate(null); // unavailable: the bar hides, nothing logs
      schedule(backoff);
    }
  };

  const onVisibility = () => {
    if (document.hidden) { clearTimeout(timer); onUpdate(null); } // ghost fades while away
    else beat();
  };
  document.addEventListener("visibilitychange", onVisibility);

  // a room change deserves a prompt beat, but never a burst
  const onRoom = () => {
    if (document.hidden || stopped) return;
    const wait = Math.max(0, MIN_GAP_MS - (Date.now() - lastBeatAt));
    schedule(wait);
  };
  window.addEventListener("zork-presence-room", onRoom);

  beat();
  return () => {
    stopped = true;
    clearTimeout(timer);
    document.removeEventListener("visibilitychange", onVisibility);
    window.removeEventListener("zork-presence-room", onRoom);
  };
}
