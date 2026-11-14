# 點樣用 Jane Street 式數學研究 Level 2 訂單簿（ClojureScript 版）

> 先講清楚：**Jane Street 內部點做我哋唔知**，呢份文件只用佢哋公開講過嘅思維（Figgie、做市、貝葉斯、期望值、逆向選擇）。
> 實驗結果以 [REPORT.md](./REPORT.md) 為準；呢份文件解釋「方法」同「喺 REPORT.md 邊度搵結果」。
>
> 程式分工：**ClojureScript** 負責全部數學：互動示範（`src/figgie/model.cljs`、`src/figgie/app.cljs`）同研究管線
> （`src/figgie/research/*.cljs`：解析盤口、特徵、訓練、評估、報告文字）。
> **Node.js**（`research/*.mjs`）只做 I/O：串流 7,250 萬筆快照、算 SHA-256、寫檔；數學由 Vite 編譯後嘅 `dist-research/` 提供。
> 下面嘅 ClojureScript 片段，除「已在項目內」標明者外，係用 Kiso 編譯後試跑過嘅教學版本，用嚟解釋同一條數學，唔係項目入面逐字存在嘅檔案。

---

## 1. 一句話：研究問題

> 盤口入面嘅資訊，值幾多錢？

Figgie 要你由「自己 10 張牌」推斷隱藏牌組；L2 研究係由「盤口 20 層買賣盤」推斷隱藏嘅「未來 5 分鐘至 7 日價格方向」。
兩者都係**部分資訊下嘅貝葉斯推斷**，之後要問：就算估啱，扣咗成本仲有冇錢賺？

| Figgie | 數學 | L2 盤口 | 項目入面邊度 |
|---|---|---|---|
| 自己手牌 | 似然 P(證據 \| 假設) | 不平衡 I、microprice | `figgie.model/features` |
| 邊個花色係 12 張 | 後驗 P(假設 \| 證據) | P(未來上升 \| 盤口) | `figgie.model/bayes`、`figgie.research.forecast/fit-softmax` |
| 一張牌值幾多 | 條件期望 | 公平價 mid／microprice | `figgie.model/expected-markout` |
| 報價即刻俾人接 | 逆向選擇 | 掛單成交後方向對你不利 | 03 分頁步驟 C |
| 持牌集中、買賣差價 | 邊際成本 | spread、sweep VWAP | `figgie.model/sweep`、`half-spread-bps` |

---

## 2. 資料：一張 L2 快照長乜樣

來源：`BTC_FULL` 目錄，Hyperliquid `l2Book`，每邊 20 檔，每檔 `{px, sz, n}`（價、量、單數），約每 5.4 秒一張；
**冇成交記錄、冇訂單身份**（所以唔係 L3）。REPORT.md 第 2 節有範圍同規模。

ClojureScript 入面，一個盤口就係一個 map。真實例子（只列頭兩檔）嚟自 `research-results/example-book.json` 嘅 20260929 第 1 行：

```clojure
(def book
  {:bids [{:price 83467.0 :size 0.38208 :orders 3}
          {:price 83463.0 :size 0.47925 :orders 1}] ; 由高到低，實際 20 檔
   :asks [,,,]})                                    ; 由低到高，實際 20 檔
```

研究管線入面，每個快照經 `figgie.research.book/book-point` 即時算成一個分鐘點，唔會保留成個 map；7,250 萬筆快照只留每分鐘最後一張嘅特徵（796,802 筆分鐘資料）。

`valid-book?` 會先檢查：價量為正、單數為整數、排序正確、買一低於賣一，否則返回 `{:error ...}` 而唔係亂計。

---

## 3. 步驟一：將盤口變成「證據」（特徵）

### 3.1 已在項目內：`figgie.model/features`（節錄，原版另有 20 檔單數不平衡）

```clojure
(defn features [book]
  (if (not (valid-book? book))
    {:error "需要正數價格／數量、整數訂單數、排序正確而未交叉的雙邊盤口。"}
    (let [bid (first (:bids book)) ask (first (:asks book))
          bid-depth (reduce + (map :size (:bids book)))
          ask-depth (reduce + (map :size (:asks book)))]
      {:mid (/ (+ (:price bid) (:price ask)) 2)
       :spread (- (:price ask) (:price bid))
       :imbalance (/ (- bid-depth ask-depth) (+ bid-depth ask-depth))
       :microprice (/ (+ (* (:price ask) (:size bid)) (* (:price bid) (:size ask)))
                      (+ (:size bid) (:size ask)))})))
```

- **不平衡** `I = (B − A)/(B + A)`：買盤多過賣盤就係正數。
- **microprice**：用「對方嗰邊嘅量」加權嘅公平價。買一量好大、賣一量好細，價格傾向向上，microprice 會高過 mid。
  試算：買一 100×3、賣一 101×1 → `(101·3 + 100·1)/4 = 100.75`，高過 mid 100.5。
- 真實 snapshot（03 分頁步驟 2）：B＝18.13 BTC、A＝146.20 BTC、I＝−0.7793、mid＝83467.5、microprice＝83467.04、spread＝1 美元。賣盤明顯較厚。

### 3.2 研究管線實際用嘅特徵

研究管線（`figgie.research.book` 同 `figgie.research.samples`）每個決策點計 **10 個 L2 特徵**（日線／週線加 rolling 版本共 12 個）：
imbalance 1／5／20 檔、microprice（bps）、spread（bps）、log 深度、20 檔單數不平衡、可見寬度（bps）、1h 同 4h rolling 平均不平衡。
另有 4 個純價格特徵作對照（日／週 6 個）。

**因果規則**：決策只用「嚴格早於分鐘收市」嘅快照；過期快照排除而唔係重排序。咁就冇偷睇未來。

---

## 4. 步驟二：定義要預測嘅嘢（標籤）

```clojure
(defn label-bps [mid-now mid-later]
  (* 10000 (js/Math.log (/ mid-later mid-now))))      ; 對數回報，單位 bps

(defn classify [threshold r]
  (cond (> r threshold) :up (< r (- threshold)) :down :else :flat))
```

- 視野：5m、10m、15m、30m、1h、4h、24h（每日）、7d（每週）。
- 「平」嘅門檻＝訓練期 |回報| 嘅 33.3 百分位（所以先驗約各 1/3）。持出期例子：5m 約 3.3 bps，7d 約 209 bps（REPORT.md 第 3 節表格）。
- **方向準確率**只計「升／跌」樣本，唔計「平」，因為「平」會令三分類準確率虛高：

```clojure
(defn direction-accuracy [rows]
  (let [moves (filter (fn [r] (not= (:truth r) :flat)) rows)
        hits  (filter (fn [r] (= (:pick r) (:truth r))) moves)]
    (/ (count hits) (count moves))))
```

---

## 5. 步驟三：貝葉斯更新（Jane Street 式思維核心）

**已在項目內：`figgie.model/bayes`**

```clojure
(defn bayes [prior likelihood-up likelihood-down]
  (let [up (* prior likelihood-up)
        down (* (- 1 prior) likelihood-down)
        evidence (+ up down)]
    {:up (/ up evidence) :down (/ down evidence) :evidence evidence}))
```

數學：`P(升 | E) = P(升)·P(E|升) / [P(升)·P(E|升) + P(跌)·P(E|跌)]`。

Figgie 同盤口用同一條式：

- Figgie：先驗＝8 種牌組配置各 1/8；似然＝∏ C(花色張數, 手上張數)；後驗＝邊個花色係 12 張（`suit-posterior`，03 分頁步驟 1）。
- 盤口（教學假設）：先驗 0.5；`P(E|升) = 0.5 + s·I/2`；I＝−0.7793、s＝0.5 時似然 0.3052，
  後驗 P(升 | 賣盤較厚) ＝ **30.52%**（03 分頁步驟 A）。**s 係教學假設，唔係訓練出嚟。**

### 研究入面點樣取代「假設 s」

真實管線唔假設 s，而係由歷史數據**學**出嚟：多項 logistic（softmax）回歸。

```clojure
(defn softmax [scores]
  (let [m (apply max scores)
        exps (map (fn [s] (js/Math.exp (- s m))) scores)
        total (reduce + exps)]
    (mapv (fn [e] (/ e total)) exps)))
```

每個類別嘅分數係特徵嘅線性組合，所以 **log-odds ＝ 先驗 log-odds ＋ Σ 權重×特徵**。
咁同貝葉斯更新係同一種結構：每個特徵加減一點證據。權重用過去數據擬合（標準化、L2 懲罰；懲罰強度只由開發期折數揀）。
實作在 `src/figgie/research/forecast.cljs` 嘅 `fit-softmax`，對應測試 `research/forecast.test.mjs`。

---

## 6. 步驟四：嚴格評分（點樣唔欺騙自己）

1. **時間切割**：訓練永遠喺測試之前；最後 15% 日曆時間係「持出期」，只評分一次。
2. **開發期折數**：3 個擴展折數，按標籤結束時間清洗（purge），只用嚟揀懲罰強度。
3. **先建立笨 baseline**：「先驗」模型只用歷史比例。任何模型要贏佢先算有資訊。
4. **概率評分**：log loss（對先驗嘅增益）同校準（ECE），唔止準確率：

```clojure
(defn log-loss [probs truth]
  (- (js/Math.log (get probs truth))))
;; 先驗：(log-loss {:up 0.4 :flat 0.3 :down 0.3} :up) => 0.9163
```

5. **不確定性**：重疊標籤唔係獨立樣本，所以用日曆 block bootstrap（區塊 ≥ max(1 日, 視野)、1000 次、固定種子），報告 95% 區間。
6. **逐筆記錄**：每次預測概率同實際結果寫入 `research-results/ledger/<視野>.csv`（本地生成，不入版本控制）。

---

## 7. 步驟五：條件期望同成本（Figgie 嘅「報價」）

方向機率高過 50% **唔等於** 賺錢。要算：

```clojure
(defn expected-markout [posterior move-bps mid vwap]
  (let [future-mid (* mid (+ 1 (/ (* (- (* 2 posterior) 1) move-bps) 10000)))]
    {:future-mid future-mid :bps (* 10000 (- (/ future-mid vwap) 1))}))
```

- `E[未來 mid] = mid·(1 + (2P−1)·幅度)`；markout ＝ E[未來 mid]／入場 VWAP − 1。
- 入場價用 `sweep`：吃掉賣盤多檔嘅加權平均價，超出可見 20 檔就報錯，唔外推。
- **逆向選擇**（步驟 C）：掛單成交本身係新證據。若「價格其實跌」時成交機率 q＝0.8，成交後 P(升) 由 30.52% 降至 9.89%，
  所以掛單賺到嘅半個 spread（約 0.06 bps）遠細過被逆向選擇嘅損失。q 係示範假設，snapshots 無法量度真實成交機率。

**注意**：以上全部係單一快照嘅教學計算；真實回測見下面第 8 節。

---

## 8. 喺 REPORT.md 邊度搵結果

| 你想知 | 去 REPORT.md | 重點數字 |
|---|---|---|
| 一句結論 | 第 1 節 | 5–30 分鐘有細訊號（52–54%）；1h 以上冇可靠方向；日／週冇結論 |
| 研究點設計、有冇偷睇未來 | 第 2 節 | 決策點、標籤、持出期、bootstrap |
| 持出期總表（八視野） | 第 3 節 | 5m：價格 52.0% → 價格+L2 **54.4%** [53.5, 55.3] |
| L2 到底加咗幾多價值 | 第 4.1 節 | 5m 增益 **+2.44** 個百分點 [1.26, 3.59]；15m 邊緣 +1.07 [0.01, 2.05]；其餘不顯著 |
| 係咪只係某一個月走運 | 第 4.2 節 | 5m 三個持出月份價格+L2 全部高過價格-only |
| 扣成本後有冇錢賺 | 第 4.3 節 | 毛利約 0.6–0.9 bps／筆；1 bps 成本約零或負；9 bps 全部大幅虧損 |
| 每個視野四個模型嘅完整指標 | 第 5 節 | 三分類準確率、log loss、校準、MAE、recall |
| 限制 | 第 6 節 | 單一資產、單一時期、成本係假設情景 |
| Figgie 對應 | 第 8 節 | 同本文件第 1 節表格 |

### 點樣讀第 5 節表格（以 5m 為例）

| 模型 | Log loss | 意思 |
|---|---:|---|
| 先驗 | 1.0986 | 純猜（ln 3），基準 |
| 價格 | 1.0415 | 只用價格特徵 |
| L2 | 1.1027 | 只用盤口，**比先驗差**（有雜訊） |
| 價格+L2 | **1.0380** | 兩者加埋最好 |

重點：三分類準確率由約 30% 升到約 45%，**大部分來自預測波幅（識得喺平靜時段猜「平」），唔係方向**。
方向方面，要睇第 3、4.1 節嘅方向準確率同區間。

---

## 9. 誠實嘅限制（唔好誇大）

- 訊號細：5 分鐘約 54%，增益 2.4 個百分點；扣成本後平均接近零。**未證明可獲利。**
- 成本係假設情景（0／1／3／9 bps 來回），冇延遲、排隊、成交概率模型。
- 快照 5 秒一張，冇成交同訂單身份，真正做市商用逐筆事件；我哋只係學習背後嘅**數學思維**，唔係複製佢哋。
- 八個視野逐個檢驗，未做多重比較校正；日線／週線持出期只有約 20 日／幾週，結論要保守。
- 單一資產、單一資料源、持出期只係最後 15% 時間。
- 教學頁嘅 s、q 係假設，唔好當成實測。

---

## 10. 自己試

```sh
cd examples/figgie
npm run dev                 # 開 http://127.0.0.1:5173/ ，撳「03 Figgie 數學」
npm test                    # model.cljs 嘅單元測試（用 Kiso 即時編譯）
npm run test:research       # 研究管線測試
npm run research:forecast -- --from-cache research-results/minutes.v8   # 重跑預測（8 個視野並行，約 1 分鐘，需本地快取）
npm run research:analyze && npm run research:report                      # 分析並重新生成 REPORT.md
```

建議次序：先玩 03 分頁步驟 1（改手牌）→ 步驟 2（讀盤口）→ A／B／C → 再讀 REPORT.md 第 1、3、4 節。
