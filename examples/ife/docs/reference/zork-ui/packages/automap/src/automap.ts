/*
 * automap — "The Adventurer's Map": an auto-drawn graph-paper map, the way
 * text-adventure players mapped worlds in 1980 — room names in boxes, ink
 * lines between them, U/D marks at stairways, dashes at every exit not taken.
 *
 * Self-contained: hand it a container element, a room graph, and (optionally)
 * a section layout, then feed it discover() events as the player moves.
 * Extracted from zork-ui (https://github.com/posabsolute/zork-ui), where it
 * maps the Great Underground Empire live.
 *
 * Conventions (from Infocom/Trizbort hand-maps + dungeon-crawler automaps):
 *  - rooms are LABELLED BOXES on faint graph paper, laid out by real compass
 *    exits — a north exit puts the far room NORTH, always (direction-true)
 *  - one SECTION at a time (tabs) — the map splits along the game's real
 *    geography (a cellar must never tug on the house above it); a labelled
 *    stub arrow marks a passage into another section
 *  - an exit not yet taken is a dashed line trailing off into the dark
 *  - your room is the INVERTED, glowing box (crawler-style highlight)
 *  - one-way passages get an arrowhead midway (Infocom convention)
 *  - gold ◆ pip = something notable was seen in that room
 * Scroll to zoom, drag to pan, hover for a tooltip, click to inspect.
 */
import { injectStyles, adoptStyles } from "./styles.js";

export interface AutomapExit { to?: string }
export interface AutomapRoom { id: string; name: string; exits: Record<string, AutomapExit> }
export interface AutomapSection {
  id: string;
  name: string;
  /** the section's canonical front door — layout anchor once discovered */
  anchor?: string;
}
export interface AutomapOptions {
  /** the full room graph, keyed by room id (the map only shows discovered ones) */
  rooms: Record<string, AutomapRoom>;
  /** section list in display order; omit for a single-sheet map */
  sections?: AutomapSection[];
  /** room id -> section id; rooms not listed land in the first section */
  regions?: Record<string, string>;
  /** passages the game resolves in code, absent from the exit data: [from, dir, to] */
  portals?: [string, string, string][];
  /** localStorage key for persistence; null disables saving */
  saveKey?: string | null;
  /** storage backend, defaults to localStorage */
  storage?: Pick<Storage, "getItem" | "setItem">;
  /** called when the player taps an exit of the room they stand in */
  onGo?: (dir: string) => void;
  /** header text, default "MAP" */
  title?: string;
  /** pulse-redraw interval in ms; 0 disables the heartbeat (useful in tests) */
  heartbeatMs?: number;
  /** "shadow" (default) renders in a shadow root so styles cannot leak in either
   *  direction; "light" renders in the host element with a scoped stylesheet */
  isolation?: "shadow" | "light";
}

interface MapNode { id: string; name: string; x: number; y: number; items: string[] }
interface Stub { x: number; y: number; w: number; h: number; sec: string; target: string }

const DELTA: Record<string, [number, number]> = {
  NORTH: [0, -1], SOUTH: [0, 1], EAST: [1, 0], WEST: [-1, 0],
  NE: [1, -1], NW: [-1, -1], SE: [1, 1], SW: [-1, 1], IN: [1, 0], OUT: [-1, 0], LAND: [-1, 0],
};
const ORDER = ["NORTH", "SOUTH", "EAST", "WEST", "NE", "NW", "SE", "SW", "IN", "OUT", "LAND", "UP", "DOWN"];
// stairs flattened onto the page as diagonals (each section is ONE sheet)
const VDELTA: Record<string, [number, number]> = { UP: [1, -1], DOWN: [1, 1] };
const delta = (dir: string): [number, number] | undefined => DELTA[dir] ?? VDELTA[dir];

// palette — terminal green "ink" family + one gold accent
const INK = "#2f8a4a";        // connection ink
const INK_DIM = "#1b5330";    // grid-adjacent dark ink
const PAPER_GRID = "#07240f"; // graph-paper lines
const BOX_FILL = "#052113";
const BOX_EDGE = "#2f8a4a";
const BOX_EDGE_DIM = "#17492a";
const LABEL = "#7dffa6";
const LABEL_DIM = "#3fa863";
const GOLD = "#e8c24a";
const GOLD_DIM = "#8a6f2a";

export class Automap {
  private nodes = new Map<string, MapNode>();
  private current: string | null = null;
  private selected: string | null = null;
  private canvas!: HTMLCanvasElement;
  private ctx!: CanvasRenderingContext2D;
  private info!: HTMLElement;
  private tip!: HTMLElement;
  private floorsEl!: HTMLElement;
  private zoom = 1;
  private userZoomed = false;
  private panx = 0;
  private pany = 0;
  private sec: string;                // which section is on screen
  private stubs: Stub[] = [];
  private followPlayer = true;        // auto-centre until the player pans
  private proj: (n: MapNode) => [number, number] = () => [0, 0];
  private drag: { x: number; y: number; moved: boolean } | null = null;
  private root!: HTMLElement; // the .automap wrapper (inside the shadow root by default)
  private beatTimer = 0;
  private onResize = () => this.render();

  private rooms: Record<string, AutomapRoom>;
  private sections: AutomapSection[];
  private regions: Record<string, string>;
  private portals: [string, string, string][];
  private saveKey: string | null;
  private storage: Pick<Storage, "getItem" | "setItem"> | null;
  private onGo?: (dir: string) => void;

  constructor(private el: HTMLElement, opts: AutomapOptions) {
    this.rooms = opts.rooms;
    this.sections = opts.sections?.length ? opts.sections : [{ id: "ALL", name: "MAP" }];
    this.regions = opts.regions ?? {};
    this.portals = opts.portals ?? [];
    this.saveKey = opts.saveKey === undefined ? null : opts.saveKey;
    this.storage = opts.storage ?? (typeof localStorage !== "undefined" ? localStorage : null);
    this.onGo = opts.onGo;
    this.sec = this.sections[0].id;

    el.setAttribute("role", "region");
    el.setAttribute("aria-label", opts.title ?? "MAP");
    const markup = `
      <div class="map-head" part="head">◆ ${esc(opts.title ?? "MAP")} <span class="map-count"></span>
        <span class="map-ctrl">
          <button data-act="out" title="zoom out" aria-label="zoom out">−</button><button data-act="in" title="zoom in" aria-label="zoom in">+</button><button data-act="reset" title="re-centre" aria-label="re-centre on player">⌂</button>
        </span>
      </div>
      <div class="map-floors" part="tabs" role="tablist"></div>
      <div class="map-stage" part="stage"><canvas role="img" aria-label="map of explored rooms"></canvas></div>
      <div class="map-legend" part="legend"><span class="lg-at">█</span> you&nbsp;&nbsp;<span class="lg-q">╌╌</span> unexplored&nbsp;&nbsp;<span class="lg-st">▲▼</span> stairs&nbsp;&nbsp;<span class="lg-it">◆</span> seen</div>
      <div class="map-info" part="info"></div>
      <div class="map-tip" part="tip" style="display:none"></div>`;
    if (opts.isolation === "light") {
      injectStyles(el.ownerDocument);
      el.classList.add("automap");
      el.innerHTML = markup;
      this.root = el;
    } else {
      // default: a shadow root — styles cannot leak in OR out; theme with CSS
      // custom properties (they pierce) or ::part(head|tabs|stage|legend|info)
      const shadow = el.shadowRoot ?? el.attachShadow({ mode: "open" });
      adoptStyles(shadow);
      const wrap = el.ownerDocument.createElement("div");
      wrap.className = "automap";
      wrap.innerHTML = markup;
      shadow.replaceChildren(wrap);
      this.root = wrap;
    }
    this.canvas = this.root.querySelector(".map-stage canvas") as HTMLCanvasElement;
    this.ctx = this.canvas.getContext("2d")!;
    this.info = this.root.querySelector(".map-info") as HTMLElement;
    this.tip = this.root.querySelector(".map-tip") as HTMLElement;
    this.floorsEl = this.root.querySelector(".map-floors") as HTMLElement;

    this.root.querySelector(".map-ctrl")!.addEventListener("click", (e) => {
      const act = (e.target as HTMLElement).getAttribute("data-act"); if (!act) return;
      if (act === "in") { this.zoom = Math.min(2.6, this.zoom * 1.25); this.userZoomed = true; }
      else if (act === "out") { this.zoom = Math.max(0.45, this.zoom / 1.25); this.userZoomed = true; }
      else if (act === "reset") { this.userZoomed = false; this.followPlayer = true; this.panx = 0; this.pany = 0; if (this.current) this.sec = this.secOf(this.current); }
      this.render();
    });
    this.floorsEl.addEventListener("click", (e) => {
      const sec = (e.target as HTMLElement).closest("[data-sec]")?.getAttribute("data-sec");
      if (sec) { this.sec = sec; this.followPlayer = false; this.panx = 0; this.pany = 0; this.render(); }
    });
    this.canvas.addEventListener("wheel", (e) => { e.preventDefault(); const f = e.deltaY < 0 ? 1.1 : 1 / 1.1; this.zoom = Math.max(0.45, Math.min(2.6, this.zoom * f)); this.userZoomed = true; this.render(); }, { passive: false });
    // Pointer events cover mouse AND touch (a finger never fires mousemove
    // while dragging); touch-action:none stops the browser eating the gesture.
    this.canvas.style.touchAction = "none";
    const pts = new Map<number, { x: number; y: number }>();
    let pinchD = 0;
    this.canvas.addEventListener("pointerdown", (e) => {
      try { this.canvas.setPointerCapture(e.pointerId); } catch { /* synthetic events have no live pointer */ }
      pts.set(e.pointerId, { x: e.clientX, y: e.clientY });
      if (pts.size === 1) this.drag = { x: e.clientX, y: e.clientY, moved: false };
      else { // a second finger switches from pan to pinch-zoom
        this.drag = null;
        const [a, b] = [...pts.values()];
        pinchD = Math.hypot(a.x - b.x, a.y - b.y);
      }
    });
    this.canvas.addEventListener("pointermove", (e) => {
      if (pts.has(e.pointerId)) pts.set(e.pointerId, { x: e.clientX, y: e.clientY });
      if (pts.size === 2) {
        const [a, b] = [...pts.values()];
        const d = Math.hypot(a.x - b.x, a.y - b.y);
        if (pinchD > 0 && d > 0) { this.zoom = Math.max(0.45, Math.min(2.6, this.zoom * (d / pinchD))); this.userZoomed = true; pinchD = d; this.tip.style.display = "none"; this.render(); }
        return;
      }
      if (this.drag) { const dx = e.clientX - this.drag.x, dy = e.clientY - this.drag.y; if (Math.abs(dx) + Math.abs(dy) > 2) { this.drag.moved = true; this.followPlayer = false; this.panx += dx; this.pany += dy; this.drag.x = e.clientX; this.drag.y = e.clientY; this.tip.style.display = "none"; this.render(); } return; }
      if (e.pointerType === "mouse") this.onHover(e);
    });
    const endPointer = (e: PointerEvent) => {
      pts.delete(e.pointerId);
      if (pts.size < 2) pinchD = 0;
      if (pts.size === 0) setTimeout(() => { this.drag = null; }, 0);
    };
    this.canvas.addEventListener("pointerup", endPointer);
    this.canvas.addEventListener("pointercancel", endPointer);
    this.canvas.addEventListener("mouseleave", () => { this.tip.style.display = "none"; });
    this.canvas.addEventListener("click", (e) => {
      if (this.drag?.moved) return;
      const r = this.canvas.getBoundingClientRect(); const mx = e.clientX - r.left, my = e.clientY - r.top;
      const stub = this.stubs.find((st) => mx >= st.x && mx <= st.x + st.w && my >= st.y && my <= st.y + st.h);
      if (stub) { this.sec = stub.sec; this.selected = stub.target; this.followPlayer = false; this.panx = 0; this.pany = 0; this.render(); return; }
      const n = this.hit(e); if (n) { this.selected = n.id; this.render(); }
    });
    window.addEventListener("resize", this.onResize);
    this.load();
    this.relayout();
    if (this.current) this.sec = this.secOf(this.current);
    this.render();
    // the @ pulses — a slow, cheap heartbeat redraw (off under reduced motion)
    const reduced = typeof matchMedia === "function" && matchMedia("(prefers-reduced-motion: reduce)").matches;
    const beatMs = opts.heartbeatMs ?? (reduced ? 0 : 600);
    if (beatMs > 0) {
      const beat = () => { this.render(); this.beatTimer = window.setTimeout(beat, beatMs) as unknown as number; };
      beat();
    }
  }

  destroy() {
    clearTimeout(this.beatTimer);
    window.removeEventListener("resize", this.onResize);
  }
  visited(): Set<string> { return new Set(this.nodes.keys()); }

  /** Register that the player entered a room (optionally carrying visible item names). */
  discover(roomId: string, items: string[] = []) {
    if (!this.nodes.has(roomId)) this.nodes.set(roomId, { id: roomId, name: this.rooms[roomId]?.name ?? roomId, x: 0, y: 0, items: [] });
    const node = this.nodes.get(roomId)!;
    node.items = Array.from(new Set([...node.items, ...items.filter(Boolean)]));
    this.current = roomId;
    this.selected = roomId;
    this.relayout();
    this.sec = this.secOf(roomId); // the map follows you between sections
    if (this.followPlayer) { this.panx = 0; this.pany = 0; }
    this.save();
    this.render();
  }

  /** Re-render (call after resizing the container). */
  refresh() { this.render(); }

  /** Layout oracle for tests and debugging: placed nodes + live stub hit-rects. */
  dump() {
    return {
      section: this.sec,
      nodes: [...this.nodes.values()].map((n) => ({ id: n.id, sec: this.secOf(n.id), x: n.x, y: n.y, items: [...n.items] })),
      stubs: this.stubs.map((s) => ({ ...s })),
    };
  }

  private secOf(id: string): string { return this.regions[id] ?? this.sections[0].id; }

  // Recompute grid positions (x,y) from the discovered exit graph — one BFS
  // PER SECTION over same-section edges only. Stairs are flattened onto the
  // sheet as diagonals; cross-section passages don't constrain layout at all.
  private relayout() {
    const ids = [...this.nodes.keys()]; if (!ids.length) return;
    const placed = new Map<string, { x: number; y: number }>();
    const occ = new Map<string, string>(); // "sec:x,y" -> room id
    const put = (id: string, x: number, y: number) => { placed.set(id, { x, y }); occ.set(`${this.secOf(id)}:${x},${y}`, id); };
    // walk FURTHER IN THE EXIT'S OWN DIRECTION until a cell is free — a north
    // exit must land north, never drift sideways
    const free = (sec: string, x: number, y: number, dx: number, dy: number): [number, number] => {
      let sx = dx, sy = dy; if (!sx && !sy) sx = 1;
      let g = 0; while (occ.has(`${sec}:${x},${y}`) && g++ < 60) { x += sx; y += sy; }
      return [x, y];
    };
    const bfs = (from: string) => {
      const sec = this.secOf(from); const q = [from];
      while (q.length) {
        const id = q.shift()!; const pos = placed.get(id)!; const room = this.rooms[id]; if (!room) continue;
        for (const dir of ORDER) {
          const e = room.exits[dir]; if (!e || !e.to) continue; const to = e.to;
          if (!this.nodes.has(to) || placed.has(to) || this.secOf(to) !== sec) continue;
          const d = delta(dir); if (!d) continue;
          const [x, y] = free(sec, pos.x + d[0], pos.y + d[1], d[0], d[1]); put(to, x, y); q.push(to);
        }
      }
    };
    // each discovered section grows from its canonical front door (or, before
    // that door is found, from the first room seen there)
    const bySec = new Map<string, string[]>();
    for (const id of ids) { const sec = this.secOf(id); if (!bySec.has(sec)) bySec.set(sec, []); bySec.get(sec)!.push(id); }
    const anchorOf = (sec: string) => this.sections.find((s) => s.id === sec)?.anchor;
    for (const [sec, list] of bySec) {
      const pref = anchorOf(sec);
      const anchor = pref && list.includes(pref) ? pref : list[0];
      put(anchor, 0, 0); bfs(anchor);
    }
    // rooms only reachable backwards (one-way passages): hang them off a placed
    // SAME-SECTION neighbour, then grow from them
    let changed = true, guard = 0;
    while (changed && guard++ < 12) {
      changed = false;
      for (const id of ids) {
        if (placed.has(id)) continue; const sec = this.secOf(id); const room = this.rooms[id]; let done = false;
        if (room) for (const dir of ORDER) { const e = room.exits[dir]; if (e?.to && placed.has(e.to) && this.secOf(e.to) === sec) { const pos = placed.get(e.to)!; const d = delta(dir)!; const [x, y] = free(sec, pos.x - d[0], pos.y - d[1], -d[0], -d[1]); put(id, x, y); bfs(id); changed = done = true; break; } }
        if (done) continue;
        for (const pid of [...placed.keys()]) { if (this.secOf(pid) !== sec) continue; const pr = this.rooms[pid]; if (!pr) continue; for (const dir of ORDER) { const e = pr.exits[dir]; if (e?.to === id) { const pos = placed.get(pid)!; const d = delta(dir)!; const [x, y] = free(sec, pos.x + d[0], pos.y + d[1], d[0], d[1]); put(id, x, y); bfs(id); changed = done = true; break; } } if (done) break; }
      }
    }
    // truly orphaned rooms (teleports): park them just south of their section
    for (const [sec, list] of bySec) {
      const pl = list.filter((id) => placed.has(id));
      let maxy = 0; for (const id of pl) maxy = Math.max(maxy, placed.get(id)!.y);
      let fx = 0;
      for (const id of list) { if (placed.has(id)) continue; const [x, y] = free(sec, fx, maxy + 2, 1, 0); put(id, x, y); fx = x + 1; }
    }
    for (const [id, pos] of placed) { const n = this.nodes.get(id)!; n.x = pos.x; n.y = pos.y; }
  }

  private hit(e: MouseEvent): MapNode | null {
    const r = this.canvas.getBoundingClientRect();
    const mx = e.clientX - r.left, my = e.clientY - r.top;
    let best: MapNode | null = null, bd = 40 * this.zoom;
    for (const n of this.nodes.values()) { if (this.secOf(n.id) !== this.sec) continue; const [sx, sy] = this.proj(n); const d = Math.hypot(sx - mx, sy - my); if (d < bd) { bd = d; best = n; } }
    return best;
  }
  private onHover(e: MouseEvent) {
    const n = this.hit(e);
    if (!n) { this.tip.style.display = "none"; return; }
    this.tip.textContent = `${n.name}${n.items.length ? ` · ${n.items.length} seen` : ""}`;
    const r = this.el.getBoundingClientRect();
    this.tip.style.display = "block";
    let x = e.clientX - r.left + 12; const y = e.clientY - r.top + 12;
    x = Math.min(x, r.width - this.tip.offsetWidth - 6);
    this.tip.style.left = `${Math.max(4, x)}px`; this.tip.style.top = `${y}px`;
  }

  private render() {
    const all = [...this.nodes.values()];
    this.stubs = []; // cleared up front so an early return can't leave stale ghost-clickable stubs
    (this.root.querySelector(".map-count") as HTMLElement).textContent = all.length ? `· ${all.length} found` : "";
    if (!all.length) { this.info.innerHTML = `<div class="map-dim">Explore to reveal the map.</div>`; return; }
    // ── section tabs: only regions the player has actually entered ──
    const secsSeen = this.sections.filter((sc) => all.some((n) => this.secOf(n.id) === sc.id));
    const curSec = this.current ? this.secOf(this.current) : this.sections[0].id;
    if (!secsSeen.some((sc) => sc.id === this.sec)) this.sec = secsSeen.some((sc) => sc.id === curSec) ? curSec : (secsSeen[0]?.id ?? this.sections[0].id);
    this.floorsEl.style.display = secsSeen.length > 1 ? "flex" : "none";
    this.floorsEl.innerHTML = secsSeen.map((sc) =>
      `<button data-sec="${esc(sc.id)}" role="tab" aria-selected="${sc.id === this.sec}" class="${sc.id === this.sec ? "on" : ""}">${esc(sc.name)}${sc.id === curSec ? ' <span class="fl-at">●</span>' : ""}</button>`).join("");
    const ns = all.filter((n) => this.secOf(n.id) === this.sec);
    if (!ns.length) { this.info.innerHTML = ""; return; }

    const stage = this.canvas.parentElement as HTMLElement;
    const cw = stage.clientWidth, ch = stage.clientHeight, dpr = (typeof devicePixelRatio !== "undefined" ? devicePixelRatio : 1) || 1;
    if (cw < 4 || ch < 4) return;
    if (this.canvas.width !== Math.round(cw * dpr) || this.canvas.height !== Math.round(ch * dpr)) {
      this.canvas.width = Math.round(cw * dpr); this.canvas.height = Math.round(ch * dpr);
    }
    const p = this.ctx; p.setTransform(dpr, 0, 0, dpr, 0, 0); p.imageSmoothingEnabled = false;
    p.clearRect(0, 0, cw, ch);

    // ── scale: auto-fit this section, but NEVER below legibility — every box
    // always shows its name (the whole point of a map); overflow pans instead
    const minx = Math.min(...ns.map((n) => n.x)), maxx = Math.max(...ns.map((n) => n.x));
    const miny = Math.min(...ns.map((n) => n.y)), maxy = Math.max(...ns.map((n) => n.y));
    const cols = Math.max(1, maxx - minx + 1), rows = Math.max(1, maxy - miny + 1);
    const fit = Math.max(52, Math.min(84, Math.floor(Math.min((cw - 76) / cols, (ch - 44) / rows)))); // margin leaves room for cross-section stub labels
    const cell = Math.round(fit * (this.userZoomed ? this.zoom : 1));
    if (!this.userZoomed) this.zoom = 1;
    const bw = Math.max(38, Math.round(cell * 0.86)), bh = Math.max(22, Math.round(cell * 0.52)); // room box, sized for its name

    // centre on the player's room (follow) or the section's cloud
    const centreNode = this.followPlayer && this.current && this.nodes.has(this.current) && this.secOf(this.current) === this.sec ? this.nodes.get(this.current)! : null;
    const rawx = (n: MapNode) => (n.x - minx) * cell, rawy = (n: MapNode) => (n.y - miny) * cell;
    let ox: number, oy: number;
    if (centreNode) { ox = cw / 2 - rawx(centreNode) + this.panx; oy = ch / 2 - rawy(centreNode) + this.pany; }
    else { ox = (cw - (maxx - minx) * cell) / 2 + this.panx; oy = (ch - (maxy - miny) * cell) / 2 + this.pany; }
    this.proj = (n: MapNode) => [Math.round(ox + rawx(n)), Math.round(oy + rawy(n))];

    // ── graph paper ──
    p.fillStyle = PAPER_GRID;
    const g = Math.max(10, cell >> 1);
    for (let x = ((ox % g) + g) % g; x < cw; x += g) p.fillRect(Math.round(x), 0, 1, ch);
    for (let y = ((oy % g) + g) % g; y < ch; y += g) p.fillRect(0, Math.round(y), cw, 1);

    const pulse = (Date.now() / 600) % 2 < 1; // slow heartbeat
    const fontPx = Math.max(7, Math.min(10, Math.round(bh * 0.34)));
    p.font = `bold ${fontPx}px "IBM Plex Mono", monospace`;
    p.textAlign = "center"; p.textBaseline = "middle";

    // ── ink lines between rooms, Trizbort-style: straight, from box EDGE to
    // box EDGE on the true compass side. Neighbours get firm ink; a passage
    // that wraps a long way is thin and dashed so it can't dominate the page.
    const anchorPt = (node: MapNode, d: [number, number]): [number, number] => {
      const [x, y] = this.proj(node);
      return [x + Math.sign(d[0]) * (bw / 2 + 1), y + Math.sign(d[1]) * (bh / 2 + 1)];
    };
    const line = (x1: number, y1: number, x2: number, y2: number, c: string, wpx: number, dash?: number[]) => {
      p.strokeStyle = c; p.lineWidth = wpx; p.setLineDash(dash ?? []);
      p.beginPath(); p.moveTo(x1 + 0.5, y1 + 0.5); p.lineTo(x2 + 0.5, y2 + 0.5); p.stroke();
      p.setLineDash([]);
    };
    const tri = (x: number, y: number, up: boolean, c: string) => { p.fillStyle = c; for (let r = 0; r < 3; r++) { const w = up ? r : 2 - r; p.fillRect(Math.round(x - w), Math.round(y + (up ? r - 1 : -r + 1)), w * 2 + 1, 1); } };

    const drawn = new Set<string>();
    // a short labelled arrow marking a passage into ANOTHER section — the far
    // side's name only once you've actually been through (the map is a diary)
    const stubTo = (n: MapNode, d: [number, number], toSec: string, target: string) => {
      const [ax, ay] = anchorPt(n, d);
      const len = Math.hypot(d[0], d[1]), ux = d[0] / len, uy = d[1] / len;
      const tx2 = ax + ux * 9, ty2 = ay + uy * 9;
      line(ax, ay, tx2, ty2, INK, 2);
      p.save(); p.translate(tx2, ty2); p.rotate(Math.atan2(uy, ux)); p.fillStyle = INK;
      p.beginPath(); p.moveTo(5, 0); p.lineTo(-2, -3.5); p.lineTo(-2, 3.5); p.closePath(); p.fill(); p.restore();
      const name = this.sections.find((sc) => sc.id === toSec)?.name ?? toSec;
      const tw = name.length * fontPx * 0.62;
      let lx = tx2 + ux * (7 + tw / 2); let ly = ty2 + uy * 8 + (uy === 0 ? -6 : 0);
      lx = Math.max(tw / 2 + 2, Math.min(cw - tw / 2 - 2, lx)); ly = Math.max(8, Math.min(ch - 8, ly)); // never clip at the canvas edge
      // two stubs aiming at the same neighbourhood: nudge the label clear
      for (let gi = 0; gi < 4; gi++) { const clash = this.stubs.some((st) => lx - tw / 2 - 4 < st.x + st.w && lx + tw / 2 + 4 > st.x && ly - 8 < st.y + st.h && ly + 8 > st.y); if (!clash) break; ly += uy >= 0 ? 11 : -11; }
      ly = Math.max(8, Math.min(ch - 8, ly)); // a nudge must not push it off-canvas either
      p.fillStyle = LABEL; p.fillText(name, Math.round(lx), Math.round(ly));
      this.stubs.push({ x: lx - tw / 2 - 4, y: ly - 8, w: tw + 8, h: 16, sec: toSec, target });
    };
    for (const n of ns) {
      const room = this.rooms[n.id]; if (!room) continue;
      let stairUp = 0, stairDown = 0;
      const exits: [string, AutomapExit][] = Object.entries(room.exits);
      for (const [from, pdir, pto] of this.portals) if (from === n.id && !room.exits[pdir]?.to) exits.push([pdir, { to: pto }]);
      // rooms often alias one passage under two names (WEST + IN, EAST + DOWN);
      // draw ONE stub per far room, truest compass direction winning
      const rank = (dir: string) => (DELTA[dir] && dir !== "IN" && dir !== "OUT" && dir !== "LAND" ? 0 : dir === "UP" || dir === "DOWN" ? 1 : 2);
      const xstub = new Map<string, string>(); // target -> best dir
      for (const [dir, e] of exits) { if (!e.to || this.secOf(e.to) === this.sec || !this.nodes.has(e.to)) continue; const prev = xstub.get(e.to); if (prev === undefined || rank(dir) < rank(prev)) xstub.set(e.to, dir); }
      for (const [dir, e] of exits) {
        if (!e.to) continue;
        const vert = dir === "UP" || dir === "DOWN";
        const target = this.nodes.get(e.to);
        const toSec = this.secOf(e.to);
        if (vert) { // stairs: mark the room corner; gold if the far side is unknown
          const known = !!target;
          if (dir === "UP") stairUp = known ? 1 : 2; else stairDown = known ? 1 : 2;
          if (target && toSec !== this.sec && xstub.get(e.to) === dir) stubTo(n, VDELTA[dir], toSec, e.to); // stairs into another region
          if (!target || toSec !== this.sec) continue; // known same-section stairs fall through and draw as a diagonal
        }
        const d = delta(dir); if (!d) continue;
        if (target && toSec !== this.sec) { if (!vert && xstub.get(e.to) === dir) stubTo(n, d, toSec, e.to); continue; }
        if (target) {
          const key = [n.id, e.to].sort().join("|"); if (drawn.has(key)) continue; drawn.add(key);
          const [ax, ay] = anchorPt(n, d);
          // enter the far box on ITS reciprocal side when the way back exists
          const backRoom = this.rooms[e.to];
          const backDir = backRoom ? Object.entries(backRoom.exits).find(([bd2, ex]) => ex.to === n.id && delta(bd2))?.[0] : undefined;
          const rd: [number, number] = backDir ? delta(backDir) as [number, number] : [-d[0], -d[1]];
          const [tx2, ty2] = anchorPt(target, rd);
          const near = Math.abs(target.x - n.x) <= 1 && Math.abs(target.y - n.y) <= 1;
          line(ax, ay, tx2, ty2, near ? INK : INK_DIM, near ? 2 : 1, near ? undefined : [4, 4]);
          if (backRoom && !backDir && !Object.values(backRoom.exits).some((ex) => ex.to === n.id)) {
            // one-way passage → an arrowhead midway (Infocom hand-map convention)
            const mx = (ax + tx2) / 2, my2 = (ay + ty2) / 2, ang = Math.atan2(ty2 - ay, tx2 - ax);
            p.save(); p.translate(mx, my2); p.rotate(ang); p.fillStyle = near ? INK : INK_DIM;
            p.beginPath(); p.moveTo(4, 0); p.lineTo(-3, -3.5); p.lineTo(-3, 3.5); p.closePath(); p.fill(); p.restore();
          }
        } else if (!target && !vert) { // an exit not yet taken: a dashed line trailing off into the dark
          const [ax, ay] = anchorPt(n, d);
          const len = Math.hypot(d[0], d[1]);
          const ux = d[0] / len, uy = d[1] / len;
          const fade = [INK, INK_DIM, "#0d3018"];
          for (let s2 = 0; s2 < 3; s2++) line(ax + ux * (2 + s2 * 6), ay + uy * (2 + s2 * 6), ax + ux * (5 + s2 * 6), ay + uy * (5 + s2 * 6), fade[s2], 2);
        }
      }
      (n as MapNode & { _st?: [number, number] })._st = [stairUp, stairDown];
    }

    // ── the rooms: labelled boxes, hand-map style ──
    for (const n of ns) {
      const [x, y] = this.proj(n);
      const bx = Math.round(x - bw / 2), by = Math.round(y - bh / 2);
      const isHere = n.id === this.current, isSel = n.id === this.selected;
      p.fillStyle = "#02120a"; p.fillRect(bx - 2, by - 2, bw + 4, bh + 4); // paper shows through around the box
      if (isHere) { // crawler-style highlight: YOUR room is the inverted, glowing cell
        p.fillStyle = "#2f8a4a"; p.fillRect(bx - 3, by - 3, bw + 6, bh + 6); // soft phosphor bleed
        p.fillStyle = "#8affb0"; p.fillRect(bx, by, bw, bh); // steady — the inverted box already says "you are here"
        p.fillStyle = "#eafff0";
        p.fillRect(bx, by, bw, 2); p.fillRect(bx, by + bh - 2, bw, 2); p.fillRect(bx, by, 2, bh); p.fillRect(bx + bw - 2, by, 2, bh);
      } else {
        p.fillStyle = BOX_FILL; p.fillRect(bx, by, bw, bh);
        const edge = isSel ? GOLD : bw >= 24 ? BOX_EDGE : BOX_EDGE_DIM;
        p.fillStyle = edge;
        p.fillRect(bx, by, bw, 2); p.fillRect(bx, by + bh - 2, bw, 2); p.fillRect(bx, by, 2, bh); p.fillRect(bx + bw - 2, by, 2, bh);
      }
      // label: the room's name INSIDE the box, Trizbort-style — always readable
      const chars = Math.max(5, Math.floor((bw - 8) / (fontPx * 0.62)));
      const lines = abbrev(n.name, chars).slice(0, 2);
      const col = isHere ? "#03180c" : isSel ? GOLD : LABEL;
      p.fillStyle = col;
      if (lines.length === 1) p.fillText(lines[0], x, y + 1);
      else { p.fillText(lines[0], x, y - Math.round(fontPx * 0.55)); p.fillText(lines[1], x, y + Math.round(fontPx * 0.62)); }
      // stair marks at the west edge; item pip at the east
      const st = (n as MapNode & { _st?: [number, number] })._st || [0, 0];
      const stCol = (v: number) => (isHere ? "#04140a" : v === 2 ? (pulse ? GOLD : GOLD_DIM) : LABEL_DIM);
      if (st[0]) tri(bx + 5, by + 5, true, stCol(st[0]));
      if (st[1]) tri(bx + 5, by + bh - 5, false, stCol(st[1]));
      if (n.items.length) { p.fillStyle = isHere ? "#7a5f16" : GOLD; p.fillRect(bx + bw - 7, by + 3, 3, 3); if (!isHere) { p.fillStyle = "#fff0b0"; p.fillRect(bx + bw - 7, by + 3, 1, 1); } }
    }

    // ── info panel ──
    const sel = this.selected ? this.nodes.get(this.selected) : null;
    if (!sel) { this.info.innerHTML = ""; return; }
    const room = this.rooms[sel.id];
    const exitTo = new Map<string, string>();
    if (room) for (const [d, e] of Object.entries(room.exits)) if (e.to) exitTo.set(d, e.to);
    for (const [from, pdir, pto] of this.portals) if (from === sel.id && !exitTo.has(pdir)) exitTo.set(pdir, pto); // portals are exits too
    const exitDirs = [...exitTo.keys()];
    const untried = exitDirs.filter((d) => !this.nodes.has(exitTo.get(d)!));
    // NOTE: room contents are deliberately NOT listed — discovering what a place
    // holds is the game; a hint system is the sanctioned nudge.
    // exits are TAPPABLE when you're looking at the room you're standing in —
    // tapping one walks that way (fires the onGo callback)
    const walkable = sel.id === this.current && !!this.onGo;
    const exitHtml = exitDirs.map((d) => {
      const cls = (untried.includes(d) ? "map-untried" : "") + (walkable ? " map-go" : "");
      return `<span class="${cls.trim()}"${walkable ? ` data-go="${d.toLowerCase()}"` : ""}>${d.toLowerCase()}</span>`;
    }).join(" · ");
    this.info.innerHTML = `
      <div class="map-here">${sel.id === this.current ? "► " : ""}${esc(sel.name)}</div>
      <div class="map-sub">EXITS</div>
      <div class="map-exits">${exitDirs.length ? exitHtml : "—"}</div>`;
    this.info.querySelectorAll<HTMLElement>("[data-go]").forEach((el) => {
      el.onclick = () => this.onGo?.(el.dataset.go!);
    });
  }

  private save() {
    if (!this.saveKey || !this.storage) return;
    try { this.storage.setItem(this.saveKey, JSON.stringify({ current: this.current, nodes: [...this.nodes.values()].map((n) => ({ id: n.id, name: n.name, items: n.items })) })); } catch { /* quota */ }
  }
  private load() {
    if (!this.saveKey || !this.storage) return;
    try {
      const raw = this.storage.getItem(this.saveKey); if (!raw) return;
      const data = JSON.parse(raw);
      for (const n of data.nodes ?? []) this.nodes.set(n.id, { id: n.id, name: n.name, items: n.items ?? [], x: 0, y: 0 });
      this.current = data.current ?? null; this.selected = this.current;
    } catch { /* ignore */ }
  }
}

// squeeze a room name into 1-2 pencil lines of at most `w` chars
function abbrev(name: string, w: number): string[] {
  const words = name.toUpperCase().split(/\s+/).filter((s) => s !== "OF" && s !== "THE" && s !== "TO" && s !== "A");
  const cut = (s: string) => (s.length > w ? s.slice(0, Math.max(2, w - 1)) + "." : s);
  if (!words.length) return [cut(name.toUpperCase())];
  if (words.length === 1) return [cut(words[0])];
  const one = words.join(" ");
  if (one.length <= w) return [one];
  const l2 = words.slice(1).join(" ");
  return [cut(words[0]), cut(l2)];
}

function esc(s: string) {
  return s.replace(/[&<>"]/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;" }[c]!));
}
