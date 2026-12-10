# @thinking-functionally/su

[![npm version](https://img.shields.io/npm/v/@thinking-functionally/su.svg)](https://www.npmjs.com/package/@thinking-functionally/su)
[![license](https://img.shields.io/npm/l/@thinking-functionally/su.svg)](https://github.com/Thinking-Functionally/Kiso/blob/main/LICENSE)

Reactive Web Component framework for ClojureScript, powered by [Kiso](https://www.npmjs.com/package/@thinking-functionally/kiso).

**su** (素) — *plain, essential* in Japanese.

This package is maintained in the Thinking-Functionally fork and continues the closed
`@clojurewasm/su` project under the `@thinking-functionally` scope.

**[Live Showcase](https://Thinking-Functionally.github.io/Kiso/)** | **[Documentation](https://github.com/Thinking-Functionally/Kiso/tree/main/docs)**

## Install

```bash
npm install @thinking-functionally/kiso @thinking-functionally/su
npm install -D vite
```

## Quick Start

```js
// vite.config.js
import { cljs } from '@thinking-functionally/kiso/vite';
export default { plugins: [cljs()] };
```

```clojure
;; src/main.cljs
(ns my.app
  (:require [su.core :as su :refer [defc defstyle]]))

(defstyle counter-styles
  [:.counter {:display "flex" :gap "8px" :align-items "center"}])

(defc my-counter
  {:style [counter-styles]}
  []
  (let [n (atom 0)]
    [:div.counter
     [:button {:on-click #(swap! n dec)} "-"]
     [:span (str @n)]
     [:button {:on-click #(swap! n inc)} "+"]]))

(su/mount (js/document.getElementById "app") [::my-counter])
```

```bash
npx vite
```

## Sequences as children

Inside a view you can use `map` / `for` results directly as children, like Reagent. Lazy seqs, lists and nested sequences are flattened and `nil` is skipped:

```clojure
[:ul (map (fn [x] [:li x]) items)]
```

The renderer realizes the whole sequence, so never pass an infinite one (use `take`).

## Features

- **Custom Elements** with Shadow DOM isolation via `defc`
- **Auto-wrap reactivity** — `defc` auto-wraps hiccup for reactive updates
- **Fine-grained reactivity** — atoms, effects, computed values
- **Scoped CSS** via `defstyle` (Garden-like syntax)
- **Context API** — `provide` / `use-context` across Shadow DOM
- **Props Channeling** — pass atoms directly to child components
- **HMR** — hot module replacement via Kiso's Vite plugin
- **~21 KB** package size

## API Overview

| Function        | Description                          |
|-----------------|--------------------------------------|
| `defc`          | Define a Custom Element              |
| `defstyle`      | Define a scoped stylesheet           |
| `mount`         | Render component tree into DOM       |
| `effect`        | Reactive side-effect                 |
| `computed`      | Lazy derived value                   |
| `provide`       | Provide context to descendants       |
| `use-context`   | Consume context from ancestor        |
| `on-mount`      | Lifecycle: after mount               |
| `on-unmount`    | Lifecycle: before unmount            |
| `global-style!` | Apply stylesheet to document         |
| `enable-trace`  | DevTools: log atom changes           |

## License

[MIT](https://github.com/Thinking-Functionally/Kiso/blob/main/LICENSE)
