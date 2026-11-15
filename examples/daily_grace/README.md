# Daily Grace

A Bible reading and SOAP journaling app built with Kiso, Su and Capacitor (Android first).

- Offline KJV and 和合本 (CUV) in SQLite (~8.5 MB), 62,123 verses per translation set
- Tabs: Read, Journal, Search (with word cloud), Diary (calendar), Settings
- Notion-inspired editor: coloured S/O/A/P blocks, `/` slash menu, light Markdown, templates
- English UI; strings live in `src/daily_grace/i18n.cljs`

## Build and run (Android)

Gradle needs JDK 21 (it fails on JDK 25).

```sh
npm install
npm run db:build          # builds public/assets/databases/bibles.db from data/source
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home
export ANDROID_HOME=$HOME/Library/Android/sdk
npx vite build && npx cap sync android
(cd android && ./gradlew assembleDebug)
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
```

## Notes

- Capacitor plugins are reached through `src/native/bridge.js` (`window.dgNative`), because Kiso npm
  requires of Capacitor packages do not compile correctly.
- Su patches the DOM positionally and skips nil children: use placeholder `div`s instead of `when`.
- CUV is public domain in most jurisdictions, but the Hong Kong Bible Society asserts rights in HK/Macau.
- Change `appId` in `capacitor.config.json` before publishing.
- Not implemented yet: iOS, web (jeep-sqlite), FTS5, highlights, bookmarks, export/import, journal word cloud.
