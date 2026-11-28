/*
 * presence.mjs — the ghosts' ledger. Pure in-memory domain logic for
 * anonymous room-level presence: who (a random tab id) is where (a room id),
 * as of when (server clock only — clients never send time).
 *
 * Deliberately ephemeral: a restart forgets everyone and the next heartbeat
 * cycle repopulates. Nothing here identifies a person: no IPs, no names, no
 * history, just {id -> room, lastBeat}.
 */

const ID_RE = /^[a-f0-9-]{8,40}$/;

/**
 * @param {Set<string>} roomIds valid room ids (from rooms.json)
 * @param {{ttlMs?: number, cap?: number}} opts
 */
export function createStore(roomIds, { ttlMs = 75_000, cap = 2_000 } = {}) {
  /** @type {Map<string, {room: string, ts: number}>} */
  const sessions = new Map();

  const sweep = (now) => {
    for (const [id, s] of sessions) if (now - s.ts > ttlMs) sessions.delete(id);
  };

  return {
    /**
     * Register a heartbeat. Returns true if accepted.
     * Capacity: at the cap, existing sessions may re-beat but new ids are
     * ignored (bounded memory beats perfect counts under abuse).
     */
    beat(id, room, now) {
      if (typeof id !== "string" || !ID_RE.test(id)) return false;
      if (typeof room !== "string" || !roomIds.has(room)) return false;
      sweep(now);
      if (!sessions.has(id) && sessions.size >= cap) return false;
      sessions.set(id, { room, ts: now });
      return true;
    },

    /** Aggregate view: total live sessions and per-room counts. */
    aggregate(now) {
      sweep(now);
      /** @type {Record<string, number>} */
      const rooms = {};
      for (const s of sessions.values()) rooms[s.room] = (rooms[s.room] ?? 0) + 1;
      return { v: 1, n: sessions.size, rooms };
    },
  };
}
