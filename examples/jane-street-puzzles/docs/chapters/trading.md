# 由謎題數學行到交易：五個可以驗算嘅玩具模型

呢章係獨立教育層，唔係任何月份謎題嘅官方答案，更加唔係 Jane Street 嘅專有策略、招聘內幕或者投資建議。**模型有正期望，唔等於實盤會賺；所有例子都冇盈利保證。** 我哋借謎題入面嘅期望值、貝葉斯條件機率、動態規劃、有限搜尋同圖論，學識講清楚假設、計成本同推翻錯誤直覺。

實作全部喺 `src/puzzles/trading.cljs`，只依賴 `puzzles.math`；JavaScript 只用作 Node 測試／編譯入口，唔承載交易模型。呢度用編譯後 Node 驗證，唔需要連接 REPL。以下 `clojure` 區塊係實際 ClojureScript API，可以放入同一編譯環境執行；唔係未實作嘅偽代碼。章節可以由父層教學組裝器收入根目錄 `TUTORIALS.md`。

## 0. 先講清楚輸入同單位

所有模型用有限 JavaScript Number，唔係精確有理數；所以 `-0.05` 可能顯示成 `-0.049999999999999906`。比較結果要用容差，唔好以為每一位小數都有經濟意義。輸入唔會被偷偷截斷、正規化或者改成合法值：非法機率、負成本、NaN、Infinity、錯誤維度等會拋錯。所有 config map 欄位都必須提供，冇隱藏預設。

每個模型分開定單位：

* 期望盈虧同成交選擇：每單位資產、同一報價貨幣。
* 庫存：整數單位；每期最多一張一單位嘅買單或者賣單。
* 組合：一期簡單回報，權重佔總財富比例，協方差係同期回報嘅協方差。
* 外匯：`rates[i][j]` 係一單位貨幣 i 可以換幾多貨幣 j；費率係每條邊嘅比例，唔係固定金額。

## 1. 勝率高過一半，都可以輸錢

`expected-profit [p gain loss cost]` 計

\[
E[\Pi]=pG-(1-p)L-C.
\]

假設只有贏／輸兩個互斥結果，贏賺 \(G\)，輸蝕 \(L\)，每次嘗試都付 \(C\)。\(p\in[0,1]\)，其餘三個數要有限而且非負。成本唔係只喺贏嗰陣收，亦唔會再自動乘成交率。

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(trading/expected-profit 0.55 1 1 0.15)
;; 約 -0.05
(trading/expected-profit 0.575 1 1 0.15)
;; 約 0：打和
(trading/expected-profit 0.55 1 1 0.25)
;; 約 -0.15：成本增加 0.10，期望同步減少 0.10
```

逐步算：\(0.55-0.45=0.10\)，再扣 \(0.15\)，結果係 \(-0.05\)。當 \(G+L>0\)，打和勝率係
\[
p_{\rm break-even}=\frac{L+C}{G+L}=0.575.
\]
如果右邊大過一，代表呢組成本下任何勝率都唔夠。若 \(G=L=0\)，就唔可以除零，期望直接係 \(-C\)。

謎題教我哋「計結果加權平均」；交易提醒我哋「先列齊結果同成本」。真實 \(C\) 可能包含佣金、買賣差價、滑點同融資費，但要用一致口徑，唔好先用 bid/ask 計盈虧，再重複扣同一份 spread。呢個模型冇模擬可變成交量或者路徑風險。

## 2. 成交本身係訊息：逆向選擇

以買入掛單為例，`condition-on-fill [hypotheses bid fee]` 接受一個非空向量。每個假設有 `:prior`、`:fill-likelihood` 同 `:future-mid`。假設要互斥而且完備；先驗總和要喺 \(10^{-12}\) 誤差內等於一。`bid` 可以係任何有限數，`fee` 係非負每單位成本。

令 \(H_i\) 係假設，\(F\) 係成交：
\[
Z=P(F)=\sum_i \pi_i\ell_i,\qquad
P(H_i\mid F)=\frac{\pi_i\ell_i}{Z}.
\]
\[
E[M]=\sum_i\pi_i m_i,\quad
E[M\mid F]=\sum_iP(H_i\mid F)m_i,\quad
e_F=E[M\mid F]-b-f.
\]

`Z=0` 時條件分佈冇定義，程式一定拒絕，唔會除零或者退返先驗。

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(def hypotheses
  [{:prior 0.5 :fill-likelihood 0.2 :future-mid 101}
   {:prior 0.5 :fill-likelihood 0.8 :future-mid 99}])
(trading/condition-on-fill hypotheses 99.5 0.1)
;; :fill-probability 0.5
;; :hypotheses 入面嘅 :posterior 分別係 0.2、0.8
;; :prior-mid 100，:conditional-mid 99.4
;; :unconditional-edge 0.4，:conditional-edge 約 -0.2
;; :adverse-selection 約 0.6
```

中間數係 \(0.5(0.2)=0.1\)、\(0.5(0.8)=0.4\)，除以 \(0.5\) 得到 \(0.2,0.8\)。先驗睇落買喺 99.5 好抵；但成交通常發生喺未來中價較低嘅世界，所以成交後估值跌至 \(0.2(101)+0.8(99)=99.4\)。呢個就係買方嘅 adverse selection（逆向選擇）。

`:adverse-selection` 定義係 \(E[M]-E[M\mid F]\)，可以係負數，唔係硬性加一筆正罰款。`:unconditional-edge` 只係未條件化嘅對照估值，**唔係真實未條件化策略盈虧**；若未成交完全冇收益亦冇成本，呢個例子每次掛單嘅期望先係 \(P(F)e_F=0.5(-0.2)=-0.1\)。如撤單都收費或者未成交有機會成本，就要另外建模。

未來中價只係終點估值，唔代表你真係可以用嗰個價賣出；實際退出要付 ask/bid 差、費用同滑點。呢度係兩個假設嘅靜態推論，唔係知道未來嘅交易訊號。

## 3. 有限期庫存控制：Bellman，唔係「真正市場最優」

`inventory-policy [config]` 用時間剩餘 \(t\) 同庫存 \(q\) 做狀態。限制 \(0\le C\le8\)、\(0\le T\le20\)，兩者係安全整數；初始 \(q\) 亦要係整數而且 \(|q|\le C\)。因此最多只有 \(21\times17=357\) 個狀態。

每期選 `:hold`、`:buy` 或 `:sell`。買賣令成交庫存改變 \(\delta=+1,-1\)，持有係零。超出容量嘅行動根本唔加入候選；唔可以假設觸及上限之後照樣成交再截返入範圍。買賣用同一外生固定成交率 \(p\)，冇同時雙邊成交、排隊、價格狀態或者學習。

每次成交收入係 \(R=s-f-a\)：`:spread` 係**一邊成交相對中價賺嘅金額**，唔係完整 bid–ask spread；\(f\) 係每單位費用，\(a\) 係已假定嘅平均逆向選擇損失。每期按**期末**庫存扣 \(\eta q'^2\)，未成交分支都要扣。呢度冇重複建立價格過程，唔好再把同一筆 adverse loss 扣兩次。

終點強制清算嘅代理罰款：
\[
V_0(q)=-L|q|.
\]
\[
Q_t(q,\delta)=p[R-\eta(q+\delta)^2+V_{t-1}(q+\delta)]
+(1-p)[-\eta q^2+V_{t-1}(q)].
\]
\[
Q_t(q,\mathrm{hold})=-\eta q^2+V_{t-1}(q),\qquad
V_t(q)=\max_{\text{合法行動}}Q_t(q,\cdot).
\]

`L` 已代表終點每單位清算成本，唔再額外喺 \(t=0\) 扣一期持倉罰款。所有 \(s,f,a,\eta,L\) 都必須非負。持倉罰款係風險偏好嘅效用扣分，唔一定係真實現金支出。

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(def inventory-config
  {:capacity 1 :horizon 2 :inventory 0
   :fill-probability 0.5 :spread 0.3 :fee 0.05
   :adverse-loss 0.05 :inventory-penalty 0.02
   :terminal-penalty 0.4})
(trading/inventory-policy inventory-config)
;; :value 約 0.035，:action :buy，:states 9
;; :policy 係含 :time-left、:inventory、:action、:value 嘅向量
(trading/inventory-policy (assoc inventory-config :horizon 1))
;; :value 0，:action :hold
(trading/inventory-policy (assoc inventory-config :horizon 0 :inventory 1))
;; :value -0.4，:action :liquidate
```

驗算：\(R=0.20\)。剩一期、\(q=0\)，買入價值係 \(0.5(0.20-0.02-0.40)=-0.11\)，所以持有較好。剩一期、\(q=1\)，賣出價值係 \(0.5(0.20)+0.5(-0.02-0.40)=-0.11\)。剩兩期、\(q=0\)，先買係 \(0.5(0.20-0.02-0.11)+0.5(0)=0.035\)。

實作以局部 atom 快取 `[t q]`，每次呼叫建立新快取，最後列出所有時間／庫存狀態。等值時保留候選順序 `hold → buy → sell`，但浮點近似同數學等值可能有極微小差異；唔好把差一個 ulp 嘅行動解讀成經濟訊號。即使輸出 `:buy`，都只係**呢個有限、已知參數、對稱單邊成交模型**嘅最優行動，唔係真市場最優策略。終點罰款變大可以令最後一期由掛單改為持有；成本提高亦唔會提高同一狀態嘅最優價值。

## 4. 兩資產加現金：有限格點全域搜尋

`portfolio-allocation [config]` 唔用連續優化器，直接枚舉 \(w_1=i/n,w_2=j/n\)，其中 \(i,j\) 非負整數，\(i+j\le n\)，而 \(1\le n\le100\)。現金 \(c=(n-i-j)/n\)，冇做空、槓桿或者借錢；現金回報同方差設為零。兩隻資產各自受 `:caps` 限制。

\[
J(w)=w^\top\mu-\lambda w^\top\Sigma w
-\kappa\bigl(|w_1-w_1^{old}|+|w_2-w_2^{old}|\bigr).
\]

注意 turnover 定義係**兩隻風險資產權重改變嘅 L1 總和**，唔除二，亦唔再加現金變化。由全現金買入六成資產一、四成資產二，turnover 就係一。`:turnover-cost` 係每單位此 turnover 嘅線性成本；冇非線性衝擊、稅或者最低收費。舊權重各自喺 [0,1] 並且總和唔超過一，唔要求已符合新 caps。

兩維協方差
\[
\Sigma=\begin{pmatrix}x&y\\y&z\end{pmatrix}
\]
要對稱，而且 \(x,z\ge0,\ |y|\le\sqrt{x}\sqrt{z}\)，等價於正半定條件 \(xz-y^2\ge0\)。用平方根形式係避免直接計平方／乘積時 overflow 或 underflow。非對稱、負特徵值嘅輸入會拒絕，唔會靜靜地「修好」矩陣。零方差同奇異正半定矩陣都可以。浮點邊界附近仍然應該審慎；計算方差只把數值捨入造成嘅極小負數夾至零。

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(def portfolio-config
  {:steps 10 :returns [0.08 0.04]
   :covariance [[0.04 0.01] [0.01 0.01]]
   :caps [0.6 0.7] :previous [0 0]
   :lambda 1 :turnover-cost 0.01})
(trading/portfolio-allocation portfolio-config)
;; :weights [0.6 0.4]，:cash 0，:evaluated 50
;; :expected-return 0.064，:variance 0.0208
;; :turnover 1，:objective 0.0332
(trading/portfolio-allocation (assoc portfolio-config :turnover-cost 1))
;; :weights [0 0]，:cash 1，:objective 0
```

中間數：\(0.6(0.08)+0.4(0.04)=0.064\)；
\[
0.6^2(0.04)+2(0.6)(0.4)(0.01)+0.4^2(0.01)=0.0208.
\]
所以 \(J=0.064-0.0208-0.01=0.0332\)。有 caps 之後只有 50 個合法候選；全部檢查過，先可以叫「**呢個有限格點**嘅全域最優」。唔代表連續權重最優，亦唔代表估計嘅 \(\mu,\Sigma\) 係真值。等值時保留枚舉中第一個候選，冇額外偏好高回報或者低 turnover。

謎題嘅窮舉思路喺呢度好有用：先縮細問題至可以完全驗算，再考慮複雜方法。加密格點唔會修補錯誤回報估計；即使固定一組權重方差低，厚尾同相關性突變仍然可以造成大虧損。

## 5. 外匯圈：乘積大過一，點解同負環一樣？

`fx-cycles [rates fee]` 固定三個貨幣節點 0、1、2。輸入係 3×3 向量，每個 rate 有限而且大過零，對角線必須係一；全局每邊費率 \(0\le f<1\)。報價係**有方向**嘅，唔會自行補倒數。

\[
\widetilde r_{ij}=r_{ij}(1-f),\qquad
\ell_{ij}=-\log\widetilde r_{ij}.
\]
\[
\prod_{\text{cycle}}\widetilde r_{ij}>1
\Longleftrightarrow
\sum_{\text{cycle}}\ell_{ij}<0.
\]

呢個就係圖論負環檢測同匯率乘積嘅橋樑。大圖可以用 Bellman–Ford；三個點就冇必要複雜化：直接查三個兩邊圈同兩個有方向三邊圈：
`[0 1 0]`、`[0 2 0]`、`[1 2 1]`、`[0 1 2 0]`、`[0 2 1 0]`。旋轉起點唔重複計，反方向三角形則分開。任意更長閉合路徑都可以分拆成簡單圈，所以固定報價模型唔會因此漏掉負環。

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(def rates
  [[1 2 0.9]
   [0.5 1 0.6]
   [1 1.6666666666666667 1]])
(trading/fx-cycles rates 0)
;; :has-arbitrage true
;; [0 1 2 0] 嘅 :product = 1.2，:log-weight 約 -0.18232156
(trading/fx-cycles rates 0.1)
;; :has-arbitrage false，:arbitrage-cycles []
;; 同一三角形 :product = 1.2 * 0.9^3 = 0.8748
```

回傳 `:cycles` 列齊五個圈，各自有 `:path`、`:effective-rates`、`:product`、`:log-weight` 同 `:arbitrage?`；`:arbitrage-cycles` 只保留超過容差嘅圈。為免浮點雜訊，必須同時滿足 product > \(1+10^{-12}\) 同 log-weight < \(-10^{-12}\)。極細真實差額可能唔會被標記；呢個係數值警戒線，唔係交易安全邊際。有效單邊匯率 underflow 至零，或者輸出乘積溢出成非有限值時，程式拒絕運算，唔會報一個無限盈利。

**呢個只係一致性檢查，唔係可執行保證。** 真市場要用可成交方向嘅 bid/ask，而唔係同一張中價表；三條腿未必同步，會有延遲、滑點、深度上限、部分成交、最小單位、撤單失敗同對手方風險。第一條腿成交之後其他報價消失，就留下裸露匯率風險。費率增加到 10% 係示範用，唔係現實費率預測。

## 6. 故意試錯：唔好畀非法數據扮成答案

以下每個區塊都係獨立嘅預期拋錯個案；教學測試會逐塊執行，唔會因為第一個錯就跳過後面：

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(trading/expected-profit 1.1 1 1 0)
;; 拒絕：機率超出 [0,1]
```

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(trading/condition-on-fill
  [{:prior 1 :fill-likelihood 0 :future-mid 100}] 99 0)
;; 拒絕：成交 evidence 為零
```

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(trading/inventory-policy
  {:capacity 1 :horizon 1 :inventory 2
   :fill-probability 0.5 :spread 0.3 :fee 0
   :adverse-loss 0 :inventory-penalty 0 :terminal-penalty 0})
;; 拒絕：起始庫存超出容量
```

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(trading/portfolio-allocation
  {:steps 10 :returns [0.1 0.1] :caps [1 1] :previous [0 0]
   :covariance [[1 2] [2 1]] :lambda 1 :turnover-cost 0})
;; 拒絕：矩陣唔係正半定
```

```clojure
(ns puzzles.trading-example
  (:require [puzzles.trading :as trading]))
(trading/fx-cycles [[1 1 1] [1 1 1] [1 1 1]] 1)
;; 拒絕：100% 費率會令 log 有效匯率冇定義
```

完整 Node 測試亦會試先驗總和錯誤、空假設、負費用、NaN／Infinity、錯誤維度、超出庫存模型計算上限、非對稱矩陣、極細非正半定矩陣、無成交同零容量。呢啲檢查唔保證經濟假設正確，只係確保計緊你明確輸入嘅模型。

## 7. 由「算得啱」到「研究可信」仲差幾步

1. **Look-ahead bias（偷睇未來）**：未來中價喺條件模型係用嚟定義假設，唔可以喺回測下單時當已知。訊號、財報發佈時間、收市資料同撮合時間要用當時真正可得嘅版本。
2. **Survivorship bias（生存者偏差）**：只用今日仲存在嘅股票或者交易所，會刪走退市、破產、停止報價嗰啲最差結果。回測宇宙要按歷史時點重建。
3. **Selection bias（選擇偏差）**：只睇成交樣本、只報賺錢月份、試一萬組參數後只展示最好嗰組，都會製造假象。上面 \(P(H\mid F)\neq P(H)\) 已經係最細版示範。
4. **Backtesting 同 out-of-sample**：按時間切訓練／驗證／未觸碰測試集，先用訓練估先驗、成交率、回報同協方差；參數選好先凍結，再測樣本外。滾動／walk-forward 檢驗要重新估計，唔好隨機打散有時間依賴嘅數據。相互重疊嘅回報標籤要避免跨分割洩漏。
5. **交易成本同容量**：分開記佣金、spread、滑點、借貨／融資、衝擊同換倉；用保守情境加壓。紙面現金權重唔代表可以即時無限量換匯。成交假設同未成交機會成本要一齊報告。
6. **Tail risk（尾部風險）**：期望同方差睇唔晒厚尾、跳空、破產、流動性枯竭、集中度同保證金追繳。要睇損失分佈、最大回撤、壓力情境；有限樣本冇見過嘅危機唔等於唔會發生。
7. **Regime shifts（市況轉變）**：成交率、逆向選擇同相關性可以同時變；舊資料嘅最優政策可能完全失效。固定參數嘅 Bellman 最優性只對固定玩具世界成立。

呢層刻意冇加隨機模擬，避免用一條好睇嘅路徑取代證明。測試係：期望公式同成本敏感度；後驗正規化同逆向選擇；所有小型 Bellman 狀態對獨立窮舉遞迴；容量同終點清算；組合對獨立有限格點枚舉；匯率圈乘積／對數等價同費用消除機會。佢哋驗證實作，**唔係驗證任何實盤賺錢主張**。

## 8. 執行同驗證

喺 `examples/jane-street-puzzles` 執行現有工具，唔需要安裝新依賴：

```sh
npm run build
node --test test/trading.test.mjs
```

`trading/solve` 回傳 `{:status :solved :answer ...}`，其中 `:answer` 包含 `:expected-profit`、`:selection`、`:inventory`、`:portfolio` 同 `:fx` 五組已驗算例子；`info` 嘅 `:id` 係 `"trading"`。`:solved` 只表示教學算例求解完成，唔係任何投資策略獲認證。

## 9. 點樣將各類謎題嘅思考方式轉移到交易研究

轉移嘅係數學結構，唔係「解到謎題就有交易訊號」。可以沿以下對照閱讀各題實作：

| 謎題方法及代表 | 交易研究可以借用嘅結構 | 必須另外驗證嘅市場假設 |
|---|---|---|
| [Bracketology](src/puzzles/y2021m04.cljs)：逐層合併勝出分佈 | 用情境樹計條件期望，唔係只睇平均情境 | 條件分佈、相關性同分支概率有冇樣本外證據 |
| [Shut the Box](src/puzzles/y2025m11.cljs)：Bellman 決策 | 決定等候、執行、減倉嘅有限期控制；對應本章庫存模型 | 先知道乜、後知道乜；成交率會唔會隨報價同市況改變 |
| Hooks、[Almost Magic](src/puzzles/y2022m04.cljs)、Sudoku：有限約束求解 | 將倉位、資本、交易單位、集中度寫成可驗算限制 | 合法倉位唔等於低風險；漏咗流動性限制照樣會出事 |
| Knight Moves、[Die Agony](src/puzzles/y2022m12.cljs)：有狀態圖搜尋 | 資金／庫存轉移、執行先後及交易路徑；對應本章有向外匯圈 | 狀態要包含影響將來嘅資訊，唔可以只記目前價格 |
| [Robot Archery](src/puzzles/y2021m12.cljs)、[Robot Long Jump](src/puzzles/y2023m03.cljs)：連續機率與數值方程 | 對條件風險、閾值政策作積分、求根同參數敏感度分析 | 模型近似誤差同輸入估計誤差要分開報；數值收斂唔代表經濟模型正確 |
| [Single Cross](src/puzzles/y2020m02.cljs)、幾何及鏡像題：對稱與不變量 | 對稱性檢查、單位檢查、守恆約束及資料處理測試 | 市場嘅買賣方向、費用及流動性未必對稱，唔可以硬套 |
| [Study and Ponder](src/puzzles/y2020m08.cljs)、字典與抽字題：資料篩選 | 固定資料版本、保留抽取步驟、分清程式輸出同人工解讀 | 今日成分股名單唔可以當歷史交易宇宙；人工挑選答案會造成選擇偏差 |

### 最易犯嘅錯：將「將來知道嘅最佳選擇」當成而家可以做嘅政策

假設兩個等可能情境，交易回報分別係 \(-1,3\)，唔交易則都係零。
而家未知道情境，合法決策係
\[
\max_a E[\Pi(a)]=\max\{(-1+3)/2,0\}=1.
\]
如果回測事後只保留賺錢嗰次，計出嘅係
\[
E[\max_a\Pi(a)]=(\max\{-1,0\}+\max\{3,0\})/2=1.5.
\]
兩個數唔同，因為後者假設落單前已知道未來。一般有
\(\max_aE[\Pi(a)]\le E[\max_a\Pi(a)]\)，但右邊通常唔係可執行策略嘅價值。

```clojure
(ns puzzles.tutorial-nonanticipation)

(def choose-before (max (/ (+ -1 3) 2) 0))
(def choose-after (/ (+ (max -1 0) (max 3 0)) 2))
(def tutorial-checks
  {:legal-value (= choose-before 1)
   :hindsight-value (= choose-after 1.5)
   :look-ahead-gap (= (- choose-after choose-before) 0.5)})
```

Bellman 方程嘅狀態要係決策當刻真正可見嘅資訊；
觀察新資料之後先可以用更新咗嘅條件分佈作下一步決策。
做市嘅成交事件又會更新分佈，所以本章嘅逆向選擇例子同庫存控制唔係互不相干：
要擴展成更真實模型，就必須將呢種訊息更新加入狀態，而唔係直接將兩個玩具模型嘅數值相加。
