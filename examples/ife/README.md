# Kiso IFE themes

`IFE` includes two independently runnable themes:

- **A Dark Room** — the default at `/`. This is the complete MPL-2.0
  reference game, including the room, forest, village, world map, encounters,
  path, ship, space, fabricator, audio and localisation assets.
- **Ember / 暗火** — the Kiso + Su MVU interactive-fiction theme at
  `/ember.html`.

The complete A Dark Room runtime remains separate from the Kiso engine:
`docs/reference/adarkroom/` is the licensed source, and
`scripts/sync-adarkroom.mjs` copies it to the generated
`public/adarkroom/` directory before tests, development and builds. The sync
step keeps the default game self-contained and removes remote analytics and
jQuery bootstrap dependencies. Its `LICENSE.md` is copied with the runtime.

Ember continues to use data-driven `IFE` modules under `src/ife/`; Ember-only
story, UI and rendering stay under `src/ember/`. The two browser themes have
separate save data.

## Development

```sh
npm install
npm run dev
```

Open:

- <http://localhost:5173/> for the complete A Dark Room
- <http://localhost:5173/ember.html> for Ember

## Validation

```sh
npm test
npm run build
```

`npm test` checks both the Kiso model and the required full ADR runtime assets.

## Android

```sh
npm run android:sync
npm run android:open
```

Gradle recommends JDK 21.

## Licensing

The complete A Dark Room files retain their upstream MPL-2.0 license. See
[docs/reference/adarkroom/LICENSE.md](docs/reference/adarkroom/LICENSE.md).
The Ember Kiso application remains in the repository's existing license.
