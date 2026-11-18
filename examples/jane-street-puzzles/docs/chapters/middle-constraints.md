## 2022-02 Eldrow

### 題意、輸入同逆向推理

呢題唔係估一個字，而係搵十六個五字母英文詞，令每一步都遵守之前嘅 Wordle 提示。最後七個詞按原字典次序匹配 `.OWER`，最後目標係 `TOWER`。實作喺 `solve` 入面動態載入 `node:fs/promises`，由 example 工作目錄讀取 `docs/reference/jane-street-puzzles/utils/eldrow_wordlist.csv`；唔需要 Python、網絡，亦冇內置已解詞鏈。

設猜詞為 \(w\)，目標為 \(t\)。先標綠色 \(G_j=[w_j=t_j]\)，再扣起所有綠色用咗嘅字母數量，最後由左至右分配黃色。呢個次序好重要：`WOOER` 有兩個 O，但目標只得一個 O，而該 O 已經係綠色，所以另一個 O 必須係灰色。

對某個字母 \(c\)，設 \(m_c\) 係當次非灰色數量，\(a_c(v)\) 係之後猜詞 \(v\) 入面該字母嘅數量。每個之後嘅詞都要滿足：

\[
G_j\iff(v_j=w_j),\qquad
\neg G_j\Longrightarrow a_{w_j}(v)\ge m_{w_j}.
\]

如果當次另有同字母嘅灰色格，就將最後個不等式收緊成等式。留意第一條係「當且僅當」：黃色字母唔可以留喺原位。實作同 Python 一樣，會比較**所有較後詞**，唔係淨係相鄰兩個。

### 搜尋方法、完備性同成本

先計每個詞對固定目標嘅提示，再移除唔容許固定七詞後綴嘅候選。DFS 每揀一個較早詞，就用其提示篩選所有剩餘候選；若剩餘候選少過仲欠嘅位置數，立即回溯。分支遍歷全部尚可行詞，所以對指定字典、固定後綴同長度十六嘅模型係完備搜尋；但唔聲稱十六係所有可能鏈嘅最大長度。

最壞情況係候選詞數 \(W\) 嘅指數級搜尋；一次相容性測試只涉及五格。局部字典有 2315 詞，固定後綴會大幅縮細搜尋。輸出 `:answer` 係十六詞向量，`:feedback` 用 0／1／2 表示灰／黃／綠；合法詞鏈未必唯一，唔應該要求同 Python 示範逐字相同。

```clojure
(ns puzzles.tutorial-middle-eldrow (:require [puzzles.y2022m02 :as p]))
(def example (p/feedback "WOOER" "TOWER"))
(def tutorial-checks
  {:duplicate-o (= example [1 2 0 2 2])
   :later-word (p/compatible? "WOOER" example "COWER")
   :wrong-position (not (p/compatible? "WOOER" example "WOOER"))})
```

## 2022-04 Almost Magic

### 四個交疊方陣嘅整數模型

6×6 棋盤上，四個 3×3 方陣左上角依次係 \((0,1),(2,0),(3,2),(1,3)\)。聯集有 28 格；其餘八格必須係零。每個使用中格 \(x_i\) 都係 1 至 60 之間嘅整數，而且 28 個數兩兩不同。

每個小方陣有八條線：三橫、三直同兩條對角線。「Almost magic」唔係淨係要求相鄰橫行相近，而係八個線和嘅極差最多一：

\[
\max_{\ell}S_\ell-\min_{\ell}S_\ell\le1
\iff
\exists b\in\mathbb Z\;\forall\ell:\ b\le S_\ell\le b+1.
\]

用一個整數 \(b\) 表示各方陣嘅共同下界，可以避免逐對建立 28 組差值約束，兩個寫法完全等價。另保留來源嘅對稱破除：

\[
x_{3,3}<x_{2,2},\quad x_{3,3}<x_{2,3},\quad x_{3,3}<x_{3,2}.
\]

目標係最小化 \(C=\sum_i x_i\)。單靠 28 個不同正整數，已經得到解析下界 \(C\ge1+\cdots+28=406\)；但呢個下界未考慮交疊方陣。

### 真正最優同可行解嘅分別

實作透過 `js/import` 載入 `cp-sat-wasm`，將上面嘅整數模型直接交畀本機 OR-Tools CP-SAT WASM。必須明確指定 `executor: "direct"`，模型同解題資料唔會送去 hosted solver。每個有效格用原生 `newIntVar(1,60)`，洞位固定零，用 `addAllDifferent` 同整數線性不等式保留全部規則，再 `minimize` 全部格嘅總和。

求解器只搵到一個可行棋盤，唔等於證明最優。只有原生狀態為 `OPTIMAL`，而且 `bestObjectiveBound`、`objectiveValue` 同重新加總格值三者相等，先回傳 `:solved`；逾時或者只有 `FEASIBLE` 都會報錯，唔會當完成。完整搜尋已驗證最優總和係 **470**，本機一次隔離執行約 13 秒。`:grid` 可以獨立重算八條線、範圍、互異性同總和，`:checks` 記錄原生狀態、上下界同 `direct` 執行方式。格值由 BigInt 安全轉成細整數；全部算術都精確。

以下額外推導解釋點解四個中心對總和咁重要，亦可用作獨立嘅代數驗證；實際 CP-SAT 求解唔依賴任何已知答案或已填棋盤。將每條線寫成 \(S_{q,\ell}=b_q+e_{q,\ell}\)，其中 \(e\in\{0,1\}\)，有恆等式

\[
C=7\sum_q x_{\mathrm{center}(q)}
  +\sum_{q,\ell}\lambda_{q,\ell}e_{q,\ell},
\]

其中按「三橫、三直、兩對角」排序，四行係

\[
\lambda=\begin{pmatrix}
4&2&3&-1&-3&0&-2&-3\\
3&0&2&1&-1&0&-3&-2\\
2&1&3&1&-2&0&-2&-3\\
3&1&4&-1&-2&0&-3&-2
\end{pmatrix}.
\]

推導方法係對 28 個格嘅線係數做消元，搵一個線性組合，使非中心格係數為 1、中心格係數為 -6。每行 \(\lambda\) 加埋零，所以所有 \(b_q\) 會消失，留下上式。測試逐格驗證呢個係數恆等式；佢唔依賴任何已解棋盤或者已知答案。若改用 bit-vector 編碼，將中心嘅六個二進制位賦予權重 \(7\cdot2^j\)，再加上誤差位嘅 \(\lambda\) 權重，就會得到另一條完全等價嘅 PB 目標界限；但呢次移植最終採用同 Python 來源相同嘅原生 CP-SAT 整數模型。

一般有限域約束最佳化係 NP-hard；CP-SAT 用 propagation、衝突學習同目標界限證明排除更低總和，但最壞情況仍需指數級搜尋。以下例子只檢查棋盤幾何同解析下界，唔喺教學程式重跑完整最佳化：

```clojure
(ns puzzles.tutorial-middle-magic (:require [puzzles.y2022m04 :as p]))
(def example (set (mapcat p/square-cells p/corners)))
(def tutorial-checks
  {:active-cells (= 28 (count example))
   :eight-lines (= 8 (count (p/lines [0 1])))
   :three-per-line (every? (fn [line] (= 3 (count line))) (p/lines [0 1]))
   :relaxed-lower-bound (= 406 (/ (* (count example) (inc (count example))) 2))})
```

## 2022-10 The Marshy Mess

### 由四個 Hashi 圖搵錯數

四幅圖嘅島座標同印出數字直接移植原始輸入。每幅圖恰好一個數字錯咗。先用幾何可見性生成邊：兩島必須同行或同列，而且中間唔可以有第三個島。每條無向邊有整數橋數 \(b_e\in\{0,1,2\}\)，島 \(i\) 嘅實際度數為

\[
d_i=\sum_{e\ni i}b_e.
\]

以 \(y\) 表示錯島，約束 \(d_i\ne n_i\iff y=i\)，即真係恰好一個數有改動，而唔係「容許一個例外但其實冇錯」。互相交叉而冇共同端點嘅橫橋、直橋唔可以同時存在。

Python 來源只建模局部橋數同交叉限制，**冇**明確編碼全圖連通；呢個移植額外檢查標準 Hashi 嘅全域連通條件。每次模型若有分量 \(A\)，就加入割約束：

\[
\sum_{e\in\delta(A)}[b_e>0]\ge1.
\]

每個割都係任何連通解必須滿足嘅條件，所以唔會錯刪合法解；有限個橋配置保證呢個 lazy-cut 搜尋最終完備。呢點亦清楚區分「來源局部模型有解」同「完整 Hashi 解有效」。

### 點樣由橋圖計概率

四個更正後數字係 \(5,4,3,1\)，加埋十三張，即橋牌手牌嘅四門花色形狀。來源從橋嘅圖案人手讀到文字「PROB / NO ACES / GIVEN / SHAPE」；程式唔會假裝具備圖像 OCR，而係忠實保留呢個題意解讀，再由搜尋出嚟嘅度數計概率。

已知某門抽到 \(k\) 張，避開該門唯一 A 嘅條件概率為

\[
\frac{\binom{12}{k}}{\binom{13}{k}}=\frac{13-k}{13}.
\]

固定四門數量後，各門選牌組合獨立，因此

\[
P(\text{冇 A}\mid5431)=
\frac{8\cdot9\cdot10\cdot12}{13^4}
=\frac{8640}{28561}
\approx0.3025104.
\]

結果同時提供分子、分母、七位小數字串同浮點方便值；整數部分全部喺 JavaScript 安全整數範圍。橋變數數量係可見邊數 \(E\)，局部交叉檢查最壞 \(O(E^2)\)，搜尋最壞仍係指數級。

```clojure
(ns puzzles.tutorial-middle-marsh (:require [puzzles.y2022m10 :as p]))
(def example [[0 0 1] [0 2 1] [0 4 1] [2 2 1]])
(def tutorial-checks
  {:nearest-visible (p/visible? example 0 1)
   :middle-island-blocks (not (p/visible? example 0 2))
   :nonaligned (not (p/visible? example 0 3))
   :probability (= 8640 (reduce * 1 (map (fn [k] (- 13 k)) [5 4 3 1])))})
```

## 2023-06 Hooks 9

### 必須講清楚嘅手動輸入

來源雖然提供一般 hook 配置枚舉器，但執行時會**覆寫**佢嘅結果，改用一份手動指定嘅九層配置：

`[[0 5] [2 8] [2 7] [0 9] [1 6] [0 4] [0 3] [2 2] [0 1]]`。

移植忠實採用呢份獲准嘅手動輸入，唔將已填棋盤當輸入。即係：程式完整搜尋呢份配置下 81 格邊格留空、邊格放數，但唔聲稱重新搜尋或證明所有方向／數字配置唯一。

每層 L 型 hook 用一個方向同一個數字 \(d\) 描述；該層每格可為零或 \(d\)，而且恰好有 \(d\) 格填入 \(d\)。另外每個 2×2 至少一格空白，所有非零格必須上下左右連成一體。

### 將大整數 GCD 約束變成小表格

每行、每列由零切開，連續非零數字組成十進制整數。例如 `[5 5 0 8 8 0 0 0 0]` 形成 55 同 88，GCD 係 11。九格一條線只有 \(2^9=512\) 個填／空遮罩，所以可以逐一計實際 run GCD，保留恰好等於提示嘅遮罩。呢度係**相等**，唔係淨係每個 run 可被提示整除。

每行／列嘅 SAT 約束係所有合法遮罩嘅析取。Hook 數量用原生 pseudo-Boolean 等式

\[
\sum_{i\in H_d}b_i=d.
\]

連通性用 lazy cuts：若非零格有分量 \(A\)，下一個模型必須刪去 \(A\) 入面至少一個格，或者填入其邊界至少一格：

\[
\bigvee_{i\in A}\neg b_i\;\lor\!
\bigvee_{j\in\partial A}b_j.
\]

呢個寫法唔會錯誤要求保留暫時分量；可行嘅連通解亦可以整個唔用該分量。最後將零格分量面積相乘，預期係 **15552**。輸出包含完整格、面積列表同實際用過幾多 connectivity cuts。

前處理成本係 18 條線各自枚舉 512 個遮罩，每個掃九格，約 \(O(18\cdot2^9\cdot9)\)；SAT 最壞指數級。所有 run 最多九位十進制，唔會失去整數精度。

```clojure
(ns puzzles.tutorial-middle-hooks
  (:require [puzzles.y2023m06 :as p] [puzzles.middle-constraints :as h]))
(def example (h/runs [5 5 1 8 8 1 1 1 1] 27))
(def tutorial-checks
  {:split-runs (= example [55 88])
   :gcd (= 11 (reduce h/gcd 0 example))
   :nine-hooks (= 9 (count (p/hooks)))
   :all-cells (= 81 (count (set (mapcat :cells (p/hooks)))))} )
```

## 2023-07 Choco Banana

### 二色連通區域嘅真正規則

12×20 棋盤每格分白／黑。每個黑色連通區域必須係完整軸對齊長方形；每個白色連通區域**唔可以**係長方形。帶數字 \(k\) 嘅格，其所屬同色區域面積必須係 \(k\)。同區域可以包含多個提示，但佢哋必須相等。來源模型容許冇提示嘅區域，所以實作唔會擅自加入「每區恰好一個數」之類額外規則。

以 bitmask 表示格嘅可能顏色：1=白，2=黑，3=未定，0=矛盾。面積 1 嘅提示一開始必須黑，因為單格白區會係長方形。

對每個提示 \(k\)，枚舉所有 \(ab=k\) 嘅長方形形狀、所有包含該提示嘅擺法，並排除包含不同數字嘅擺法。每個候選同時指定矩形內黑、外圍相鄰格白。呢個係動態生成嘅**區域候選**，唔係儲存已解棋盤。

### 傳播、回溯同唔漏解嘅理由

每輪計上下左右連通分量，重複以下推理直到固定點：

1. 同區有不同提示、面積超標，或者已封閉但面積唔等於提示，就拒絕。
2. 黑區嘅最小包圍盒必須全部黑；已封閉黑區非矩形，或者已封閉白區係矩形，就拒絕。
3. 已達提示面積嘅區域，邊界全部轉相反色；未達標但只剩一條出口，就沿嗰格延伸。
4. 試將灰格接到相鄰同色分量；若會合併不同提示或者令面積超標，就刪除該顏色。
5. 對各提示篩選仍可行嘅矩形候選，取所有候選共同同意嘅顏色，繼續傳播。

分支優先揀候選最少嘅未完成提示：如果仍可白，就加白色分支；其餘分支係所有可行黑矩形。所有提示處理完仍有灰格，就做二元分支。呢啲分支涵蓋每個合法延伸，因此唔靠固定解亦唔靠「碰巧符合答案」；最後每個完整棋盤仍會經過分量規則驗證。

若有 \(N=240\) 格，最壞二元 DFS 為 \(O(2^N)\)。實際上小面積因數、矩形限制同區域面積傳播會大幅剪枝。`:checks` 會報告實際搜尋節點，唔將「剪枝成功」當成唔使搜尋。

### 答案同精度

按題意逐行數白格，再相乘：

\[
A=\prod_{r=0}^{11}\#\{c:x_{r,c}=0\}.
\]

預期白格數係 `[15 6 12 9 11 12 11 7 8 16 8 8]`，乘積 **809321103360**，細過 \(2^{53}\)，所以可以用安全整數精確返回；獨立測試亦會用 BigInt 重乘一次。`:grid` 用 0=白、1=黑，唔係內部嘅 bitmask。

```clojure
(ns puzzles.tutorial-middle-choco (:require [puzzles.y2023m07 :as p]))
(def example (p/closure [0 1 20] 20))
(def tutorial-checks
  {:black-bounding-box (= example [0 1 20 21])
   :rectangle-complete (= 4 (count example))
   :full-input-rows (= 12 (count p/clues))
   :full-input-cols (every? (fn [row] (= 20 (count row))) p/clues)})
```
