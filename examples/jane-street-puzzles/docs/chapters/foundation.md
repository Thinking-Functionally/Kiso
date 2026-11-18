# Jane Street 謎題：用 ClojureScript 學數學，同理解交易模型

## 先讀：範圍、證據同執行方式

呢份文件結合數學推導、可執行 ClojureScript 同逐題限制說明。
文末有逐檔覆蓋清單；實際執行證據見 [docs/validation.json](docs/validation.json)，
唔可以單憑檔案存在就當完成驗證。
`module-present` 只係有原始碼，`solved` 係該次執行返回解答，
`approximate` 係數值近似，`given-solution` 係以原參考嘅人工答案做後續計算。
`timeout`、`unknown`、`no-solution`、`error` 同 `not-ported` 都唔算成功驗收。

原 Python 解法來自 Miguel Barbosa Pereira，MIT 授權，見 [LICENSE](LICENSE)。
題目來源可以由各年份嘅參考 Python 開頭及
[Jane Street archive](https://www.janestreet.com/puzzles/archive/) 對照；
下文係重述及數學分析，唔係逐字轉載完整題目。

所有命令由本 example 根目錄執行：

```sh
npm install --workspaces=false --cache .npm-cache
npm run build
npm run solve -- 2014-02
npm run solve -- 2024-08
npm run solve -- trading
npm test
npm run solve -- all --timeout-ms 600000
npm run audit
```

使用本 repository 已編譯嘅 Kiso JS backend，同 Node 執行生成嘅 JavaScript；
唔需要 Python、SymPy server 或另外啟動嘅 REPL。呢個 example 唔會修改其他目錄。

### 點解連 solver 都用 ClojureScript？

[solver.cljs](src/puzzles/solver.cljs) 包含 Z3 求解器建立、約束組合、模型讀取同錯誤分類。
npm 套件可以直接由 `(js/import "z3-solver")` 載入，所以唔需要手寫 `solver.js`。
WASM 係第三方求解引擎，唔係將 Python 包裝成後端。
[Almost Magic](src/puzzles/y2022m04.cljs) 另外用本機 OR-Tools CP-SAT WASM，
保留原程式嘅整數最佳化語義，避免將有限域模型轉成表現欠佳嘅 SMT 編碼。
模型同約束仍然由 ClojureScript 建立；`executor: 'direct'` 明確指定本機執行，
唔使用第三方託管求解服務。`OPTIMAL` 狀態同 objective bound 先係最佳性證據，
單有一個 `FEASIBLE` 棋盤唔足夠。

[exact.cljs](src/puzzles/exact.cljs) 用極小嘅 `js*` 原生 BigInt 運算表達式：
原因係現有 Kiso `+`／`*` reducer 以 Number 作初值，會同 BigInt 發生型別衝突。
呢個係底層數值 interop；組合算法、生成函數同分數約分仍然係 ClojureScript。
`src/puzzles` 只放 `.cljs`，編譯產物另放 `dist/puzzles`。

少數原程式只有人工辨認或敘述，移植會清楚標示 `given-solution`，
並保留「人工輸入」同「程式推導」嘅分界，唔會將已知答案冒充搜尋結果。
固定字典同題目資料可從 reference 讀取；Python 檔案唔會被執行。
[reference-manifest.json](docs/reference-manifest.json) 固定全部 93 個參考檔嘅 SHA256，
重新產生 inventory 唔會重設呢份基準。
執行證據亦綁定 ClojureScript、轉錄輸入資料、Node 腳本及 dependency lockfile 嘅摘要；
改咗算法或者資料之後，必須重新執行，唔可以沿用過期結果。

## 數學工具箱：先分清「證明」同「計到一個數」

### 期望值同條件概率

對互斥而完備嘅情境 \(H_i\)，

\[
E[X]=\sum_iP(H_i)E[X\mid H_i],\qquad
P(H_i\mid F)=\frac{P(F\mid H_i)P(H_i)}
                  {\sum_jP(F\mid H_j)P(H_j)}.
\]

分母必須大於零。條件事件不可能發生時，答案係未定義，
唔可以隨便當成零；交易章節會用成交事件示範。
獨立事件先可以將聯合概率直接相乘。

### 精確組合計數

\[
\binom nk=\prod_{i=1}^{k}\frac{n-k+i}{i}.
\]

每步除法都係整除；改用 BigInt，就唔會喺超過 \(2^{53}-1\) 後靜靜失真。
分數以最大公因數約分，最後先轉浮點近似。

```clojure
(ns puzzles.tutorial-exact
  (:require [puzzles.math :as m]
            [puzzles.exact :as exact]))

(def example (exact/decimal (m/choose 100 50)))
(def tutorial-checks
  {:binomial (= example "100891344545564193334812497256")
   :fraction (= (exact/decimal (:denominator (m/rational 2 -4))) "2")})
```

二項式計數需 \(O(\min(k,n-k))\) 次整數運算；
BigInt 每次運算成本隨位數增加，唔係固定時間。

### 求根、積分同最優化

二分法先要連續函數喺區間兩端異號，先有根存在嘅保證。
每步將區間減半，寬度由 \(L\) 降到 \(L/2^n\)；
呢個係位置誤差界，唔等於對所有函數都有同樣嘅函數值誤差。

```clojure
(ns puzzles.tutorial-numerical
  (:require [puzzles.math :as m]))

(def root (m/bisect (fn [x] (- (* x x) 2)) 0 2))
(def integral (m/simpson (fn [x] (* x x)) 0 1 100))
(def example {:root root :integral integral})
(def tutorial-checks
  {:root (< (js/Math.abs (- (:value root) (js/Math.sqrt 2))) 1e-12)
   :integral (< (js/Math.abs (- integral (/ 1 3))) 1e-12)})
```

Composite Simpson 積分用偶數個小區間；平滑函數喺足夠導數條件下有四階收斂。
遇到分段函數，應先喺分界切開積分。加密網格嘅一致性係實驗證據，
唔係自動提供嚴格誤差界。黃金分割搜尋亦需要單峰性，否則只係候選最優解。

### 約束、可行性、連通性同最佳性

約束模型將每個未知格變成變量，再逐條加入範圍、總和、相異性等限制。
Z3 `sat` 表示存在符合模型嘅解；模型漏咗規則，即使 `sat` 都未解到原題。
棋盤連通性可以用圖搜尋驗證，或者用每個非根節點有更低 rank 嘅鄰居作編碼。
有限且嚴格遞減嘅 rank 路徑必定終止喺根，所以保證連通。

最優化必須另外處理：有一個分數 205 嘅棋盤只證明下界係 205；
要稱為最優，仲要證明不存在分數大於 205 嘅可行棋盤。
求解器逾時返回候選值，唔可以省略呢個差別。

## 由謎題過渡到交易嘅界線

謎題通常有固定規則及完整輸入；市場嘅分布會改變，
參與者會因應你嘅策略改變行為，而且報價未必能同時成交。
數學可幫你表達假設、計成本同限制風險，但唔會將錯誤假設變成真實優勢。
下文交易例子全部係教育模型，唔代表 Jane Street 內部策略。

## 用程式重畫數學

`npm run figures` 會呼叫 [figures.cljs](src/puzzles/figures.cljs)，
由實際題目函數取樣，再產生 SVG；Node 腳本只做編譯同檔案 I/O。

![Tree Edge Triage：非零固定點嘅臨界概率](docs/figures/tree-critical.svg)

第一張圖保留 \(p(a)>1\) 嘅數學部分，並標明唔可行範圍；
唔會將曲線截斷後令人誤以為所有 \(a\) 都係合法概率。

![Robot Road Trip：遇車加權損失及最優閾值](docs/figures/highway-loss.svg)

第二張圖直接取樣 `loss`，標記程式求出嘅駐點。
圖像有助理解形狀，但有限像素同有限取樣唔係全域最優證明。
