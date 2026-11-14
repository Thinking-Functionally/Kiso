# Figgie · L2 Lab

以 **Kiso 編譯的 ClojureScript + su**，用真實 BTC Level 2 order book
研究 Jane Street Figgie 背後的貝葉斯推斷、條件期望、邊際價值及逆向選擇。
**沒有卡牌遊戲、發牌或花色模型。**

研究結果及限制見 [REPORT.md](./REPORT.md)。

## 啟動及驗證

需要 Node.js 20+，以及 repository 已建置的本地 Kiso／su packages。
所有指令都必須在本目錄執行；不要在 repository 根目錄執行 build/install。

```sh
cd examples/figgie
npm install --cache .npm-cache
npm run dev -- --host 127.0.0.1
```

```sh
npm test
npm run test:research
npm run build
npm run test:e2e
```

瀏覽器測試使用 Playwright Chromium，會自行啟停本地 preview server。
如需安裝瀏覽器：

```sh
npx playwright install chromium
npm run test:e2e
```

## 互動實驗

介面分三個分頁：**01 預測結果**（預設）、**02 L2 數學實驗**、**03 Figgie 數學**，可用 ←／→／Home／End 切換。

- 01：隨 app 建置 `forecast.json`（`formatVersion: 2`）；八視野總表列出持出期（最後 15% 時間，只計分一次）
  的樣本數、平市門檻、價格與組合的方向準確率（95% 區間，◆ 標示區間不含 50%）及 log-loss 增益；
  每視野可展開四個模型的詳細指標。準確率不等於獲利。
- 03：步驟 1 用 Figgie 手牌（可改四個花色張數）示範貝葉斯推斷；步驟 2 將盤口類比為手牌並計出 B、A、I、mid、microprice；
  之後用同一真實盤口示範貝葉斯更新、條件期望與逆向選擇（假設數字為教學用途）。

### ClojureScript 實現（03 分頁）

- **純函數放 `src/figgie/model.cljs`**，冇 DOM，可由 `tests/model.test.js` 直接編譯測試。
  - `binom`、`configurations`、`config-weight`、`suit-posterior`：8 種牌組配置（`mapcat` 展開四個花色 × 兩種 10／8 排列），
    每個配置權重 ＝ `(reduce * (map ... suits counts))` 即 ∏ C(n,k)，歸一化後 `share` 按「12 張花色」或「目標花色」分組加總，得後驗。
  - `bayes`、`features`、`sweep`、`expected-markout`：盤口版本嘅似然更新、不平衡／microprice、吃盤成本、條件期望。
  - 輸入無效時返回 `{:error ...}` map，而唔係拋例外，UI 就顯示 `[:p.error ...]`。
- **介面放 `src/figgie/app.cljs`**：全部狀態喺一個 `(defonce state (atom {...}))`；`cards-step`、`book-reading-step`、`bayes-step` 等係
  `state → hiccup` 純函數，`figgie-view` 將它們拼成頁面；`su` 嘅 `defc lob-app` 每次 atom 變化重畫。
  `control` 以 `change!` 更新 atom，所以改手牌張數即時重算後驗。
- Kiso 將 `.cljs` 編譯成 JS 模組，`vite` 打包；`tests/model.test.js` 用 `compile` 即時編譯 model，所以 ClojureScript 邏輯同瀏覽器行為一致。

以下（回到 02 分頁）的內容：

- 真實 `20260929.json` 第一行的 20 層雙邊盤口，保留來源及 exchange timestamp。
- 調整最佳買／賣數量，核對 mid、spread、depth imbalance、microprice；
  改動後清楚標示為反事實情景，不冒充新的市場觀測。
- 自行指定 prior／likelihood，學習 Bayes 正規化及零機率證據。
  這些是假設數字，不是從盤口自動推導的已訓練概率。
- 逐層計算假想買／賣 sweep 的 VWAP、總成本與最後價位；
  超出可見深度顯式報錯，不向隱藏深度外推。
- 展示條件期望與逆向選擇；不把方向預測當成可執行盈利。
- 01 支援載入其他 `formatVersion: 2` 預測報告（舊版 `formatVersion: 1` 會被明確拒絕）；
  檔案只在瀏覽器記憶體讀取，不上傳。

## 重現研究

`DATA_DIRECTORY` 指向既有 BTC_FULL 目錄，僅唯讀；直接串流 `.json.gz`，
不在原始數據目錄解壓。輸出必須位於本例目錄內。

研究數學全部係 ClojureScript（`src/figgie/research/*.cljs`）；每個 `research:*` script 會先用
`vite.research.config.js` 編成 `dist-research/`，再由 Node 薄殼（`research/*.mjs`）做讀寫檔。

```sh
# 1. 掃描全部原始檔：minute cache（本地、已忽略）+ dataset.json（檔案 SHA-256、缺口、遲到記錄）
NODE_OPTIONS=--max-old-space-size=3072 npm run research:scan -- \
  --data "$DATA_DIRECTORY" --cache research-results/minutes.v8

# 2. 預測核心：受保護持出期 + 逐筆 ledger（每個視野一個 worker thread，約 1 分鐘；--jobs N 限制並行數）
npm run research:forecast -- --from-cache research-results/minutes.v8

# 3. ledger 分析（L2 增量、按月穩定性、可靠度、成本情景回測）
npm run research:analyze

# 4. 由結果生成 REPORT.md；真實盤口例子（UI 用）
npm run research:report
npm run build:research && node research/export-example.mjs --data "$DATA_DIRECTORY/20260929.json"
```

結果檔：`forecast.json`（`formatVersion: 2`）、`analysis.json`、`dataset.json`；
`research-results/ledger/<視野>.csv` 為持出期逐筆預測（約 25 MB，本地生成，已忽略）。
Cache 只是本地 Node/V8 重跑中間產物，不是可攜式格式。
重跑後須重新 build，介面才會更新隨 app 建置的預設結果。
首次使用或重現 provenance 時應重掃原始檔，而非信任未驗證的 cache。

預測視野為 **5m、10m、15m、30m、1h、4h、24h、7d**。
訓練／測試按時間切割；所有標準化、平市門檻及模型參數只用訓練資料，
最後 15% 時間為未觸碰持出期，purge 掉跨入持出期的訓練標籤。

`forecast.json` 結構：

- `dataset`: 時間、記錄／分鐘數、稽核範圍、遲到／重複資料及來源 manifest。
- `protocol`: 持出期、分類、模型、不確定性與 ledger 說明。
- `horizons[]`: `holdout`、`development`、`holdoutVariants.prior/price/lob/combined`、`holdoutUncertainty`。
- 類別順序為 **Down / Flat / Up**；Brier 為三類平方誤差和的平均，範圍 0–2。
- 缺值／沒有某類別的 balanced accuracy 顯示 `—`，不是零。

## 結構

- `src/figgie/model.cljs`：純 L2／Bayes／sweep／條件期望數學。
- `src/figgie/core.cljs`：載入 forecast.json、啟動介面及注入 scoped CSS。
- `src/figgie/app.cljs`：su 互動介面及實測報告呈現。
- `src/figgie/report.cljs`：本地 JSON 檔案讀取、格式驗證及錯誤處理。
- `src/style.css`：scoped CSS。
- `research/`：零第三方依賴的 Node 串流處理、特徵、模型、評估及測試。
- `research-results/`：持久研究結果與一個真實盤口例子。
- `tests/`：編譯真正 ClojureScript 的數學測試、上載測試及瀏覽器測試。

本環境沒有 Calva REPL session；使用實際 Kiso compiler 及 production-browser
測試驗證，沒有另外複製一份 JavaScript 模型代替 ClojureScript。
瀏覽器端啟動、互動、報告讀取全部採用 ClojureScript，沒有自訂 JavaScript
入口或全域橋接；Node 研究工具、測試及 Vite 設定保留 JavaScript。
現有 Kiso 版本會忽略字串 `:require`，因此入口只用一個 `js*` 區塊作
CSS／JSON 靜態資產 import；應用邏輯仍全部在 ClojureScript。
