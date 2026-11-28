/*
 * automap — a Trizbort-style live auto-map for interactive fiction shells.
 * Extracted from zork-ui; see the README's "Use the map in your own project".
 */
export { Automap } from "./automap.js";
export type { AutomapOptions, AutomapRoom, AutomapExit, AutomapSection } from "./automap.js";
import { Automap, type AutomapOptions } from "./automap.js";

/** Mount an automap into `el`. Returns the instance; call `.discover(roomId)` as the player moves. */
export function createAutomap(el: HTMLElement, opts: AutomapOptions): Automap {
  return new Automap(el, opts);
}
