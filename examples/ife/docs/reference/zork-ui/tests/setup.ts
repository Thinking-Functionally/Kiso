/*
 * jsdom has no canvas. The automap only needs a 2d context that swallows
 * draw calls, so give every canvas a recording no-op context.
 */
const noopCtx = () => {
  const fns = new Map<string | symbol, (...a: unknown[]) => unknown>();
  return new Proxy(
    {},
    {
      get(_t, prop) {
        if (!fns.has(prop)) fns.set(prop, () => undefined);
        return fns.get(prop);
      },
      set() { return true; }, // fillStyle, font, etc.
    },
  );
};

if (typeof HTMLCanvasElement !== "undefined") // node-env test files have no DOM
Object.defineProperty(HTMLCanvasElement.prototype, "getContext", {
  value: function () { return noopCtx(); },
  configurable: true,
});
