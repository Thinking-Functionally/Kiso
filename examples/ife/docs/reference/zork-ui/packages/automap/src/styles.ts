/*
 * The automap's stylesheet, injected from JS so consumers need no CSS import.
 * Everything is scoped under .automap; the font and scrollbar colour are
 * overridable via CSS custom properties (--automap-font, --automap-scrollbar).
 */
const CSS = `
:host { display: block; height: 100%; }
.automap { display: flex; flex-direction: column; height: 100%; font-family: var(--automap-font, "IBM Plex Mono", ui-monospace, monospace); }
.automap .map-tip {
  position: absolute; z-index: 10; pointer-events: none;
  padding: 4px 8px; background: #04160c; border: 1px solid #2f8a4a; color: #b9ffd0;
  font-size: 12px; white-space: nowrap; border-radius: 3px; box-shadow: 0 0 8px rgba(0, 0, 0, 0.6);
}
.automap .map-head {
  display: flex; align-items: center; gap: 8px; padding: 8px 12px;
  font-size: 13px; font-weight: bold; letter-spacing: 0.16em; color: #7dffa6;
  border-bottom: 1px solid #0a3318;
}
.automap .map-head .map-count { color: #2f8a4a; font-weight: normal; letter-spacing: 0.1em; }
.automap .map-ctrl { margin-left: auto; display: flex; gap: 4px; }
.automap .map-ctrl button {
  width: 22px; height: 20px; background: #06200f; border: 1px solid #1f5a33; color: #8affb0;
  font-family: inherit; font-size: 13px; line-height: 1; cursor: pointer; padding: 0;
}
.automap .map-ctrl button:hover { background: #0d3a1c; border-color: #2f8a4a; }
.automap .map-floors { display: flex; flex-wrap: wrap; gap: 4px; padding: 6px 12px 0; }
.automap .map-floors button {
  background: #04170c; border: 1px solid #17492a; color: #3fa863;
  font-family: inherit; font-size: 11px; letter-spacing: 0.08em; padding: 2px 8px; cursor: pointer;
}
.automap .map-floors button:hover { border-color: #2f8a4a; color: #7dffa6; }
.automap .map-floors button.on { background: #0a3a1e; border-color: #2f8a4a; color: #b9ffd0; }
.automap .map-floors .fl-at { color: #eafff0; }
.automap .map-stage { flex: 1; min-height: 0; min-width: 0; position: relative; margin: 6px 10px; }
/* the canvas lives OUT of flow so its backing size can never feed back into
   the container measurement (a flexible host would otherwise self-inflate) */
.automap .map-stage canvas { position: absolute; inset: 0; width: 100%; height: 100%; display: block; cursor: pointer; image-rendering: pixelated; }
.automap .map-legend { padding: 2px 12px 6px; font-size: 10px; letter-spacing: 0.06em; color: #2f8a4a; border-bottom: 1px solid #0a3318; }
.automap .map-legend .lg-at { color: #eafff0; font-weight: bold; }
.automap .map-legend .lg-q { color: #e8c24a; font-weight: bold; }
.automap .map-legend .lg-st { color: #3fa863; }
.automap .map-legend .lg-it { color: #e8c24a; }
.automap .map-untried { color: #e8c24a; font-weight: bold; }
.automap .map-info {
  border-top: 1px solid #0a3318; padding: 12px 14px 16px; max-height: 50%; overflow-y: auto;
  font-size: 13px; line-height: 1.4; scrollbar-width: thin;
  scrollbar-color: var(--automap-scrollbar, #1f5a33) transparent;
}
.automap .map-here { color: #8affb0; font-weight: bold; font-size: 13px; margin-bottom: 8px; }
.automap .map-sub { color: #2f8a4a; letter-spacing: 0.14em; font-size: 10px; margin: 8px 0 4px; }
.automap .map-exits { color: #7dffa6; }
.automap .map-exits .map-go { cursor: pointer; }
.automap .map-exits .map-go:hover { color: #eafff0; text-decoration: underline; }
.automap .map-exits .map-untried { color: #e8c24a; font-weight: bold; }
.automap .map-dim { color: #1f5a33; }
`;

/** Light-DOM mode: one scoped <style> in the document head. */
export function injectStyles(doc: Document) {
  if (doc.querySelector("style[data-automap]")) return;
  const style = doc.createElement("style");
  style.setAttribute("data-automap", "");
  style.textContent = CSS;
  doc.head.appendChild(style);
}

let sheet: CSSStyleSheet | null = null;
/** Shadow-DOM mode: adopted stylesheet, shared across instances; falls back
 *  to an inline <style> where constructable stylesheets are unavailable. */
export function adoptStyles(root: ShadowRoot) {
  try {
    if (!sheet) { sheet = new CSSStyleSheet(); sheet.replaceSync(CSS); }
    root.adoptedStyleSheets = [...root.adoptedStyleSheets, sheet];
  } catch {
    const style = root.ownerDocument.createElement("style");
    style.textContent = CSS;
    root.appendChild(style);
  }
}
