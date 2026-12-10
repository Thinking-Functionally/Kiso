*Thinking...*

> The user wants a detailed design specification for building a lightweight, high-privacy devotional app using:
> 
> 1. **Kiso + Su** (ClojureScript-to-JavaScript compiler in TypeScript, with Su component framework) as the main development tool
> 2. **Capacitor** for cross-platform native deployment (iOS, Android, PWA)
> 3. Free Bible data and APIs
> 4. Reference projects: soap-journal, etc.
> 
> This is a very specific and interesting combination. Let me think through how Kiso/Su + Capacitor would work together and provide a comprehensive design spec.
> 
> Key considerations:
> - Kiso compiles ClojureScript to JavaScript (ES modules) via its JS backend
> - Su gives component primitives and reactive state, Capacitor handles native wrapping, and I'm mapping out an offline-first architecture with locally bundled Bible data via SQLite plus SOAP journaling, building the pipeline from Kiso/Su compilation through Vite into a Capacitor-wrapped app with local persistence.
> 
> AssemblyScript compiled via Kiso could handle performance-heavy pieces like full-text search, though the core app itself needs the JS backend since Su depends on DOM access. I'll draft this as a full design spec written in Cantonese, matching the user's language from before.
> 


# 設計規格書：輕量級離線靈修應用程式

## 「靈修筆記」— Kiso/Su + Capacitor 跨平台靈修 App

---

## 一、項目概覽

### 1.1 產品定位

一個以 SOAP 靈修法（Scripture、Observation、Application、Prayer）為核心嘅跨平台應用程式，強調私隱優先、完全離線運作、零遙測。用戶安裝後無需網路即可閱讀聖經同寫靈修日記。

### 1.2 核心技術選型理據

| 層級 | 技術 | 選型理由 |
|---|---|---|
| 語言 / 編譯器 | **Kiso** (`@thinking-functionally/kiso`) | ClojureScript → JS，零依賴，~146 KB，immutable data structures 天然適合離線數據一致性 |
| UI 框架 | **Su** (`@thinking-functionally/su`) | ~21 KB 組件框架，`defc` + `defstyle` + reactive `atom`，輕量 |
| 構建工具 | **Vite** + Kiso Vite plugin | Kiso 原生支援 `cljs()` Vite plugin，HMR 開發體驗好 |
| 跨平台運行時 | **Capacitor** | Web → iOS / Android / PWA，直接存取 Native API |
| 本地資料庫 | **@capacitor-community/sqlite** | SQLite on device，bundled Bible data + 用戶數據 |
| 全文搜索 | **SQLite FTS5** | 零額外依賴嘅全文搜索引擎 |
| 樣式 | **Su `defstyle`** + CSS custom properties | 內建 CSS-in-ClojureScript，支援主題切換 |

### 1.3 Kiso 雙 Backend 策略

根據 Kiso 文檔，JS backend 用於所有 DOM / UI 工作（Su 框架要求），AS (AssemblyScript → WebAssembly) backend 可選用於計算密集型任務。本項目嘅策略如下：

**JS backend（主要）** 負責所有 UI 渲染、路由、用戶互動、Capacitor plugin 呼叫。呢個係因為 Kiso 文檔明確指出「Use JS for anything that touches the DOM or the JS ecosystem (the su framework, Vite apps)」。

**AS backend（可選，Phase 3+）** 可以用於離線全文搜索索引建立、聖經文本比對算法等 CPU-intensive 任務。AS 輸出 ~30 KB 嘅 `.wasm` 檔案，可以喺 Web Worker 入面跑，唔阻塞 UI thread。兩個 backend 透過 `.cljc` reader conditionals (`:as` / `:cljs`) 共享核心邏輯。

---

## 二、系統架構

### 2.1 整體架構圖

```
┌─────────────────────────────────────────────────────┐
│                    Capacitor Shell                    │
│  ┌───────────┐  ┌───────────┐  ┌──────────────────┐ │
│  │    iOS     │  │  Android  │  │   PWA (Web)      │ │
│  └─────┬─────┘  └─────┬─────┘  └────────┬─────────┘ │
│        └───────────────┼─────────────────┘           │
│                        ▼                             │
│  ┌─────────────────────────────────────────────────┐ │
│  │              Capacitor Bridge                    │ │
│  │   SQLite · StatusBar · Keyboard · SplashScreen  │ │
│  └──────────────────────┬──────────────────────────┘ │
│                         ▼                            │
│  ┌─────────────────────────────────────────────────┐ │
│  │            Kiso/Su Application (JS)             │ │
│  │                                                 │ │
│  │  ┌─────────┐ ┌──────────┐ ┌──────────────────┐ │ │
│  │  │  Views   │ │ Services │ │  State (atoms)   │ │ │
│  │  │ (defc)   │ │ (defn)   │ │  (atom/ratom)    │ │ │
│  │  └────┬────┘ └────┬─────┘ └────────┬─────────┘ │ │
│  │       └───────────┼────────────────┘            │ │
│  │                   ▼                             │ │
│  │  ┌─────────────────────────────────────────┐    │ │
│  │  │         DB Layer (interop)              │    │ │
│  │  │   bible-db.cljs  ·  journal-db.cljs     │    │ │
│  │  └──────────────────┬──────────────────────┘    │ │
│  └─────────────────────┼───────────────────────────┘ │
│                        ▼                             │
│  ┌─────────────────────────────────────────────────┐ │
│  │        SQLite (on-device)                       │ │
│  │  ┌──────────────┐  ┌────────────────────────┐   │ │
│  │  │ bibles.db    │  │ user-data.db           │   │ │
│  │  │ (read-only)  │  │ (journal/highlights/…) │   │ │
│  │  └──────────────┘  └────────────────────────┘   │ │
│  └─────────────────────────────────────────────────┘ │
└─────────────────────────────────────────────────────┘
```

### 2.2 數據庫分離策略

用兩個獨立嘅 SQLite 資料庫檔案，而唔係一個。理由係：`bibles.db` 係 read-only 嘅 bundled asset，體積較大（視乎翻譯數量，約 50-200 MB），更新時直接替換檔案即可；`user-data.db` 係用戶嘅私人數據，體積小但要頻繁寫入，備份/匯出時只需處理呢個檔案。呢個分離令到 app 更新唔會意外覆蓋用戶數據。

---

## 三、項目結構

```
devotion-app/
├── src/
│   ├── app/
│   │   ├── core.cljs              # App 入口、初始化、路由
│   │   ├── routes.cljs            # 路由定義
│   │   └── theme.cljs             # 主題 (light/dark) CSS custom properties
│   │
│   ├── components/
│   │   ├── layout.cljs            # 共用 layout (header, nav, shell)
│   │   ├── modal.cljs             # 通用 modal dialog
│   │   ├── toast.cljs             # 通知 toast
│   │   └── icons.cljs             # SVG icon components
│   │
│   ├── features/
│   │   ├── reader/
│   │   │   ├── views.cljs         # 聖經閱讀器 UI
│   │   │   ├── state.cljs         # 閱讀狀態 (atom)
│   │   │   └── styles.cljs        # defstyle
│   │   │
│   │   ├── journal/
│   │   │   ├── views.cljs         # SOAP 日記 UI
│   │   │   ├── state.cljs         # 日記狀態
│   │   │   ├── editor.cljs        # 文字編輯器組件
│   │   │   └── styles.cljs
│   │   │
│   │   ├── highlights/
│   │   │   ├── views.cljs         # 高亮管理 UI
│   │   │   ├── state.cljs
│   │   │   └── styles.cljs
│   │   │
│   │   ├── search/
│   │   │   ├── views.cljs         # 搜索 UI
│   │   │   ├── state.cljs
│   │   │   └── styles.cljs
│   │   │
│   │   ├── calendar/
│   │   │   ├── views.cljs         # 日曆視圖
│   │   │   └── state.cljs
│   │   │
│   │   └── settings/
│   │       ├── views.cljs         # 設定頁面
│   │       └── state.cljs
│   │
│   ├── db/
│   │   ├── core.cljs              # SQLite 連接管理、初始化
│   │   ├── bible.cljs             # 聖經數據查詢 (read-only)
│   │   ├── journal.cljs           # 日記 CRUD
│   │   ├── highlights.cljs        # 高亮 CRUD
│   │   ├── tags.cljs              # 標籤 CRUD
│   │   ├── bookmarks.cljs         # 書籤 CRUD
│   │   └── migrations.cljs        # Schema migration 管理
│   │
│   ├── services/
│   │   ├── bible-ref.cljs         # 經文引用解析 ("John 3:16" → {:book 43 :ch 3 :v 16})
│   │   ├── export.cljs            # 數據匯出 (JSON backup)
│   │   └── import.cljs            # 數據匯入
│   │
│   └── shared/                    # .cljc 共享代碼 (JS + AS 兩個 backend 都用到)
│       ├── bible-meta.cljc        # 書卷名、章節數等 metadata
│       ├── search-utils.cljc      # 搜索文字預處理
│       └── date-utils.cljc        # 日期格式化
│
├── assets/
│   └── bibles/
│       └── bibles.db              # 預打包嘅聖經 SQLite (build-time 生成)
│
├── scripts/
│   ├── build-bible-db.ts          # 從數據源建立 bibles.db
│   └── download-translations.ts   # 從 Free Use Bible API 下載翻譯
│
├── public/
│   ├── index.html
│   └── manifest.json              # PWA manifest
│
├── ios/                           # Capacitor iOS project (auto-generated)
├── android/                       # Capacitor Android project (auto-generated)
│
├── vite.config.js
├── capacitor.config.ts
├── package.json
└── vitest.config.ts
```

---

## 四、核心模組詳細設計

### 4.1 App 入口與初始化

```clojure
;; src/app/core.cljs
(ns app.core
  (:require [su.core :as su :refer [defc defstyle]]
            [app.routes :as routes]
            [app.theme :as theme]
            [db.core :as db]))

;; App 狀態
(def app-state
  (atom {:initialized? false
         :current-route :reader
         :theme :light
         :error nil}))

;; 初始化流程
(defn init! []
  (-> (db/initialize!)          ;; 開 SQLite 連接、跑 migrations
      (.then (fn [_]
        (theme/apply-theme! (:theme @app-state))
        (swap! app-state assoc :initialized? true)))
      (.catch (fn [err]
        (swap! app-state assoc :error (str err))
        (js/console.error "Init failed:" err)))))

;; Root component
(defc root-app []
  (let [{:keys [initialized? current-route error]} @app-state]
    (cond
      error         [::error-screen {:message error}]
      (not initialized?) [::splash-screen]
      :else         [::app-shell {:route current-route}])))

;; Mount
(defn ^:export main []
  (su/mount (js/document.getElementById "app") [::root-app])
  (init!))
```

### 4.2 Capacitor 整合層

Kiso 嘅 JS interop 語法（`js/`、`.method`、`.-property`）可以直接呼叫 Capacitor plugin。以下係 interop 模式：

```clojure
;; src/db/core.cljs
(ns db.core
  (:require ["@capacitor-community/sqlite" :as sqlite-plugin]))

;; Capacitor SQLite interop
;; Kiso 嘅 JS interop: (js/...) 同 (.method obj) 直接映射到 JS

(def ^:private sqlite-connection (atom nil))
(def ^:private bible-db (atom nil))
(def ^:private user-db (atom nil))

(defn initialize! []
  (let [sqlite (.-CapacitorSQLite sqlite-plugin)
        conn   (new (.-SQLiteConnection sqlite-plugin) sqlite)]
    (reset! sqlite-connection conn)
    ;; 開啟 bibles.db (read-only, from bundled asset)
    (-> (.createConnection conn "bibles" false "no-encryption" 1 true)
        (.then (fn [db]
          (reset! bible-db db)
          (.open db)))
        ;; 開啟 user-data.db (read-write)
        (.then (fn [_]
          (.createConnection conn "user-data" false "no-encryption" 1 false)))
        (.then (fn [db]
          (reset! user-db db)
          (.open db)))
        (.then (fn [_]
          (run-migrations! @user-db))))))

(defn query-bible
  "Execute a read-only query on the Bible database."
  [sql params]
  (-> (.query @bible-db sql params)
      (.then (fn [result] (js->clj (.-values result) :keywordize-keys true)))))

(defn query-user
  "Execute a query on the user database."
  [sql params]
  (-> (.query @user-db sql params)
      (.then (fn [result] (js->clj (.-values result) :keywordize-keys true)))))

(defn execute-user
  "Execute a write statement on the user database."
  [sql params]
  (.run @user-db sql params))
```

### 4.3 聖經閱讀器

```clojure
;; src/features/reader/state.cljs
(ns features.reader.state
  (:require [db.bible :as bible-db]
            [shared.bible-meta :as meta]))

(def reader-state
  (atom {:translation "en-kjv"
         :book 43            ;; John
         :chapter 3
         :verses []
         :layout :verse      ;; :verse | :paragraph
         :compare? false
         :compare-translation "zh-cuv"
         :loading? false}))

(defn load-chapter! []
  (let [{:keys [translation book chapter]} @reader-state]
    (swap! reader-state assoc :loading? true)
    (-> (bible-db/get-chapter translation book chapter)
        (.then (fn [verses]
          (swap! reader-state assoc
            :verses verses
            :loading? false))))))

(defn navigate! [direction]
  (let [{:keys [book chapter]} @reader-state
        max-ch (meta/chapter-count book)]
    (case direction
      :next (if (< chapter max-ch)
              (swap! reader-state update :chapter inc)
              (when (< book 66)
                (swap! reader-state assoc
                  :book (inc book) :chapter 1)))
      :prev (if (> chapter 1)
              (swap! reader-state update :chapter dec)
              (when (> book 1)
                (let [prev-book (dec book)]
                  (swap! reader-state assoc
                    :book prev-book
                    :chapter (meta/chapter-count prev-book))))))
    (load-chapter!)))
```

```clojure
;; src/features/reader/views.cljs
(ns features.reader.views
  (:require [su.core :refer [defc defstyle]]
            [features.reader.state :as state]
            [features.reader.styles :refer [reader-styles]]
            [features.highlights.state :as hl-state]))

(defc verse-text
  {:style [reader-styles]}
  [{:keys [verse-num text book chapter highlights]}]
  (let [hl (some #(when (and (<= (:verse-start %) verse-num)
                              (>= (:verse-end %) verse-num)) %)
                  highlights)]
    [:span.verse
     {:class (when hl (str "highlight-" (:color hl)))
      :on-click (fn [_] (hl-state/toggle-selection! book chapter verse-num))
      :on-long-press (fn [_] (hl-state/show-color-picker! book chapter verse-num))}
     [:sup.verse-num (str verse-num)]
     (str " " text " ")]))

(defc chapter-view
  {:style [reader-styles]}
  []
  (let [{:keys [translation book chapter verses layout loading?]} @state/reader-state
        highlights (hl-state/get-chapter-highlights translation book chapter)]
    [:div.chapter-container
     (if loading?
       [:div.loading "載入中…"]
       [:div {:class (if (= layout :paragraph) "paragraph-layout" "verse-layout")}
        (map (fn [{:keys [verse text]}]
               [::verse-text {:key verse
                              :verse-num verse
                              :text text
                              :book book
                              :chapter chapter
                              :highlights highlights}])
             verses)])]))

(defc bible-reader
  {:style [reader-styles]}
  []
  (let [{:keys [book chapter translation]} @state/reader-state]
    [:div.reader
     [::reader-header]
     [::book-chapter-selector
      {:book book :chapter chapter
       :on-change (fn [b c]
                    (swap! state/reader-state assoc :book b :chapter c)
                    (state/load-chapter!))}]
     [::chapter-view]
     [::reader-nav
      {:on-prev #(state/navigate! :prev)
       :on-next #(state/navigate! :next)}]]))
```

```clojure
;; src/features/reader/styles.cljs
(ns features.reader.styles
  (:require [su.core :refer [defstyle]]))

(defstyle reader-styles
  [:.reader
   {:display "flex"
    :flex-direction "column"
    :height "100%"
    :overflow "hidden"}]

  [:.chapter-container
   {:flex "1"
    :overflow-y "auto"
    :padding "1rem"
    :-webkit-overflow-scrolling "touch"}]

  [:.verse-layout
   {:line-height "1.8"}]

  [:.paragraph-layout
   {:line-height "1.6"
    :text-indent "1.5em"}]

  [:.verse
   {:cursor "pointer"
    :border-radius "2px"
    :transition "background-color 0.15s ease"}]

  [:.verse-num
   {:font-size "0.7em"
    :color "var(--color-text-secondary)"
    :vertical-align "super"
    :margin-right "2px"
    :user-select "none"}]

  [:.highlight-yellow {:background-color "var(--hl-yellow)"}]
  [:.highlight-green  {:background-color "var(--hl-green)"}]
  [:.highlight-blue   {:background-color "var(--hl-blue)"}]
  [:.highlight-pink   {:background-color "var(--hl-pink)"}]
  [:.highlight-orange {:background-color "var(--hl-orange)"}]
  [:.highlight-purple {:background-color "var(--hl-purple)"}]

  [:.loading
   {:display "flex"
    :align-items "center"
    :justify-content "center"
    :height "100%"
    :color "var(--color-text-secondary)"}])
```

### 4.4 SOAP 日記模組

```clojure
;; src/features/journal/state.cljs
(ns features.journal.state
  (:require [db.journal :as journal-db]
            [db.bible :as bible-db]))

(def journal-state
  (atom {:mode :list         ;; :list | :edit | :view
         :entries []
         :current-entry nil
         :filter-tag nil
         :search-query ""
         :draft {:scripture-ref ""
                 :scripture-text ""
                 :observation ""
                 :application ""
                 :prayer ""
                 :tags []}}))

(defn new-entry-from-reader!
  "從閱讀器選中嘅經文開始新日記。"
  [translation book chapter verse-start verse-end]
  (-> (bible-db/get-verse-range translation book chapter verse-start verse-end)
      (.then (fn [verses]
        (let [ref-str (bible-db/format-ref book chapter verse-start verse-end)
              text (clojure.string/join " " (map :text verses))]
          (swap! journal-state assoc
            :mode :edit
            :draft {:scripture-ref ref-str
                    :scripture-text text
                    :observation ""
                    :application ""
                    :prayer ""
                    :tags []}))))))

(defn save-entry! []
  (let [{:keys [draft]} @journal-state
        entry-id (str (random-uuid))
        now (.toISOString (js/Date.))]
    (-> (journal-db/insert-entry!
          (assoc draft :id entry-id
                       :created-at now
                       :updated-at now))
        (.then (fn [_]
          (swap! journal-state assoc :mode :list)
          (load-entries!))))))

(defn load-entries! []
  (let [{:keys [filter-tag search-query]} @journal-state]
    (-> (journal-db/list-entries {:tag filter-tag :query search-query})
        (.then (fn [entries]
          (swap! journal-state assoc :entries entries))))))
```

```clojure
;; src/features/journal/views.cljs
(ns features.journal.views
  (:require [su.core :refer [defc defstyle]]
            [features.journal.state :as state]
            [features.journal.styles :refer [journal-styles]]
            [components.modal :as modal]))

(defc soap-field
  {:style [journal-styles]}
  [{:keys [label icon value on-change placeholder]}]
  [:div.soap-field
   [:div.soap-field-header
    [:span.soap-icon icon]
    [:span.soap-label label]]
   [:textarea.soap-input
    {:value value
     :placeholder placeholder
     :on-input (fn [e] (on-change (.. e -target -value)))
     :rows 4}]])

(defc journal-editor
  {:style [journal-styles]}
  []
  (let [{:keys [draft]} @state/journal-state
        update-draft! (fn [k v]
                        (swap! state/journal-state assoc-in [:draft k] v))]
    [:div.journal-editor
     ;; Scripture (auto-filled)
     [:div.scripture-block
      [:div.scripture-ref (:scripture-ref draft)]
      [:blockquote.scripture-text (:scripture-text draft)]]

     ;; O - Observation
     [::soap-field {:label "觀察 Observation"
                    :icon "👁"
                    :value (:observation draft)
                    :on-change #(update-draft! :observation %)
                    :placeholder "呢段經文講咗啲乜？你留意到啲乜？"}]

     ;; A - Application
     [::soap-field {:label "應用 Application"
                    :icon "🎯"
                    :value (:application draft)
                    :on-change #(update-draft! :application %)
                    :placeholder "呢段經文點樣應用喺你嘅生活？"}]

     ;; P - Prayer
     [::soap-field {:label "禱告 Prayer"
                    :icon "🙏"
                    :value (:prayer draft)
                    :on-change #(update-draft! :prayer %)
                    :placeholder "根據今日嘅領受，你想點樣禱告？"}]

     ;; Tags
     [::tag-input {:tags (:tags draft)
                   :on-change #(update-draft! :tags %)}]

     ;; Actions
     [:div.editor-actions
      [:button.btn-secondary
       {:on-click #(swap! state/journal-state assoc :mode :list)}
       "取消"]
      [:button.btn-primary
       {:on-click #(state/save-entry!)}
       "儲存"]]]))
```

### 4.5 主題系統

```clojure
;; src/app/theme.cljs
(ns app.theme)

(def themes
  {:light
   {"--color-bg"             "#FFFFFF"
    "--color-bg-secondary"   "#F5F5F0"
    "--color-text"           "#1A1A1A"
    "--color-text-secondary" "#6B7280"
    "--color-primary"        "#4A6741"
    "--color-primary-light"  "#E8F0E6"
    "--color-border"         "#E5E5E0"
    "--color-surface"        "#FFFFFF"
    "--hl-yellow"            "rgba(253, 224, 71, 0.4)"
    "--hl-green"             "rgba(134, 239, 172, 0.4)"
    "--hl-blue"              "rgba(147, 197, 253, 0.4)"
    "--hl-pink"              "rgba(249, 168, 212, 0.4)"
    "--hl-orange"            "rgba(253, 186, 116, 0.4)"
    "--hl-purple"            "rgba(196, 181, 253, 0.4)"}

   :dark
   {"--color-bg"             "#1A1A1A"
    "--color-bg-secondary"   "#2D2D2D"
    "--color-text"           "#E5E5E0"
    "--color-text-secondary" "#9CA3AF"
    "--color-primary"        "#7BA370"
    "--color-primary-light"  "#2D3B2A"
    "--color-border"         "#404040"
    "--color-surface"        "#252525"
    "--hl-yellow"            "rgba(253, 224, 71, 0.25)"
    "--hl-green"             "rgba(134, 239, 172, 0.25)"
    "--hl-blue"              "rgba(147, 197, 253, 0.25)"
    "--hl-pink"              "rgba(249, 168, 212, 0.25)"
    "--hl-orange"            "rgba(253, 186, 116, 0.25)"
    "--hl-purple"            "rgba(196, 181, 253, 0.25)"}

   :sepia
   {"--color-bg"             "#F4ECD8"
    "--color-bg-secondary"   "#EDE3CB"
    "--color-text"           "#3E2C1C"
    "--color-text-secondary" "#7A6550"
    "--color-primary"        "#8B6914"
    "--color-primary-light"  "#F0E4C8"
    "--color-border"         "#D4C9A8"
    "--color-surface"        "#F9F3E3"}})

(defn apply-theme! [theme-key]
  (let [vars (get themes theme-key)
        style (.-style js/document.documentElement)]
    (doseq [[prop val] vars]
      (.setProperty style prop val))))
```

---

## 五、SQLite Schema 完整定義

### 5.1 bibles.db（預打包，唯讀）

```sql
-- ===== bibles.db =====
-- Build-time 生成，隨 app 一齊 bundle

CREATE TABLE translations (
  id          TEXT PRIMARY KEY,   -- e.g. 'en-kjv', 'zh-cuv', 'zh-cunpss'
  name        TEXT NOT NULL,      -- e.g. 'King James Version'
  name_local  TEXT,               -- e.g. '和合本'
  language    TEXT NOT NULL,      -- ISO 639-1: 'en', 'zh'
  direction   TEXT DEFAULT 'ltr', -- 'ltr' | 'rtl'
  license     TEXT,
  source      TEXT                -- 數據來源 URL
);

CREATE TABLE books (
  id          INTEGER PRIMARY KEY,  -- 1-66
  name_en     TEXT NOT NULL,        -- 'Genesis', 'Exodus', ...
  name_zh     TEXT,                 -- '創世記', '出埃及記', ...
  abbrev_en   TEXT NOT NULL,        -- 'Gen', 'Exo', ...
  abbrev_zh   TEXT,                 -- '創', '出', ...
  testament   TEXT NOT NULL,        -- 'OT' | 'NT'
  chapters    INTEGER NOT NULL      -- 該書卷嘅章數
);

CREATE TABLE verses (
  id              INTEGER PRIMARY KEY AUTOINCREMENT,
  translation_id  TEXT NOT NULL REFERENCES translations(id),
  book            INTEGER NOT NULL REFERENCES books(id),
  chapter         INTEGER NOT NULL,
  verse           INTEGER NOT NULL,
  text            TEXT NOT NULL
);

-- 查詢用索引
CREATE UNIQUE INDEX idx_verse_lookup
  ON verses(translation_id, book, chapter, verse);

CREATE INDEX idx_verse_chapter
  ON verses(translation_id, book, chapter);

-- FTS5 全文搜索虛擬表
CREATE VIRTUAL TABLE verses_fts USING fts5(
  text,
  content='verses',
  content_rowid='id',
  tokenize='unicode61'
);

-- 觸發器：保持 FTS 索引同步（build-time 填充後其實唔需要，但保險起見加上）
CREATE TRIGGER verses_ai AFTER INSERT ON verses BEGIN
  INSERT INTO verses_fts(rowid, text) VALUES (new.id, new.text);
END;

-- Cross-references（來自 openbible.info，optional）
CREATE TABLE cross_references (
  id          INTEGER PRIMARY KEY AUTOINCREMENT,
  from_book   INTEGER NOT NULL,
  from_ch     INTEGER NOT NULL,
  from_vs     INTEGER NOT NULL,
  from_ve     INTEGER,           -- NULL = single verse
  to_book     INTEGER NOT NULL,
  to_ch       INTEGER NOT NULL,
  to_vs       INTEGER NOT NULL,
  to_ve       INTEGER,
  votes       INTEGER DEFAULT 0  -- openbible.info community votes
);

CREATE INDEX idx_xref_from ON cross_references(from_book, from_ch, from_vs);
```

### 5.2 user-data.db（用戶數據，讀寫）

```sql
-- ===== user-data.db =====
-- 首次啟動時建立，用戶數據全部喺度

-- Schema 版本管理
CREATE TABLE schema_version (
  version     INTEGER PRIMARY KEY,
  applied_at  TEXT NOT NULL
);

-- 靈修日記
CREATE TABLE journal_entries (
  id              TEXT PRIMARY KEY,       -- UUID v4
  scripture_ref   TEXT NOT NULL,          -- 'John 3:16-18'
  scripture_text  TEXT,                   -- 經文全文 snapshot
  translation_id  TEXT,                   -- 寫嗰陣用嘅翻譯
  observation     TEXT DEFAULT '',
  application     TEXT DEFAULT '',
  prayer          TEXT DEFAULT '',
  created_at      TEXT NOT NULL,          -- ISO 8601
  updated_at      TEXT NOT NULL
);

CREATE INDEX idx_journal_created ON journal_entries(created_at);

-- 標籤
CREATE TABLE tags (
  id    TEXT PRIMARY KEY,                 -- UUID
  name  TEXT NOT NULL UNIQUE,
  color TEXT                              -- optional tag 顏色
);

CREATE TABLE entry_tags (
  entry_id  TEXT NOT NULL REFERENCES journal_entries(id) ON DELETE CASCADE,
  tag_id    TEXT NOT NULL REFERENCES tags(id) ON DELETE CASCADE,
  PRIMARY KEY (entry_id, tag_id)
);

CREATE INDEX idx_entry_tags_tag ON entry_tags(tag_id);

-- 經文高亮
CREATE TABLE highlights (
  id              TEXT PRIMARY KEY,
  translation_id  TEXT NOT NULL,
  book            INTEGER NOT NULL,
  chapter         INTEGER NOT NULL,
  verse_start     INTEGER NOT NULL,
  verse_end       INTEGER NOT NULL,
  color           TEXT NOT NULL CHECK (color IN
                    ('yellow','green','blue','pink','orange','purple')),
  note            TEXT,
  created_at      TEXT NOT NULL,
  updated_at      TEXT NOT NULL
);

CREATE INDEX idx_hl_location
  ON highlights(translation_id, book, chapter);

-- 書籤
CREATE TABLE bookmarks (
  id              TEXT PRIMARY KEY,
  translation_id  TEXT NOT NULL,
  book            INTEGER NOT NULL,
  chapter         INTEGER NOT NULL,
  verse           INTEGER,               -- NULL = 書籤指向成章
  label           TEXT,                   -- optional 自訂標籤
  created_at      TEXT NOT NULL
);

CREATE INDEX idx_bm_location ON bookmarks(translation_id, book, chapter);

-- 閱讀紀錄（用於「歷史」同「今日回顧」功能）
CREATE TABLE reading_history (
  id              INTEGER PRIMARY KEY AUTOINCREMENT,
  translation_id  TEXT NOT NULL,
  book            INTEGER NOT NULL,
  chapter         INTEGER NOT NULL,
  read_at         TEXT NOT NULL           -- ISO 8601
);

CREATE INDEX idx_rh_date ON reading_history(read_at);

-- 用戶設定（key-value store）
CREATE TABLE settings (
  key   TEXT PRIMARY KEY,
  value TEXT
);

-- 預設設定
INSERT INTO settings (key, value) VALUES
  ('theme', '"light"'),
  ('default_translation', '"en-kjv"'),
  ('font_size', '16'),
  ('reader_layout', '"verse"'),
  ('locale', '"zh-HK"');

-- 日記全文搜索
CREATE VIRTUAL TABLE journal_fts USING fts5(
  scripture_ref,
  observation,
  application,
  prayer,
  content='journal_entries',
  content_rowid='rowid',
  tokenize='unicode61'
);
```

---

## 六、Capacitor 配置

```typescript
// capacitor.config.ts
import type { CapacitorConfig } from '@capacitor/cli';

const config: CapacitorConfig = {
  appId: 'com.devotion.soapjournal',
  appName: '靈修筆記',
  webDir: 'dist',
  
  plugins: {
    SplashScreen: {
      launchShowDuration: 2000,
      launchAutoHide: true,
      backgroundColor: '#F5F5F0',
      androidScaleType: 'CENTER_CROP',
      showSpinner: false,
    },
    
    StatusBar: {
      style: 'LIGHT',           // 會根據 theme 動態切換
      backgroundColor: '#FFFFFF',
    },
    
    Keyboard: {
      resize: 'body',           // 鍵盤彈出時 resize body
      resizeOnFullScreen: true,
    },
    
    CapacitorSQLite: {
      iosDatabaseLocation: 'Library/CapacitorDatabase',
      iosIsEncryption: false,
      iosKeychainPrefix: 'devotion',
      androidIsEncryption: false,
      electronIsEncryption: false,
    },
  },

  // iOS 特定設定
  ios: {
    contentInset: 'automatic',
    allowsLinkPreview: false,
    scrollEnabled: false,       // 我哋自己管理 scroll
  },

  // Android 特定設定
  android: {
    allowMixedContent: false,
    captureInput: true,
    webContentsDebuggingEnabled: false,  // production 設 false
  },

  // PWA / Web
  server: {
    androidScheme: 'https',     // Android WebView 用 https scheme
  },
};

export default config;
```

---

## 七、Vite 構建配置

```javascript
// vite.config.js
import { defineConfig } from 'vite';
import { cljs } from '@thinking-functionally/kiso/vite';

export default defineConfig({
  plugins: [cljs()],
  
  build: {
    target: 'es2020',           // Capacitor WebView 支援
    outDir: 'dist',
    assetsInlineLimit: 0,       // 唔 inline assets（SQLite db 檔案要保持原樣）
    rollupOptions: {
      output: {
        manualChunks: {
          // 將 Kiso runtime 獨立 chunk，方便 cache
          'kiso-runtime': ['@thinking-functionally/kiso'],
          'su-runtime': ['@thinking-functionally/su'],
        },
      },
    },
  },

  // 開發 server 設定
  server: {
    port: 5173,
    strictPort: true,
  },

  // 確保 .cljs 同 .cljc 檔案被正確處理
  assetsInclude: ['**/*.db'],   // SQLite 檔案作為 asset
});
```

---

## 八、聖經數據打包腳本

```typescript
// scripts/build-bible-db.ts
// 用途：build-time 從數據源生成 bibles.db
// 執行：npx tsx scripts/build-bible-db.ts

import Database from 'better-sqlite3';
import fs from 'fs';
import path from 'path';

const TRANSLATIONS = [
  // 英文
  { id: 'en-kjv',    source: 'scrollmapper', name: 'King James Version',        lang: 'en' },
  { id: 'en-web',    source: 'scrollmapper', name: 'World English Bible',       lang: 'en' },
  { id: 'en-asv',    source: 'scrollmapper', name: 'American Standard Version', lang: 'en' },
  // 中文
  { id: 'zh-cuv',    source: 'helloao',      name: '和合本',                      lang: 'zh' },
  { id: 'zh-cunpss', source: 'helloao',      name: '和合本修訂版',                 lang: 'zh' },
];

const DB_PATH = path.resolve(__dirname, '../assets/bibles/bibles.db');

async function downloadFromHelloAO(translationId: string): Promise<any[]> {
  // Free Use Bible API - MIT license, no API key required
  const baseUrl = 'https://bible.helloao.org/api';
  const books = [];
  
  // 下載每卷書嘅每一章
  for (let book = 1; book <= 66; book++) {
    const bookData = await fetch(`${baseUrl}/${translationId}/${book}.json`).then(r => r.json());
    for (const chapter of bookData.chapters) {
      for (const verse of chapter.verses) {
        books.push({
          book,
          chapter: chapter.number,
          verse: verse.number,
          text: verse.text,
        });
      }
    }
    console.log(`  Downloaded book ${book}/66`);
  }
  return books;
}

function loadFromScrollmapper(translationId: string): any[] {
  // scrollmapper/bible_databases 提供 SQLite 格式
  const srcDb = new Database(
    path.resolve(__dirname, `../bible-sources/scrollmapper/${translationId}.db`),
    { readonly: true }
  );
  const rows = srcDb.prepare(
    'SELECT b AS book, c AS chapter, v AS verse, t AS text FROM t_kjv'
  ).all();
  srcDb.close();
  return rows;
}

async function main() {
  // 確保目錄存在
  fs.mkdirSync(path.dirname(DB_PATH), { recursive: true });
  
  // 如果已存在就刪除
  if (fs.existsSync(DB_PATH)) fs.unlinkSync(DB_PATH);
  
  const db = new Database(DB_PATH);
  
  // 建立 schema
  db.exec(fs.readFileSync(
    path.resolve(__dirname, '../src/db/schema-bibles.sql'), 'utf-8'
  ));
  
  // 填充 books metadata
  const booksData = JSON.parse(fs.readFileSync(
    path.resolve(__dirname, '../bible-sources/books.json'), 'utf-8'
  ));
  const insertBook = db.prepare(
    'INSERT INTO books VALUES (?, ?, ?, ?, ?, ?, ?)'
  );
  for (const b of booksData) {
    insertBook.run(b.id, b.name_en, b.name_zh, b.abbrev_en, b.abbrev_zh, b.testament, b.chapters);
  }
  
  // 逐個翻譯填充
  const insertTranslation = db.prepare(
    'INSERT INTO translations (id, name, language) VALUES (?, ?, ?)'
  );
  const insertVerse = db.prepare(
    'INSERT INTO verses (translation_id, book, chapter, verse, text) VALUES (?, ?, ?, ?, ?)'
  );
  
  for (const t of TRANSLATIONS) {
    console.log(`Processing ${t.id}...`);
    insertTranslation.run(t.id, t.name, t.lang);
    
    let verses: any[];
    if (t.source === 'scrollmapper') {
      verses = loadFromScrollmapper(t.id);
    } else {
      verses = await downloadFromHelloAO(t.id);
    }
    
    const insertMany = db.transaction((rows: any[]) => {
      for (const row of rows) {
        insertVerse.run(t.id, row.book, row.chapter, row.verse, row.text);
      }
    });
    insertMany(verses);
    
    console.log(`  ${verses.length} verses inserted`);
  }
  
  // 建立 FTS 索引
  console.log('Building FTS index...');
  db.exec("INSERT INTO verses_fts(verses_fts) VALUES('rebuild')");
  
  // 優化
  db.exec('ANALYZE');
  db.exec('VACUUM');
  
  const stats = fs.statSync(DB_PATH);
  console.log(`\nDone! bibles.db size: ${(stats.size / 1024 / 1024).toFixed(1)} MB`);
  
  db.close();
}

main().catch(console.error);
```

---

## 九、路由設計

因為 Capacitor app 係 SPA，路由用簡單嘅 hash-based 方案，唔使引入額外依賴：

```clojure
;; src/app/routes.cljs
(ns app.routes
  (:require [su.core :refer [defc defstyle]]
            [features.reader.views :as reader]
            [features.journal.views :as journal]
            [features.search.views :as search]
            [features.calendar.views :as calendar]
            [features.settings.views :as settings]))

(def routes
  {:reader   {:component reader/bible-reader
              :icon "📖"
              :label "閱讀"}
   :journal  {:component journal/journal-page
              :icon "✏️"
              :label "日記"}
   :search   {:component search/search-page
              :icon "🔍"
              :label "搜索"}
   :calendar {:component calendar/calendar-page
              :icon "📅"
              :label "日曆"}
   :settings {:component settings/settings-page
              :icon "⚙️"
              :label "設定"}})

(def current-route (atom :reader))

(defn navigate! [route-key]
  (reset! current-route route-key))

(defc bottom-nav
  {:style [nav-styles]}
  []
  (let [active @current-route]
    [:nav.bottom-nav
     (map (fn [[k {:keys [icon label]}]]
            [:button.nav-item
             {:key (name k)
              :class (when (= k active) "active")
              :on-click #(navigate! k)}
             [:span.nav-icon icon]
             [:span.nav-label label]])
          routes)]))

(defc route-view []
  (let [route-key @current-route
        {:keys [component]} (get routes route-key)]
    [:div.route-container
     [component]]))

(defstyle nav-styles
  [:.bottom-nav
   {:display "flex"
    :justify-content "space-around"
    :align-items "center"
    :height "56px"
    :border-top "1px solid var(--color-border)"
    :background "var(--color-surface)"
    :padding-bottom "env(safe-area-inset-bottom)"}]

  [:.nav-item
   {:display "flex"
    :flex-direction "column"
    :align-items "center"
    :gap "2px"
    :border "none"
    :background "none"
    :color "var(--color-text-secondary)"
    :font-size "0.7rem"
    :cursor "pointer"
    :padding "4px 12px"
    :transition "color 0.2s ease"}]

  [:.nav-item.active
   {:color "var(--color-primary)"}]

  [:.nav-icon
   {:font-size "1.2rem"}])
```

---

## 十、數據匯出/匯入（備份）

```clojure
;; src/services/export.cljs
(ns services.export
  (:require [db.core :as db]
            ["@capacitor/filesystem" :as fs-plugin]
            ["@capacitor/share" :as share-plugin]))

(defn export-all-data!
  "將所有用戶數據匯出為 JSON 檔案。"
  []
  (-> (js/Promise.all
        #js [(db/query-user "SELECT * FROM journal_entries" #js [])
             (db/query-user "SELECT * FROM tags" #js [])
             (db/query-user "SELECT * FROM entry_tags" #js [])
             (db/query-user "SELECT * FROM highlights" #js [])
             (db/query-user "SELECT * FROM bookmarks" #js [])
             (db/query-user "SELECT * FROM reading_history" #js [])
             (db/query-user "SELECT * FROM settings" #js [])])
      (.then (fn [results]
        (let [[entries tags entry-tags highlights bookmarks history settings] results
              backup {:version 1
                      :exported-at (.toISOString (js/Date.))
                      :app "devotion-soap"
                      :data {:journal-entries entries
                             :tags tags
                             :entry-tags entry-tags
                             :highlights highlights
                             :bookmarks bookmarks
                             :reading-history history
                             :settings settings}}]
          (js/JSON.stringify (clj->js backup) nil 2))))
      (.then (fn [json-str]
        (let [filename (str "devotion-backup-"
                            (.toISOString (js/Date.))
                            ".json")
              Filesystem (.-Filesystem fs-plugin)]
          (-> (.writeFile Filesystem
                (clj->js {:path filename
                          :data json-str
                          :directory (.-Documents (.-Directory fs-plugin))
                          :encoding "utf8"}))
              (.then (fn [result]
                ;; 用 native share dialog
                (let [Share (.-Share share-plugin)]
                  (.share Share
                    (clj->js {:title "靈修筆記備份"
                              :text "匯出靈修日記數據"
                              :url (.-uri result)
                              :dialogTitle "分享備份檔案"})))))))))))
```

---

## 十一、性能預算與指標

| 指標 | 目標 | 備註 |
|---|---|---|
| App bundle (JS) | < 300 KB gzipped | Kiso runtime ~146 KB + Su ~21 KB + app code |
| bibles.db | < 150 MB | 5 個翻譯（KJV + WEB + ASV + 和合本 + 修訂版） |
| 首次啟動 | < 3 秒 | 複製 bundled DB 到 app directory |
| 章節載入 | < 100 ms | SQLite indexed query |
| FTS 搜索 | < 300 ms | FTS5 全文搜索 |
| 記憶體使用 | < 80 MB | 避免一次載入整本聖經到記憶體 |
| 離線可用 | 100% | 所有功能喺離線狀態下正常運作 |

---

## 十二、實施路線圖

### Phase 1 — MVP（6 週）

核心功能：Vite + Kiso/Su 項目搭建、Capacitor 整合、SQLite 初始化流程、聖經閱讀器（單翻譯、章節瀏覽、經文顯示）、SOAP 日記（新建、編輯、列表瀏覽）、基本導航（底部 tab bar）、light/dark 主題切換。Build script 打包 2 個翻譯（KJV + 和合本）。

### Phase 2 — 完善體驗（4 週）

經文高亮（6 色）、書籤系統、標籤系統（建立、指派、篩選）、聖經全文搜索（FTS5）、日記全文搜索、日曆視圖（月曆 + 日記標記）、「歷史上嘅今日」回顧功能、閱讀歷史。

### Phase 3 — 進階功能（3 週）

多翻譯切換 + 並排對照、段落/經文排版模式切換、Cross-references 顯示、數據匯出/匯入（JSON 備份）、字體大小調整、Sepia 主題、經文跳轉欄（quick jump bar）。

### Phase 4 — 打磨同發佈（2 週）

iOS / Android 平台測試同修復、PWA service worker 離線 cache、App Store / Play Store 上架準備（icon、screenshots、描述）、性能優化（lazy loading、virtual scroll for long chapters）、無障礙（accessibility）基本支援。

### Phase 5 — 可選擴展

Kiso AS backend 用於 Web Worker 內嘅搜索索引預建立、optional 翻譯下載管理器（從 Free Use Bible API 下載更多翻譯）、widget（iOS / Android 主畫面經文 widget，需要 native code）、讀經計劃功能。

---

## 十三、開發指令速查

```bash
# 初始化項目
npm init -y
npm install @thinking-functionally/kiso @thinking-functionally/su
npm install @capacitor/cli @capacitor/core
npm install @capacitor/ios @capacitor/android
npm install @capacitor-community/sqlite
npm install @capacitor/filesystem @capacitor/share
npm install @capacitor/status-bar @capacitor/keyboard @capacitor/splash-screen
npm install -D vite better-sqlite3 tsx vitest

# Capacitor 初始化
npx cap init "靈修筆記" "com.devotion.soapjournal" --web-dir dist

# 加 native platforms
npx cap add ios
npx cap add android

# 開發
npx vite                         # 開發 server (localhost:5173)

# 構建
npx tsx scripts/build-bible-db.ts  # 生成 bibles.db
npx vite build                     # 構建 web assets → dist/
npx cap copy                       # 複製 dist/ 到 native projects
npx cap sync                       # copy + update native plugins

# 測試
npx vitest                         # 單元測試
npx vitest --coverage              # 覆蓋率

# Native 開發
npx cap open ios                   # 開 Xcode
npx cap open android               # 開 Android Studio
npx cap run ios --target <device>  # 直接跑喺 device
npx cap run android --target <device>

# Kiso 編譯檢查
npx kiso compile src/ --out-dir dist-check/ --source-map
```

---

呢份規格書覆蓋咗從架構設計到實施細節嘅所有層面。Kiso/Su 嘅優勢喺於佢嘅 immutable data structures 同 functional programming paradigm 天然適合管理離線應用嘅狀態一致性，而 Su 嘅 `defstyle` 令到樣式同組件共存唔使額外嘅 CSS toolchain。配合 Capacitor 嘅 native bridge，你可以用純 ClojureScript 寫出一個真正跨平台嘅靈修 app。

有邊個模組你想我再深入展開？例如我可以寫完整嘅 search 模組、日曆組件、或者 AS backend 嘅 Web Worker 整合方案。