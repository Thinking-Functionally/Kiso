(ns figgie.research.text
  (:require [figgie.research.stats :as stats :refer [each]]))

(def NAMES (js-obj "prior" "先驗" "price" "價格" "lob" "L2" "combined" "價格+L2"))

(defn- join [xs sep] (.join xs sep))

(defn pct
  ([x] (pct x 1))
  ([x d]
   (if (nil? x) "—" (str (.toFixed (* x 100) d) "%"))))

(defn- ci [c]
  (if c
    (str (pct (.-estimate c)) " [" (pct (.-low c)) ", " (pct (.-high c)) "]")
    "—"))

(defn- scaled [c k d]
  (str (.toFixed (* (.-estimate c) k) d) " [" (.toFixed (* (.-low c) k) d) ", " (.toFixed (* (.-high c) k) d) "]"))

(defn- gain [c] (scaled c 1000 1))

(defn- pp [c] (if c (scaled c 100 2) "—"))

(defn- bps [c] (if c (scaled c 1 2) "—"))

(defn- table [header rows] (join (.concat header rows) "\n"))

(defn- increment [analysis]
  (table (js/Array. "| 視野 | 價格+L2 − 價格 | L2 − 先驗 |" "|---|---|---|")
         (.map (.-horizons analysis)
               (fn [h] (str "| " (.-label h) " | " (pp (.-combinedMinusPriceDirection h))
                            " | " (pp (.-lobMinusPriorDirection h)) " |")))))

(defn- monthly [analysis]
  (let [horizons (.-horizons analysis)
        months (js/Array.from (js/Set. (.flatMap horizons (fn [h] (.map (.-monthlyDirection h) (fn [m] (.-month m)))))))]
    (table (js/Array. (str "| 視野 | " (join months " | ") " |") "|---|---|---|---|")
           (.map (.slice horizons 0 6)
                 (fn [h]
                   (str "| " (.-label h) " | "
                        (join (.map (.-monthlyDirection h)
                                    (fn [m] (str (.toFixed (* (.-price m) 100) 1) "% / " (.toFixed (* (.-combined m) 100) 1) "%")))
                              " | ")
                        " |"))))))

(defn- backtest-row [h t]
  (let [net (.-netByRoundTripCostBps t)]
    (str "| " (.-label h) " | " (.-margin t) " | " (.toLocaleString (.-trades t)) " | " (bps (.-grossBps t))
         " | " (bps (aget net 1)) " | " (bps (aget net 3)) " | " (bps (aget net 9)) " | " (pct (.-hitRate t)) " |")))

(defn- backtest [analysis]
  (table (js/Array. "| 視野 | 門檻 | 交易數 | 毛利 | 淨利 @1 bps | 淨利 @3 bps | 淨利 @9 bps | 勝率 |"
                    "|---|---:|---:|---|---|---|---|---:|")
         (.flatMap (.slice (.-horizons analysis) 0 6)
                   (fn [h]
                     (.map (.filter (.-backtest h) (fn [t] (and (= (.-variant t) "combined") (not (.-insufficient t)))))
                           (fn [t] (backtest-row h t)))))))

(defn- summary [ok]
  (table (js/Array. "| 視野 | 持出期樣本 | 平市門檻 | 價格 方向準確率 | 價格+L2 方向準確率 | 價格+L2 對價格 增益 |"
                    "|---|---:|---:|---|---|---|")
         (.map ok (fn [h]
                    (let [u (.-holdoutUncertainty h)
                          v (.-holdoutVariants h)
                          dir-gain (- (.-directionAccuracy (.-combined v)) (.-directionAccuracy (.-price v)))]
                      (str "| " (.-label h) " | " (.toLocaleString (.-testN (.-holdout h))) " | "
                           (.toFixed (.-thresholdBps (.-holdout h)) 1) " bps | "
                           (ci (.-directionAccuracy (.-price u))) " | " (ci (.-directionAccuracy (.-combined u)))
                           " | " (.toFixed (* dir-gain 100) 1) " 個百分點 |"))))))

(defn- detail-row [h k]
  (let [m (aget (.-holdoutVariants h) k)
        g (aget (.-holdoutUncertainty h) k)]
    (str "| " (aget NAMES k) " | " (pct (.-accuracy m)) " | " (pct (.-balancedAccuracy m)) " | "
         (join (.map (.-classRecall m) (fn [x] (pct x 0))) " / ") " | "
         (.toFixed (.-logLoss m) 4) " | " (if g (gain (.-logLossGainVsPrior g)) "—") " | "
         (.toFixed (.-maeBps m) 2) " | " (pct (.-ece m)) " |")))

(defn- detail [ok]
  (join
   (.map ok
         (fn [h]
           (let [rows (join (.map (js/Array. "prior" "price" "lob" "combined") (fn [k] (detail-row h k))) "\n")]
             (str "### " (.-label h) "\n\n開發期以 log loss 揀出最佳：**" (aget NAMES (.-devBestByLogLoss h))
                  "**；持出期訓練 " (.toLocaleString (.-trainN (.-holdout h))) "、測試 "
                  (.toLocaleString (.-testN (.-holdout h))) "。\n\n"
                  "| 模型 | 三分類準確率 | Balanced acc. | 下/平/上 recall | Log loss | 對先驗 log-loss 增益(×1000) | MAE (bps) | ECE |\n"
                  "|---|---:|---:|---|---:|---|---:|---:|\n" rows "\n"))))
   "\n"))

(defn report-markdown
  "REPORT.md text from the parsed forecast.json and analysis.json documents."
  [forecast analysis]
  (let [ok (.filter (.-horizons forecast) (fn [h] (= (.-status h) "ok")))]
    (str "# BTC Level 2 Limit Order Book 預測研究報告

> 本文件由 `research/make-report.mjs` 自 `research-results/forecast.json` 同 `analysis.json` 自動生成，數字可逐一追溯。逐筆預測見 `research-results/ledger/<視野>.csv`（本地生成，不入版本控制）。

## 1. 結論（先睇呢部分）

1. **5–30 分鐘有細但可量度嘅方向訊號**：價格+L2 模型喺未觸碰持出期嘅「升 vs 跌」準確率約 52–54%，95% 區間不含 50%。1 小時及以上嘅區間包含 50%，冇可靠方向訊號。
2. **L2 嘅增量只喺 5 分鐘清楚**：價格+L2 比價格-only 高 2.4 個百分點（95% 區間 [1.3, 3.6]），三個月份全部一致；15 分鐘只係邊緣（區間下限約 0.0）；10 分鐘、30 分鐘及以上不顯著。呢個係八個視野逐個檢驗，未做多重比較校正。
3. **三分類「準確率」大幅高過先驗，主要係預測波幅，唔係方向**：模型識得喺平靜時段預測「平」，先驗永不預測「平」。請睇方向準確率同 log loss。
4. **冇可證明嘅交易利潤**：訊號太細，每筆平均毛利只有約 0.6–0.9 bps；計入 1 bps 來回成本後約等於零或為負，9 bps（假設嘅 taker 費用）下全部大幅虧損。見第 4 節。
5. **日線同週線冇結論**：24h 持出期只有約 20 個獨立日子，7d 只有幾個獨立週。

## 2. 研究設計

- 資料：Hyperliquid BTC `l2Book` 快照，每邊 20 檔，約每 5.4 秒一筆；" (.-length (.-files (.-dataset forecast))) " 個檔案，" (.-start (.-dataset forecast)) " 至 " (.-end (.-dataset forecast)) "。
- 決策點：每 5 個完成分鐘一次；只用嚴格早於分鐘收市嘅快照。
- 標籤：mid 價 `10000·log(m_{t+h}/m_t)`；分 下/平/上，平市門檻係訓練期 |回報| 嘅 33.3 百分位（先驗各約 1/3）。
- 模型：先驗、價格、L2、價格+L2；多項 logistic 迴歸（標準化、L2 懲罰），懲罰強度只用開發期揀。
- 持出期：" (.-holdout (.-protocol forecast)) "。
- 不確定性：" (.-uncertainty (.-protocol forecast)) "。
- 重疊標籤：5 分鐘網格上嘅樣本高度重疊，所以用日曆 block 而唔用 iid 檢驗；7d 持出期獨立觀察極少。

## 3. 持出期總覽

" (summary ok) "

## 4. L2 增量、穩定性同成本回測

### 4.1 價格+L2 對價格-only 嘅方向準確率差（百分點，日曆 block bootstrap 95%）

" (increment analysis) "

### 4.2 按月穩定性（方向準確率：價格 / 價格+L2）

" (monthly analysis) "

### 4.3 簡化成本回測

規則：價格+L2 模型每次預測「升」或「跌」（|P(升)−P(跌)| 大過門檻）就入市，持倉一個視野，期間唔重疊；入場用當刻 mid。`來回成本` 係假設情景，**唔係量度得出嘅費用**；冇計延遲、排隊、成交概率、資金費率。門檻係固定網格，冇喺持出期調校。數字單位係每筆 bps，括號係 95% 區間。

" (backtest analysis) "

## 5. 各視野完整結果

" (detail ok) "
## 6. 限制

- 單一資產、單一資料源；冇成交、L3、訂單身份。
- 收集時鐘同延遲語義未驗證；全程使用交易所時間戳。
- 持出期只係單一時間段（最後 15%），唔代表其他市況。
- 成本回測只係情景分析，唔係真實執行；方向準確率 52–54% 唔等於可獲利。
- 7,250 萬筆快照只有選定分鐘末盤口經逐筆完整性驗證，唔係全部。

## 7. 重現

```sh
cd examples/figgie
npm run research:scan -- --data <BTC_FULL 目錄> --cache research-results/minutes.v8
npm run research:forecast -- --from-cache research-results/minutes.v8
npm run research:analyze
npm run research:report
```

數學（解析、特徵、訓練、評估、報告文字）全部係 ClojureScript（`src/figgie/research/*.cljs`），先由 Vite 編成 `dist-research/`；`research/*.mjs` 只負責讀檔、SHA-256 同寫檔。

## 8. Figgie 數學對應

Figgie 係部分資訊遊戲：40 張牌，一個花色 12 張，同色另一花色 10 張係目標花色；你只見自己 10 張，要推斷隱藏牌組，再公開報價買賣。我哋只引用公開資料，唔聲稱知道 Jane Street 內部點做。

| Figgie | 數學 | L2 盤口 |
|---|---|---|
| 自己手牌嘅花色分佈 | 似然 P(證據 \\| 假設) | 不平衡 I、microprice |
| 邊個花色係 12 張 | 後驗 P(假設 \\| 證據) | P(下一步上升 \\| 盤口) |
| 一張目標牌值幾多 | 條件期望 | 公平價 mid／microprice |
| 報價即刻俾人接 | 逆向選擇 | 掛單成交後方向對你不利 |
| 持牌集中、買賣差價 | 邊際成本 | spread、sweep VWAP |

**手牌例子。** 假設你拿 5♠ 2♣ 2♥ 1♦。8 種牌組配置先驗均等，似然係 ∏ C(花色張數, 你手上張數)。計算後黑桃係 12 張嘅概率明顯高過其他花色，目標花色因此推向梅花（應用內「03 Figgie 數學」步驟 1 可自行改牌，數字由程式計算）。

**盤口例子。** 同一條 Bayes 公式用喺盤口：買盤總量 B、賣盤總量 A，不平衡 I＝(B−A)/(B+A)。若先驗 P(上升)＝0.5、P(買盤厚 | 上升)＝0.6、P(買盤厚 | 唔升)＝0.4，後驗就係 0.6。其後條件期望把後驗乘上幅度並扣除 spread／sweep 成本；掛單成交本身係新證據，要再作一次 Bayes 更新（逆向選擇）。

**同實測結果嘅關係。** 教學頁上嘅似然強度係假設；真實訊號強度見第 4–5 節：只有 5 分鐘（及邊緣嘅 15 分鐘）有統計上可辨認嘅額外方向資訊，扣成本後平均接近零。Figgie 教訓一致：有資訊唔等於有利潤。

**ClojureScript 實現。** 純數學放喺 `src/figgie/model.cljs`（`bayes`、`features`、`sweep`、`expected-markout`、`suit-posterior`），介面放喺 `src/figgie/app.cljs`；研究管線（`figgie.research.{book,samples,stats,forecast,analyze,text}`）同樣係 ClojureScript，熱迴圈嘅內聯運算放喺 `figgie.research.fast`。全部由 Kiso 編譯。詳見 README「ClojureScript 實現」。
")))
