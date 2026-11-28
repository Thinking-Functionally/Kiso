/*
 * Style isolation contract: shadow mode (default) keeps everything inside the
 * shadow root and writes nothing to the host document; light mode injects one
 * scoped stylesheet and never more than one.
 */
import { describe, it, expect } from "vitest";
import { createAutomap } from "if-automap";
import { ZORK_ROOMS } from "./helpers.ts";

const fresh = () => { const el = document.createElement("div"); document.body.appendChild(el); return el; };

describe("shadow mode (default)", () => {
  it("renders inside a shadow root, nothing in the host element's light DOM", () => {
    const el = fresh();
    createAutomap(el, { rooms: ZORK_ROOMS, heartbeatMs: 0 });
    expect(el.shadowRoot).toBeTruthy();
    expect(el.children.length).toBe(0); // widget markup lives behind the boundary
    expect(el.shadowRoot!.querySelector(".map-head")).toBeTruthy();
  });

  it("adds no stylesheet to the host document", () => {
    const before = document.querySelectorAll("style").length;
    createAutomap(fresh(), { rooms: ZORK_ROOMS, heartbeatMs: 0 });
    expect(document.querySelectorAll("style").length).toBe(before);
  });

  it("host page selectors cannot reach the widget's internals", () => {
    const el = fresh();
    createAutomap(el, { rooms: ZORK_ROOMS, heartbeatMs: 0 });
    expect(document.querySelector(".map-head")).toBeNull();
  });
});

describe("light mode", () => {
  it("renders in the host element with exactly one scoped stylesheet, ever", () => {
    const a = fresh();
    createAutomap(a, { rooms: ZORK_ROOMS, heartbeatMs: 0, isolation: "light" });
    createAutomap(fresh(), { rooms: ZORK_ROOMS, heartbeatMs: 0, isolation: "light" });
    expect(a.shadowRoot).toBeNull();
    expect(a.querySelector(".map-head")).toBeTruthy();
    expect(document.querySelectorAll("style[data-automap]").length).toBe(1);
  });
});
