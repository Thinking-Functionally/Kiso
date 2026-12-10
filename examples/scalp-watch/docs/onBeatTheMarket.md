# 打敗市場嘅方法

## 用 Kiso/ClojureScript 重讀 Thorp 與 Kassouf

> 本文以 Edward O. Thorp、Sheen T. Kassouf 一九六七年著作
> *Beat the Market: A Scientific Stock Market System* 為材料，用廣東話、
> 函數式抽象與可執行例子重建其核心思想。
>
> 呢係原創技術著作。它唔扮演或模仿任何在世作者，亦唔複製《On Lisp》
> 嘅文句；只採取清晰論證、反直覺抽象、由小例子通向一般原理、
> 將問題寫成語言等寫法。
>
> 原書制度、佣金、保證金、稅務、產品與報價屬歷史環境。作者所述收益係
> 特定時期之觀察，唔係今日投資保證。

---

# 序：打敗市場，首先要改寫問題

市場書最常問：

```text
呢隻股票會升，定會跌？
```

《Beat the Market》真正問：

```text
如果兩件證券由合約連接，
我可唔可以令普通股升跌都唔係最重要？
```

第二句狹窄得多，但正因狹窄，先可以計。

普通股方向牽涉公司、利率、競爭、消息、心理。權證到期價值則有邊界：

```text
W_T = max(S_T - K, 0)
```

一旦寫成函數，語言開始變得精確：

```clojure
(defn terminal-warrant [stock exercise ratio]
  (* ratio (max (- stock exercise) 0)))
```

這個函數迫你回答：

- `exercise` 是 raw terms 還是 adjusted exercise？
- `ratio` 已計 stock split 或 dividend？
- 這是 expiry value 還是今天 fair value？
- 輸入 quote 是否同時出現？

程式不能替你回答，但能揭穿你未回答。

原書講市場；呢本用 Kiso/ClojureScript 講同一套思想。不是因為程式能消除風險，而是程式令隱藏假設變成顯式資料。

---

# 目錄

1. 預測失敗的地方  
2. 權證：有限的未來  
3. 圖，其實是一套代數  
4. 短倉與時間  
5. Basic system：組合兩種危險  
6. Mix：比例如何成為 payoff  
7. 真實案例教到什麼  
8. 如何選擇 candidate  
9. 歷史證明做過什麼  
10. 權證價值：normal curve 與 volatility  
11. Reverse hedge：把低估權利掉轉  
12. 可以出什麼事  
13. Every convertible contains a latent warrant  
14. 帳戶力學、組合與未來  
15. 建立市場語言  

附錄：代數、ClojureScript 模型、風險、來源限制。

---

# 零、如果照本書，交易流程實際係點

先講最重要一句：

> 《Beat the Market》唔係教你見到訊號就買或賣股票。  
> 佢係教你先建立一個可計算嘅 stock/warrant 對沖倉位。

如果你讀完只知道「warrant may be overpriced」，仍然唔足夠落地。以下係作者想你最終做嘅完整 loop。

## 0.1 先決條件

需要同時存在：

1. 一隻普通股；
2. 同一公司嘅 warrant 或 convertible；
3. warrant/current terms；
4. quote 同 borrow availability；
5. broker 帳戶可 long stock、short warrant；
6. 到期 payoff 可以計；
7. 成本低於 apparent mispricing。

如果其中任何一項唔知，唔可以用「估吓」填空。

## 0.2 一個假設市場

以下全部係 synthetic 教學數字：

```clojure
(def candidate
  {:symbol "EDU"
   :stock {:bid 9.95 :ask 10.05 :last 10}
   :warrant {:bid 2.90 :ask 3.10 :last 3
             :borrow-available true
             :short-sale-allowed true}
   :terms {:cash-required 10
           :conversion-ratio 1
           :expiry-months 18}
   :normal {:expected-w-over-e 0.25}
   :account {:equity 10000
             :initial-margin-rate 0.7}})
```

先讀清楚方向：

- ordinary stock 現價約 10；
- warrant 現價約 3；
- 每張 warrant 加 10 元可換一股；
- warrant 尚有 18 months；
- 作者型模型認為 warrant 的 normal relation 較低。

呢個 **唔係「見股價低過 10 就買」**。你比較緊 warrant 與 stock 同合約。

## 0.3 Step 1：調整條款

如果 `q` 不是 1，先轉 adjusted unit：

```text
E = cash-required / q
adjusted W = traded warrant / q
```

```clojure
(defn adjusted-terms
  [{:keys [cash-required conversion-ratio]} warrant]
  {:exercise (/ cash-required conversion-ratio)
   :warrant (/ warrant conversion-ratio)})
```

Synthetic case：

```clojure
(adjusted-terms
  {:cash-required 10 :conversion-ratio 1}
  3)
;; => {:exercise 10, :warrant 3}
```

如果 q=2，warrant 6、cash 20，adjusted 後仍等於 E=10、W=3。

## 0.4 Step 2：計 normalized point

```clojure
(defn normalized-point [stock warrant exercise]
  {:s-over-e (/ stock exercise)
   :w-over-e (/ warrant exercise)})

(normalized-point 10 3 10)
;; => {:s-over-e 1, :w-over-e 0.3}
```

將今天 quote 放入圖：

```text
x = 1.00
y = 0.30
```

若同期限 normal curve 在 x=1 時大約 y=0.25，今日 point 高於 normal：

```text
candidate relative premium = 0.30 - 0.25 = 0.05 of E
```

以 E=10 計，簡化 deviation 約 0.50 per adjusted warrant。

只有當：

```text
relative premium > execution costs + uncertainty margin
```

先值得進一步研究。

## 0.5 Step 3：揀 mix

原書 basic system 嘅方向：

```text
買 common
短 warrant
```

假設我們暫時用 2:1：

- long 100 shares；
- short 200 adjusted warrants。

若 traded q=1，實際 short 200 張。若 q=2，200 adjusted warrants 只等於 short 100 traded warrants。

呢一步是很多人最易誤解嘅：

```text
mix 係 adjusted warrant quantity / stock shares
唔係用現金比例。
```

## 0.6 Step 4：入場之前計成組合

Entry quantities:

```clojure
(def position
  {:legs [{:kind :stock
           :quantity 100
           :entry-price 10}
          {:kind :warrant
           :quantity -200
           :entry-price 3
           :contract {:exercise 10 :ratio 1}}]})
```

Gross market legs：

```text
stock long value  = 100 × 10 = 1000
warrant short value = 200 × 3 = 600
```

但帳戶投入唔係 1600：

- stock long 可能部分 margin；
- warrant short 有 proceeds 做 collateral plus required margin；
- 1960s rate 及今日 rate 唔同。

所以必須向 broker model 問：

```text
初始 cash collateral = ?
可借數量 = ?
maintenance margin = ?
如果 warrant 升，借貸 collateral 要幾多？
```

唔可以將 short proceeds 當可自由使用。

## 0.7 Step 5：未交易先畫 payoff

到期時每張 warrant：

```clojure
(defn terminal-warrant [stock exercise ratio]
  (* ratio (max (- stock exercise) 0)))
```

整個 position：

```clojure
(defn leg-pnl
  [{:keys [kind quantity entry-price contract]} stock-exit]
  (let [exit (if (= kind :stock)
               stock-exit
               (terminal-warrant stock-exit
                                 (:exercise contract)
                                 (:ratio contract)))]
    (* quantity (- exit entry-price))))

(defn hedge-pnl [position stock-exit]
  (reduce + 0
          (map #(leg-pnl % stock-exit) (:legs position))))
```

For the synthetic 2:1 case:

```clojure
(mapv (fn [s] [s (hedge-pnl position s)])
      [0 2 4 6 8 10 15 20])
```

Expected gross shape:

```text
S=0  -> long stock -1000 + short warrant +600 = -400
S=4  -> -600 + 600 = 0
S=6  -> -400 + 600 = +200
S=10 -> 0 + 600 = +600
S=15 -> +500 - 400 = +100
```

At `S > 10`, extra stock gain is offset by warrant intrinsic growth because stock:+1 per share, warrant short:-2 per stock-price unit at 2:1. This particular 2:1 mix loses on very large upside.

這正係原書 trade-off：

- 1:1 mix 上升區 safer；
- 2:1 or 3:1 mix downward range 同 peak design 不同；
- mix cannot be “more is better.”

## 0.8 Step 6：比較三種選擇

唔好只睇 hedge。對同一 terminal path 比較：

```clojure
(defn three-ways [stock-entry warrant-entry stock-exit exercise mix]
  (let [warrant-exit (terminal-warrant stock-exit exercise 1)]
    {:long-only
     (- stock-exit stock-entry)

     :short-only
     (* mix (- warrant-entry warrant-exit))

     :hedged
     (+ (- stock-exit stock-entry)
        (* mix (- warrant-entry warrant-exit)))}))
```

這令你理解作者點解話單獨 long 同單獨 short 都 risky，但組合可以 reshape result。

## 0.9 Step 7：真實入場

按 historical structure，若所有 gate 通過：

1. 確認 underlying 與 warrant quotes 係同一時間；
2. 確認 warrant borrow/short allowed；
3. 下 short warrant order（原書年代亦受 up-tick rule）；
4. 買 common；
5. 兩邊 fill 後立即檢查 quantity/mix；
6. 記錄 partial fill；唔可以一邊成交就扮 fully hedged。

如果 long fills but warrant short fails，state 應係：

```clojure
{:state :unhedged
 :risk-action :reduce-or-cancel-long
 :completed-legs [:stock]
 :missing-legs [:warrant]}
```

成交不是一個 button。它是兩條 leg 的 state machine.

## 0.10 Step 8：持倉期間做咩

每日或交易時重算：

1. `S/E`；
2. `W/E`；
3. days to expiry；
4. current mix after fills/corporate actions；
5. borrow status；
6. mark-to-market margin；
7. quote spread；
8. actual vs modeled normal curve；
9. break-even distance；
10. close reason.

原書提到:

- stock/warrant 跌，可釋放 margin，有機會調 mix；
- stock 大升，若 position already profitable，可 close；
- warrant relation 回 normal，thesis 已收斂，可 close；
- warrant 逼近 expiry，short sale ban/borrow risk rises。

## 0.11 Step 9：點樣退出

退出唔只一個 target。

### A. Mispricing 收斂

Actual `W/E` 跌返 normal。你嘅 thesis 完成，cover warrant + sell stock。

### B. Payoff 已達風險 boundary

普通股向上或向下迫近 zero-profit line，先 take profit 或 rebalance。

### C. Borrow/exchange action

Borrow recall、short ban、squeeze、terms changed；execution gate 限制決定行動。

### D. Expiry

Cover warrant before delisting/expiry complexity；settlement contract 要確認。

Exit result:

```clojure
(defn exit-result [entry stock-exit warrant-exit]
  (let [stock-pnl (* (:stock-qty entry)
                     (- stock-exit (:stock-entry entry)))
        warrant-pnl (* -1 (:warrant-qty entry)
                       (- warrant-exit (:warrant-entry entry)))]
    {:stock-pnl stock-pnl
     :warrant-pnl warrant-pnl
     :net-pnl (+ stock-pnl warrant-pnl)}))
```

## 0.12 最短完整答案

你實際「點 trade」：

```text
1. 找 listed warrant/convertible 同 underlying
2. 驗 contract
3. adjust q
4. 計 S/E, W/E
5. 同 normal/relative model 比較
6. 確認 execution: borrow, spread, margin, ban
7. 決定 short warrant quantity / stock long quantity
8. 先畫 terminal payoff 同 breakeven
9. 建立兩邊 legs
10. 持倉重計 mix、margin、borrow、normal relation
11. mispricing 收斂、風險 boundary 或 execution issue 時 close/rebalance
12. 記錄 gross, costs, net, failed fills, assumptions
```

## 0.13 今日應唔應照做

唔應未經專業、法律、broker、稅務、借券與 live-market review 就將本章變成交指示。

今日可做：

1. 用 synthetic data；
2. 用 historical dataset；
3. paper backtest；
4. include current fees/borrow/quotes；
5. observe shadow；
6. only then discuss real-world implementation with licensed professionals.

原書的可學之處不是一個永恆 trade ticket，而是一個 trade construction process。

---

# 一、預測失敗的地方

Kassouf 起初嘗試 advisory reports、charts、hot tips 與 fundamental value。每一樣都提供資料，卻沒有提供最大問題的答案：

> 如果市場不按我理解，交易何時停止？

Emerson Radio 跌，broker 問明日如何。之後它回升，Kassouf 小賺後離場，再見價格大升。呢個故事不是說技術或基本面永遠無用，而是說一個判斷即使方向正確，也未指定：

- 等待多久；
- 中途可虧多少；
- 市場何時同意；
- 若估值不收斂，何時放棄。

Fundamental value 好像一個 ideal algorithm；margin、liquidity、time horizon 好像 runtime limits。計法正確，不代表程式可運行至完成。

作者對 chartism 的批評亦應小心讀。遮住圖後半讓自稱讀圖者預測，結果近似隨機，並不證明所有圖表無價值。它證明視覺規律必須接受未見資料的測試。

真正轉折來自 Molybdenum：

- warrant 似乎昂貴；
- 單獨 short warrant，ordinary stock 可升到令短倉無限痛苦；
- 若同時 long common，兩邊可能抵消方向。

問題從 prediction 變成 transformation：

```text
舊問題：Molybdenum 會升幾多？
新問題：long stock + short warrant 對每個 terminal stock price 的 P&L 是什麼？
```

Kiso 中先將敘事變成 record：

```clojure
(ns beat-the-market.language)

(def narrative
  {:text "Molybdenum warrant 過貴"})

(def hypothesis
  {:kind :relative-value
   :observable [:stock :warrant]
   :contract {:exercise 28.83
              :ratio 1.0406}
   :legs [{:kind :stock :side :long}
          {:kind :warrant :side :short}]
   :horizon :expiry
   :costs [:commission :borrow :margin]
   :invalid-when [:terms-changed
                  :borrow-recalled
                  :short-ban]})
```

第一個 map 令人興奮；第二個可被測。

---

# 二、權證：有限的未來

權證持有人可在期限前支付 specified cash，換取 q 股普通股。

```clojure
(def sperry-like
  {:underlying "SPERRY"
   :warrant-price 10.375
   :cash-required 28
   :conversion-ratio 1.08
   :expiry "1967-09-15"})
```

## Adjusted units

一張 traded warrant 若換 q 股，相當 q 個 adjusted warrants。這不是說市場可交易分數，只是 normalization：

```text
adjusted W = traded W / q
adjusted E = cash required / q
```

```clojure
(defn adjusted-terms
  [{:keys [warrant-price cash-required conversion-ratio]}]
  {:warrant (/ warrant-price conversion-ratio)
   :exercise (/ cash-required conversion-ratio)})

(adjusted-terms sperry-like)
;; {:warrant 9.606..., :exercise 25.925...}
```

## Anti-dilution

Sperry 經歷 2%、2%、4% stock dividends，warrant ratio 隨 anti-dilution 調整：

```clojure
(defn apply-stock-dividend [ratio pct]
  (* ratio (+ 1 pct)))

(-> 1.0
    (apply-stock-dividend 0.02)
    (apply-stock-dividend 0.02)
    (apply-stock-dividend 0.04))
;; => 1.0816
```

實際合約可能 rounding；程式必須用 actual contractual ratio。

## 到期價值

```clojure
(defn intrinsic [stock exercise]
  (max (- stock exercise) 0))
```

如果 stock below exercise，right expires worthless。若 stock above exercise，minimum terminal value is difference.

Intrinsic 是 lower/payoff boundary，不是今日 fair value。今天 warrant 可包含：

- time
- volatility
- dividends
- dilution
- interest rate
- liquidity
- early exercise terms

## 兩條原則

以 adjusted units：

### W ≤ S

Warrant 不收普通股 dividend，且轉換還要付款，通常不應值多過 stock。

### W + E ≥ S

否則可以購買 warrant，加 E conversion，再以 S 賣出。

```clojure
(defn conversion-arbitrage
  [{:keys [stock warrant exercise]}]
  (- stock (+ warrant exercise)))
```

Positive gross spread 仍要扣 commission、settlement、timing。原書 Textron 案例正說明理論三分之八 profit 可被佣金吞掉。

## Normalization

```clojure
(defn normalized-point
  [{:keys [stock warrant cash ratio]}]
  (let [{:keys [warrant exercise]}
        (adjusted-terms
          {:warrant-price warrant
           :cash-required cash
           :conversion-ratio ratio})]
    {:s-over-e (/ stock exercise)
     :w-over-e (/ warrant exercise)}))
```

`S/E` 與 `W/E` 把不同 exercise scales 放在同一 plane。

---

# 三、圖，其實是一套代數

作者的 warrant-stock diagram 用橫軸 S、縱軸 W。每一日期是一點 `(S,W)`。

圖的力量不在於畫得漂亮，而在於能畫 zero-profit lines。

設：

- one share long
- one adjusted warrant short
- entry stock 6
- entry warrant 3
- exercise 10

Terminal:

```text
P(S) = (S-6) + [3-max(S-10,0)]
```

若 S ≤ 10：

```text
P=S-3
```

若 S > 10：

```text
P=7
```

```clojure
(defn one-one-pnl [terminal-stock]
  (+ (- terminal-stock 6)
     (- 3 (intrinsic terminal-stock 10))))

(mapv (fn [s] [s (one-one-pnl s)])
      [0 3 6 10 20 50])
;; => [[0 -3] [3 0] [6 3] [10 7] [20 7] [50 7]]
```

這是全書最小核心。

## Mix 變換圖的斜率

Let m adjusted warrants short per stock:

```text
P = (S-S0) - m(W-W0)
```

At break-even:

```text
W-W0 = (S-S0)/m
```

Zero-profit line slope 是 `1/m`。

- mix 3:1 → 在圖上走 right 3，up 1
- mix 2:1 → right 2，up 1

```clojure
(defn hedge-pnl
  [{:keys [stock-entry warrant-entry exercise ratio mix]}
   terminal-stock]
  (+ (- terminal-stock stock-entry)
     (* mix
        (- warrant-entry
           (terminal-warrant terminal-stock exercise ratio)))))
```

圖不是 decoration；它是 equation 的 user interface。

---

# 四、短倉與時間

Short selling：

1. borrow security；
2. sell；
3. buy later；
4. return.

```clojure
(defn position-pnl
  [{:keys [quantity entry]} exit]
  (* quantity (- exit entry)))

(position-pnl {:quantity -100 :entry 47} 30)
;; => 1700
```

Signed quantity 同時表示 direction and notional.

## Proceeds 不是 free cash

Short proceeds 通常留作 lender collateral。必須分：

```clojure
{:short-proceeds 4700
 :lender-collateral 4700
 :free-cash 0
 :posted-margin 2000}
```

短倉價格升，lender 要額外 collateral；價格跌，excess 可釋放。

```clojure
(defn mark-short [old-market new-market]
  {:new-collateral new-market
   :released (max (- old-market new-market) 0)
   :additional (max (- new-market old-market) 0)})
```

## Avalanche effect

權證下跌令 profit 與 margin release 同時增加，資金可加短。每再跌一元打中更大 position：

```clojure
(defn pyramid-step
  [{:keys [quantity price equity reinvest]} next-price]
  (let [pnl (* quantity (- price next-price))
        available (* reinvest pnl)
        added (if (pos? next-price)
                (int (/ available next-price))
                0)]
    {:quantity (+ quantity added)
     :price next-price
     :equity (+ equity pnl)
     :pnl pnl
     :added added
     :reinvest reinvest}))
```

反轉時，pyramid 放大虧損。Avalanche 是 feedback，不是免費 compounding.

## Terminal truth 與 path

Warrant expiry creates a hard terminal fact；but position may die first：

- margin call
- borrow recall
- short squeeze
- short-sale ban
- gap
- terms extension

這是原書最深刻的區分：

```text
理論到期 payoff
≠
可以生存至到期
```

---

# 五、Basic system：組合兩種危險

Basic system：

```text
long ordinary stock
short expensive expiring warrant
```

Long stock 並非宣稱公司必升；它是 short warrant 的 counterweight.

若 both rise:

- stock leg gains
- warrant short loses

若 both fall:

- stock leg loses
- warrant short gains

個別 leg 都危險；合組後對 direction 的敏感度減低。

```clojure
(defn leg-pnl
  [{:keys [kind quantity entry contract]} stock-exit]
  (let [exit (if (= kind :stock)
               stock-exit
               (terminal-warrant stock-exit
                                 (:exercise contract)
                                 (:ratio contract)))]
    (* quantity (- exit entry))))

(defn portfolio-pnl [legs stock-exit]
  (reduce + 0 (map #(leg-pnl % stock-exit) legs)))
```

## Hedge 不是少一個假設

它其實增加一個強假設：warrant 與 stock 的 relationship behaves as modelled.

失敗來源包括：

- warrant quote/stock quote not simultaneous
- normal curve wrong
- contract changed
- borrow not stable
- time value does not converge
- forced exit

Basic hedge 把 directional risk 換成 basis、liquidity、margin 與 model risk.

## Delta intuition

若 warrant current local sensitivity 是 `d`：

```text
portfolio delta ≈ n_stock - n_warrant × d
```

近似 neutral:

```clojure
(defn neutral-ratio [warrant-delta]
  (when (pos? warrant-delta)
    (/ 1.0 warrant-delta)))
```

Delta 0.33 → ratio about 3. Delta 0.5 → ratio 2. 原書沒有只講固定 3:1；圖與 specific curve determine mix.

---

# 六、Mix：比例如何成為 payoff

原書 mix = adjusted warrants short / common long.

三個 questions：

1. 到期後哪些 prices profitable？
2. 短期 point 若沿 normal curve，local P&L 怎樣？
3. 倉位能否活過 path？

Mix 最適解可以同三個答案不同。

```clojure
(defn evaluate-mix [position prices]
  (let [curve (mapv (fn [s]
                      {:stock s
                       :pnl (hedge-pnl position s)})
                    prices)
        pnl (map :pnl curve)]
    {:mix (:mix position)
     :curve curve
     :minimum (apply min pnl)
     :maximum (apply max pnl)
     :positive-points (count (filter pos? pnl))}))
```

## Pacific Petroleums intuition

原書 normalized point 約 `S/E=0.622`、`W/E=0.263`，用 3:1 同 2:1 zero-profit lines 對照 20.8-month normal curve。後來 2.2:1 position 的 downside/upside break-even 與 exercise附近 peak 被畫成 profit profile.

High mix:

- 更多 short time-value exposure
- downside sometimes protected more
- upside cap narrower

Low mix:

- 更偏 stock long
- upside protection wider
- short premium capture less

No single number is “right” without curve, entry, horizon, borrow and risk attitude.

---

# 七、真實案例教到什麼

Molybdenum case 帶出 execution。

作者建立 ordinary stock long + warrant short，1962 crash 時 hedge 方向不必跟市場。But later broker could not locate 200 warrants and forced a buy-in at 15, although price later fell much further. Strategy was right; execution reduced result.

Squeeze rumours can move warrant temporarily. Corporate news can dominate conversation while not alter terminal contract. Mispricing can reverse before expiry.

把案例表示為 events：

```clojure
(def moly-events
  [{:type :open-stock :qty 150 :price 33}
   {:type :short-warrant :qty 400 :price 18}
   {:type :borrow-warning :qty 200}
   {:type :forced-cover :qty 200 :price 15}
   {:type :quote :instrument :warrant :price 10.875}
   {:type :close-thesis :reason :below-normal-price}])

(defn replay-event [state event]
  (case (:type event)
    :borrow-warning (assoc state :execution :borrow-risk)
    :forced-cover
    (update state :realized-cover conj event)
    :close-thesis
    (assoc state :thesis-open? false)
    (update state :events conj event)))
```

The real output has three books:

```text
theoretical payoff
realized cash
opportunity cost from forced action
```

Chapter 5 亦描述作者在 warrant below estimated normal price 後 close，不必等 expiry。A thesis ends when relative mispricing no longer exists.

---

# 八、如何選擇 Candidate

原書 Chapter 6 是一個 pipeline，不是口號：

1. list warrants；
2. verify terms；
3. expiry condition；
4. `S/E` condition；
5. adjust ratio；
6. compute normalized point；
7. compare to normal curve；
8. choose mix；
9. check borrow/margin/costs；
10. draw profit range。

Historical simplified rules:

- listed warrant;
- expiry under four years;
- common below or near 1.2E;
- warrant enough above normal to absorb costs;
- avoid extremely cheap warrants where minimum margin destroys percentage return;
- use working mix or individual curve.

Never throw away rejection reasons:

```clojure
(defn evaluate-candidate [candidate rules]
  (let [results (mapv #(% candidate) rules)
        failed (filterv (complement :pass?) results)]
    {:candidate candidate
     :eligible? (empty? failed)
     :failures failed}))
```

A screener should return:

```clojure
{:eligible [...]
 :rejected [{:id ... :reasons [...]}]
 :unknown [{:id ... :missing [...]}]}
```

“Eligible by model” and “executable” must be separate:

```text
thesis eligible
+
borrow
+
current quote
+
acceptable spread
+
account capacity
= action candidate
```

---

# 九、歷史證明做過什麼

作者將 system mechanicalized，回放 1946–1966，亦討論 1929 crash。Simplified rules made a test reproducible.

They compared:

- long common only
- short warrant only
- hedged position

Hedge was not necessarily highest every period, but smoother; short-only contained dramatic gains and dangerous losses.

Original conclusion claimed over 25% annual behavior in selected historical samples after commissions, before tax, with simplifications. 今日要批判：

## Survivorship

Universe 是否完整包含 delisted or failed warrant data？

## Selection

Rules 是否先定義，定係 outcome 後調整？

## Execution

Can all shorts be located, filled, maintained and covered?

## Costs

Commission、spread、borrow、dividend、interest、tax 是否完整？

## Regime

1960s listed warrant market 與 modern options/convertibles 大不同。

Kiso manifest:

```clojure
(def experiment
  {:id "BTM-1946-1966"
   :rule-version :historical
   :universe :am-ex-listed
   :sample-period ["1946" "1966"]
   :assumptions {:commissions :included
                 :tax :excluded
                 :dividends :excluded
                 :borrow :assumed}
   :limitations [:historical-regime
                 :survivorship-possible
                 :execution-approximate]})
```

The right reading: historical evidence with unusually explicit mechanics, not a universal law.

---

# 十、權證價值：normal curve 與 volatility

Average `W/E` curve depends on:

- time to expiry
- stock/exercise ratio
- volatility
- dividend
- dilution
- conversion terms
- recent stock trend

Kassouf's deeper analysis found a warrant may deviate from average because its underlying or terms differ. OTC spread and data error can make apparent deviation unexecutable.

## Time

Less time → less chance to reach and cross exercise → lower time value, for otherwise similar point.

## Volatility

Higher volatility increases chance of extreme favorable payoff while downside is bounded at warrant premium. Thus volatile underlying supports higher warrant price, making naked short less attractive.

```clojure
(defn expected-warrant
  [outcomes exercise]
  (reduce
    (fn [total {:keys [probability stock]}]
      (+ total
         (* probability (intrinsic stock exercise))))
    0
    outcomes))

(expected-warrant
  [{:probability 0.5 :stock 15}
   {:probability 0.5 :stock 5}]
  10)
;; => 2.5
```

Expected value depends on probability distribution and utility/discounting, not just one point.

## Dividend and dilution

Dividend goes to stock holder, not warrant holder, tending lower relative warrant appeal. Exercise may increase shares, diluting common equity.

## Trend effect

Original analysis noted warrant prices could be depressed after a stock rose far above recent average, and relatively high after a fall, suggesting mean-reversion expectations among investors.

## A normal curve is data

```clojure
{:point {:s-over-e 0.8 :w-over-e 0.3}
 :expected-w-over-e 0.22
 :time-to-expiry 12
 :volatility 0.35
 :dividend 0.02
 :dilution 0.08}
```

Do not turn `0.22` into a magic truth. It is conditional model output.

---

# 十一、Reverse hedge：把低估權利掉轉

Basic:

```text
long stock + short overpriced warrant
```

Reverse:

```text
long underpriced warrant + short stock
```

Why can long warrant plus short stock profit both ways?

Near exercise, a low-price warrant may show high percentage convexity on upside. On downside, intrinsic floor compresses warrant loss while short stock gains. Proper mix can create favorable region.

```clojure
(defn reverse-position [warrant-qty stock-qty entry-w entry-s contract]
  {:legs [{:kind :warrant
           :quantity warrant-qty
           :entry entry-w
           :contract contract}
          {:kind :stock
           :quantity (- stock-qty)
           :entry entry-s}]})
```

But risk remains:

- warrant may stay cheap;
- borrow stock costs;
- short seller pays dividends;
- terms/call can change;
- illiquid warrant spread;
- too much optionality already paid.

Reverse hedge is most attractive near the “corner” where `S/E` near exercise, and warrant unusually low, with sufficient life.

---

# 十二、可以出什麼事

Original Chapter 9 asks Can Anything Go Wrong? The proper answer is yes, in several independent ways.

## Short squeeze

Borrowed warrants may become scarce. Corners can force cover, but high short interest alone does not logically guarantee squeeze. Original book's examples showed some expiring warrants declining despite rising short interest.

## Gap

If underlying jumps without intermediate prices, no rebalance opportunity. A wide static safety interval cannot stop discontinuity.

## Terms extension

Longer expiry increases warrant value and hurts short side. Corporate action must be part of input manifest.

## Short ban

Exchange can prohibit a particular short. Existing position may be maintained, but new hedge impossible.

## Volatility and margin

Path may require:

- add hedge after decline
- close after rise
- post margin
- substitute accounts or products

## Crowding

Widespread use changes price relation and exhausts borrow.

Represent four states:

```clojure
(defn decision [result]
  (cond
    (false? (:ok result)) :invalid
    (true? (:allow result)) :allow
    (false? (:allow result)) :reject
    :else :unknown))
```

No data is not `false`; it is `unknown`.

---

# 十三、Every convertible contains a latent warrant

This is the book's grand generalization.

A convertible bond can be decomposed:

```text
bond market value
=
investment worth of ordinary bond
+
conversion premium
```

If bond conversion shares are q:

```text
latent W = (bond price - investment worth) / q
latent E = investment worth / q
```

```clojure
(defn latent-warrant
  [{:keys [bond-price investment-worth conversion-shares]}]
  {:warrant (/ (- bond-price investment-worth)
               conversion-shares)
   :exercise (/ investment-worth conversion-shares)})

(latent-warrant
  {:bond-price 1125
   :investment-worth 870
   :conversion-shares 36.36})
```

Now same diagram can compare pure warrant and latent warrant.

## Investment worth uncertainty

It is an estimate from comparable straight bonds, interest rates and credit. Thus “latent warrant” is a decomposition model, not a second observable quote.

## Calls, puts and options

Call is an option-like warrant:

```clojure
(defn call-payoff [strike stock]
  (max (- stock strike) 0))
```

Put:

```clojure
(defn put-payoff [strike stock]
  (max (- strike stock) 0))
```

Writer of straddle sells both:

```clojure
(defn short-straddle-pnl
  [strike call-premium put-premium stock]
  (- (+ call-premium put-premium)
     (call-payoff strike stock)
     (put-payoff strike stock)))
```

Same payoff algebra can analyse calls, puts, straddles, convertibles, rights and preferreds; contract, issuer, exercise, settlement and margin remain distinct.

---

# 十四、帳戶力學、組合與未來

## Cash, margin, short account

Chapter 11 explains what monthly statements hide.

For long:

```text
equity = long market value - debit balance
```

For short marked account:

```text
short credit balance ≈ market value short
```

Account equity:

```clojure
(defn account-equity
  [{:keys [cash long-market-value margin-debit]}]
  (+ cash long-market-value (- margin-debit)))
```

Excess equity:

```clojure
(defn buying-power
  [{:keys [equity long-value short-value margin-rate]}]
  (/ (max (- equity
             (* margin-rate (+ long-value short-value)))
          0)
     margin-rate))
```

If both legs fall, net equity may change little but gross market value falls, releasing buying power. If both rise, account may become restricted even with small net profit.

Historical 70%/25%/30% rates should not be copied today.

## Portfolio

Diversification has layers:

1. legs in one hedge;
2. issuers;
3. industries;
4. brokers;
5. providers/oracles;
6. collateral currencies;
7. failure modes.

Ten warrant positions all dependent on same short-sale rule are not ten independent bets.

```clojure
(defn risk-by-group [positions]
  (reduce
    (fn [out p]
      (update out
              (:group p)
              (fnil + 0)
              (:risk-r p)))
    {}
    positions))
```

## Why share the secret

Authors faced constraints:

- managing others' money;
- regulation;
- client trust;
- capacity;
- rediscovery;
- publishing timing.

More use alters prices:

```text
buy stock demand ↑
short warrant supply ↑
borrow short interest ↑
mispricing ↓
```

Capacity may be exhausted by:

- market impact
- borrow stock
- exchange short limit
- rule ban
- product disappearance

This is the future chapter's warning: an edge is not a theorem available at arbitrary size.

---

# 十五、建立市場語言

A useful system is not a list of special cases. It is a language.

## Data as noun

```clojure
(ns market-lab.domain)

(def sample
  {:security {:kind :warrant
              :underlying "EDU"
              :price 3
              :exercise 10
              :ratio 1
              :expiry "2028-01-01"}
   :underlying {:price 6}
   :quote {:bid 2.9
           :ask 3.1
           :captured-at "..."}
   :operational {:borrow true
                 :short-sale-allowed true}})
```

## Functions as grammar

```clojure
(defn normalize-security [input] ...)

(defn classify-candidate [normalized] ...)

(defn construct-hedge [candidate mix] ...)

(defn payoff-curve [hedge prices] ...)

(defn check-execution [hedge market account] ...)
```

## Transducer pipeline

```clojure
(-> input
    validate
    normalize-security
    classify-candidate
    construct-hedge
    check-execution
    summarize)
```

Each stage should have a stable shape:

```clojure
{:ok true
 :value ...
 :errors [...]
 :warnings [...]
 :assumptions [...]}
```

## A complete analysis

```clojure
(defn analyze-book-case
  [{:keys [security stock quote operational account]}]
  (let [point (normalized-point
                {:stock stock
                 :warrant (:price security)
                 :cash (:exercise security)
                 :ratio (:ratio security)})
        hedge (-> security
                  (assoc :mix 3)
                  (assoc :stock-entry stock))
        curve (payoff-curve hedge (range 0 40 1))]
    {:point point
     :curve curve
     :execution operational
     :account account
     :limitations [:teaching-payoff
                   :no-borrow-model
                   :no-live-quote]}))
```

## Tests as claims

```clojure
(assert (= 0 (intrinsic 8 10)))
(assert (= 5 (intrinsic 15 10)))

(assert (= 7
           (hedge-pnl
             {:stock-entry 6
              :warrant-entry 3
              :exercise 10
              :ratio 1
              :mix 1}
             20)))
```

The test is the smallest truthful statement about behavior.

## Kiso at the host boundary

Kiso can compile ClojureScript to JavaScript:

```javascript
import { compile } from "@thinking-functionally/kiso/compiler";

const output = compile(source, {
  filename: "market-lab.cljs",
  target: "js",
}).code;
```

Keep market algebra in ClojureScript; leave HTTP, provider credentials, persistence and UI to JavaScript/Worker host.

Scalp Watch demonstrates the architecture:

- canonical market data in `data.cljs`
- strategy functions in `strategy.cljs`
- state transitions in `monitor.cljs`
- host I/O in `worker/worker.mjs`

It does not implement Thorp-Kassouf warrants; it demonstrates separation of data, rule and effect.

---

# 十六、完整研究程序

## 1. Write the proposition

```clojure
{:proposition
 "If a warrant trades above a model relation,
  long stock / short warrant has positive cost-adjusted edge."}
```

## 2. Write the rejection conditions

- borrow unavailable
- quote stale
- spread consumes edge
- terms mismatch
- candidate out of universe
- model uncertainty

## 3. Build the smallest calculator

Before historical data, prove simple payoff:

```text
S0=6 W0=3 K=10 mix=1
```

## 4. Use a point-in-time dataset

At each historical time, only data known then.

## 5. Separate gross and net

```clojure
{:gross-pnl ...
 :commission ...
 :spread-cost ...
 :borrow-cost ...
 :funding-cost ...
 :tax-reserve ...
 :net-pnl ...}
```

## 6. Preserve denominators

```clojure
{:wins 18
 :closed-positions 40
 :open-positions 2
 :win-rate 0.45
 :measurement :closed-positions}
```

## 7. Backtest fixed and changing rules separately

One historical pre-specified rule per run. Do not silently retune inside the result.

## 8. Check tails

Average can be positive while:

- 95 positions make 0.1R
- 1 loss is 20R

Report maximum loss, drawdown, adverse excursion, concentration.

## 9. Run shadow before change

Evaluate a new gate without changing baseline entry. Missing data stays unknown.

## 10. Decide no-trade explicitly

```clojure
{:decision :reject
 :reason :spread-consumes-edge}
```

## 11. Store provenance

```clojure
{:strategy-version "..."
 :config-hash "..."
 :data-hash "..."
 :compiler-version "..."
 :captured-at "..."}
```

## 12. Respect capacity

```clojure
{:strategy-capacity  ...
 :borrow-capacity ...
 :depth-capacity ...
 :expected-participation ...}
```

---

# 結語：語言就是 disciplined attention

《Beat the Market》不是單單一條 warrant strategy。它是一個思考方法：

1. 找到明確 payoff；
2. normalize unlike contracts；
3. combine related risks；
4. calculate a result distribution；
5. include costs and account mechanics；
6. test historical evidence；
7. expect the edge to disappear.

Kiso/ClojureScript 的作用，是令每一步可讀：

- contract 是 map
- payoff 是 function
- portfolio 是 composition
- account 是 state transition
- evidence 是 immutable manifest
- risk 是 explicit result

真正被打敗的不是市場本身。是把市場當作任意故事的本能。

---

# 附錄 A：基本公式

```text
adjusted W = traded W / q
adjusted E = cash required / q
S/E = stock / adjusted E
W/E = adjusted W / adjusted E
terminal W = q × max(S - E, 0)
premium = W + E - S
zero-profit mix slope = 1 / mix
```

For one stock long and m warrants short at expiry:

```text
P(S) = (S-S0) + m[W0 - max(S-E,0)q-adjusted]
```

Use adjusted warrant quantities consistently.

---

# 附錄 B：驗證函數

```clojure
(defn finite-number? [x]
  (and (number? x)
       (= x x)
       (not (= x js/Infinity))
       (not (= x (- 0 js/Infinity)))))

(defn contract-errors [c]
  (cond-> []
    (not (finite-number? (:exercise c)))
    (conj :exercise-invalid)

    (not (finite-number? (:ratio c)))
    (conj :ratio-invalid)

    (<= (:ratio c 0) 0)
    (conj :ratio-not-positive)

    (nil? (:expiry c))
    (conj :expiry-missing)))
```

---

# 附錄 C：失敗模式

```text
contract terms wrong
conversion ratio stale
quotes not simultaneous
wide spread
borrow unavailable
borrow recalled
short ban
terms extended
issuer called bond
dividend/coupon omitted
gap
margin call
partial execution
data correction
survivorship bias
look-ahead
crowding
capacity exhausted
```

---

# 附錄 D：歷史與現代

以下原書觀點不能直接移植：

- AMEX listed warrant universe
- up-tick rule
- 1960s margin rates
- physical certificate borrow
- exchange short bans
- tax brackets
- reported $25$% return
- 1929 data reconstruction

保留的抽象：

- normalize contracts
- identify payoff boundary
- hedge a relationship
- calculate zero-profit geometry
- model execution path
- measure capacity
- preserve assumptions

---

# 來源與限制

主要本地來源：

- `/Users/nelson/Downloads/Beat_the_Market_-_Edward_O_Thorp.epub`

工程參考：

- `src/data.cljs`
- `src/strategy.cljs`
- `src/monitor.cljs`
- `worker/worker.mjs`
- `README.md`
- `SECURITY.md`

本文唔逐字重現原書，唔模仿 Paul Graham、《On Lisp》或其他作者聲音，只用高層次
技術散文特徵撰寫。程式碼多為教學模型。Scalp Watch 不實作 warrant hedge、不
處理真實倉位、不下單；synthetic data 亦唔係績效證據。

*完*
