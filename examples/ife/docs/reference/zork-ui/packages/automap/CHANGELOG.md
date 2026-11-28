# Changelog

## 0.1.1

- Fixed: the canvas took part in layout, so a flexible host container could
  self-inflate (the canvas backing size fed back into the measurement). The
  canvas is now absolutely positioned out of flow and contributes nothing to
  sizing. Backing-store resizes also skip when dimensions are unchanged.

## 0.1.0

Initial release, extracted from zork-ui: direction-true layout, region tabs
with labelled cross-region stubs, curated portals, shadow-root isolation with
::part hooks, persistence, tap-to-walk exits panel.
