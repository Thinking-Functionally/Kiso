# 近期棋盤與字謎：五個真實移植

呢章涵蓋 **2024-01、2024-06、2024-10、2025-01、2025-02**。所有運算都喺 ClojureScript 執行，冇呼叫 Python。原稿只係規則及資料來源，唔係執行時依賴。`solve` 回傳 map；一月 F 棋盤用 Z3，會回傳 Promise。其餘四題係同步計算。下面每個例子都可以獨立編譯，有 `example` 同全部為真嘅 `tutorial-checks`，亦刻意唔重跑昂貴嘅完整棋盤搜尋。

兩個狀態一定要分清楚：

* `:solved`：由規則同線索搜尋，再驗證見證。
* `:given-solution`：原稿已經畀咗人工棋盤、單字對應或者作曲家身份。程式真正重算分數／字母／片名，但**唔聲稱自己發現人工解**。

## 2024-01 Some F Squares：覆蓋 CSP 同空白連通區

### 規則、變數同推導

17×17 棋盤每格係 \(x_i\in\{0,1,2,3\}\)。基本 F 嘅五格座標係
\[
\{(0,0),(0,1),(1,1),(1,2),(2,1)\}.
\]
數字 \(k\) 將每個基本格放大成 \(k\times k\)，所以每個 F 覆蓋 \(5k^2\) 格，包圍盒係 \(3k\times3k\)。枚舉八個旋轉／反射同所有唔出界平移；唔需要、亦冇讀取已解棋盤。

實作為每格、每個非零數字設布林變數 \(b_{i,k}\)，再為每個合法放置設 \(p_t\)：

1. 同一格最多一個 \(b_{i,k}\) 為真；全假就係零。
2. \(p_t\Rightarrow\bigwedge_{i\in t}b_{i,k(t)}\)。
3. \(b_{i,k}\Rightarrow\bigvee_{t:\ i\in t,\ k(t)=k}p_t\)。

呢兩個方向令每個非零格都喺一個完整、同數字嘅 F 入面。特別注意：同尺寸 F **可以重疊**；呢個係原稿嘅「存在一個完整 F 覆蓋此格」語意，唔可以擅自加「每格恰好一塊」而改變題目。

行、列同二十個不規則區域嘅總和用加權布林等式：
\[
\sum_{i\in U}\sum_{k=1}^3 k\,b_{i,k}=s_U.
\]
`PbEq` 直接接收布林陣列、權重同目標，避免大批整數算術。已知行和加埋 441，已知列和加埋 458；缺失一行／一列各自最多 \(17\cdot3=51\)。若每區和係 \(K\)，
\[
441\le20K\le492,\qquad458\le20K\le509,
\]
所以只須嘗試 \(K\in\{23,24\}\)。程式保留兩個選項，由 CSP 決定，唔硬塞原稿所揀嘅區域和或者缺失邊和。

得到模型後，另外用普通數值運算重算每行、每列、每區同所有合法 F 覆蓋。再對零格用**四鄰接** flood fill 求連通區面積 \(a_1,\ldots,a_m\)，答案係 \(\prod a_i\)，唔係非零區面積。結果同時提供 `:grid`、`:areas` 同 `:marginals`，方便外部逐項重驗。

### 成本、精度同失敗處理

若合法放置數係 \(P\)，建模覆蓋成本係 \(O(\sum_t|t|)\)；零區 flood fill 係 \(O(17^2)\)。SAT 搜尋最壞情況係指數級，唔會將超時當成解。Z3 自身預算 120 秒；測試隔離 worker 畀 230 秒，留埋建模同機器競爭時間。所有數值都係精確整數，唔使用浮點容差。

```clojure
(ns puzzles.tutorial-recent-f-squares
  (:require [puzzles.y2024m01 :as p]))

(def example
  {:unit-area (count (p/scaled-shape 1))
   :double-area (count (p/scaled-shape 2))
   :triple-area (count (p/scaled-shape 3))
   :possible-region-sums (p/sum-options)})

(def tutorial-checks
  {:five-cells (= 5 (:unit-area example))
   :quadratic-scaling (= [20 45] [(:double-area example) (:triple-area example)])
   :missing-sums-not-assumed (= [23 24] (:possible-region-sums example))})
```

## 2024-06 Altered State：一字母替換嘅州名搜尋

### 資料來源同搜尋狀態

五行 `TSHOL / ECALI / SNIDN / EROFO / WYLSI` 係**原稿提供嘅人工棋盤**，唔係程式優化所得。五十個州嘅人口亦逐項由原稿搬入，包括 2020 年人口數字；唔包括華盛頓特區。州名去空格、轉大楷之後，沿八鄰接走，每步唔可以原地不動，但**可以再次使用之前行過嘅格**。全名最多容許一個字母唔吻合；唔需要恰好改一個。

Memoized DFS 狀態係 \((i,k,m)\)：目前格編號、州名位置、尚餘替換次數。讀取目前格時扣除 mismatch；負數即失敗。若字尾已經讀完，就回傳完整格序列；否則嘗試所有鄰格。由於可以重用格，毋須將 visited 集合加入狀態。每次遞迴令 \(k\) 增加，所以就算棋盤有循環，狀態圖仍然係有向無環。

原稿最外層先揀一個未讀字母嘅「虛擬起點」，再行去第一格。喺呢個每格都有鄰居嘅 5×5 棋盤，等價於直接枚舉所有第一格；移植採用後者，見證唔會多出一個假字母。

對每個州保存 `:exists` 同 `:path`，分數係
\[
S=\sum_{\text{可拼出州名 }u}\operatorname{population}(u).
\]
同一州只計一次，唔會按路徑數重複計分。答案字串係逐行攤平棋盤再轉細楷。結果標記 `:given-solution`，附實際重算嘅 `:points`，並檢查大過原稿門檻 165,379,868。

### 成本、驗證同精度

對長度 \(L\) 嘅名字最多 \(2n^2L\) 個狀態，每個最多八條邊，時間同空間都係 \(O(n^2L)\)。見證逐步檢查範圍、八鄰接、名字長度同 mismatch 數；Node 測試另用前向狀態集合 DP，獨立檢查**全部五十州，包括搜尋唔到嘅州**。人口加總遠低於安全整數界，唔需要容差。下面例子刻意同時使用重訪同一個替換。

```clojure
(ns puzzles.tutorial-recent-altered-state
  (:require [puzzles.y2024m06 :as p]))

(def example
  {:board ["AB" "CD"]
   :path (p/find-state ["AB" "CD"] "AXABA")
   :impossible (p/find-state ["AB" "CD"] "XYZ")})

(def tutorial-checks
  {:five-letters (= 5 (count (:path example)))
   :revisit-and-replacement
   (p/valid-witness? (:board example) "AXABA" (:path example))
   :two-replacements-forbidden (nil? (:impossible example))
   :all-states-loaded (= 50 (count p/states))})
```

## 2024-10 Knight Moves 6：有分數嘅簡單騎士路徑

### 分數遞推同搜索

6×6 棋盤已經標定 A、B、C 三類。枚舉正整數三元組 \((a,b,c)\)，按 \((a+b+c,a,b,c)\) 升序，搜尋和小於十嘅全部組合，完全保留原稿嘅範圍。原稿唔另外要求三個數互異，移植亦冇私自增加呢個限制。

路徑第一格嘅數值係初始分數。若前後兩格嘅**實際數值**相等，就加目前值；唔相等就乘目前值：
\[
s_{j+1}=
\begin{cases}
s_j+v_{j+1},&v_j=v_{j+1},\\
s_jv_{j+1},&v_j\ne v_{j+1}.
\end{cases}
\]
比較嘅係數值，唔係區域標籤；兩個區域畀咗同一數值時尤其重要。

DFS 狀態包括末格、已經使用嘅格集合、完整路徑同目前分數。只准騎士 \((\pm1,\pm2)\)／\((\pm2,\pm1)\) 跳躍、唔出界、唔重訪；最多十五格，即十四步。搜尋兩條路：藍色 a6→f1，紅色 a1→f6。到終點但分數唔係 2024 時，該分支直接失敗，唔可以離開終點再返轉頭。

由於所有格值至少一，分數永遠唔會下降，所以 \(s>2024\) 可以安全剪枝。逐組完整搜尋，第一組同時有兩條路就有最細嘅 \(a+b+c\)。**證明範圍係原稿嘅十五格上限**；唔聲稱已證明任意長度路徑嘅最小值。

### 見證、複雜度同輸出

回傳 `:triple`、`:blue`、`:red` 同 CSV 提交字串；格編號 \(6r+c\) 轉成字母列同 \(6-r\) 行。兩條見證獨立重新計分，驗證兩端、步法、無重複同長度。粗略最壞時間 \(O(T8^{14})\)，實際受邊界、已訪格同分數剪枝大幅減少；DFS 空間 \(O(15)\)。完整搜尋預算 120 秒，worker 180 秒。高分分支即時停止，計算嘅整數保持精確，冇近似容差。

```clojure
(ns puzzles.tutorial-recent-knight
  (:require [puzzles.y2024m10 :as p]))

(def example
  {:triple [1 3 2]
   :prefix [0 8 21]
   :score (p/path-score [1 3 2] [0 8 21])})

(def tutorial-checks
  {:corner-neighbours (= #{8 13} (set (p/neighbours 0)))
   :multiply-then-add (= 6 (:score example))
   :same-value-adds (= 12 (p/step-score 3 3 9))
   :different-value-multiplies (= 18 (p/step-score 3 2 9))
   :coordinate-conversion (= "a6" (p/square-name 0))})
```

## 2025-01 Somewhat Square Sudoku：真係證明最大 GCD

### 唔可以只求一個可行棋盤

每格係 0 至 9 嘅數字，但全盤共同省略一個數字 \(o\)。已知數字包括 0、2、5，所以唔可以省略佢哋。每行、每列、每個 3×3 宮都要有其餘九個數字各一次。第 \(r\) 行視為
\[
N_r=\sum_{c=0}^{8}10^{8-c}x_{r,c}.
\]
**行首可以係零**；例如數值 `12345678` 嘅行資料仍然係九格 `[0 1 2 3 4 5 6 7 8]`。零既唔係空格，亦唔可以因為 `false`／truthiness 檢查而漏咗已知線索。空格只用 `-1`。

要最大化共同因數 \(g\)，原稿範圍係
\[
1\le g\le98\,765\,432,\quad
g\le N_r\le987\,654\,320,\quad N_r\bmod g=0.
\]
關鍵剪枝來自**列**亦包含同一套九個數字，所以每一個十進制位嘅九行總和都係 \(45-o\)：
\[
\sum_rN_r=111\,111\,111(45-o).
\]
因此任何可行 \(g\) 都一定係右邊嘅因數。呢條件只係必要、唔係充分；唔可以直接揀最大因數當答案。

### 有限完備候選同最優性證書

1. 對所有可省略嘅 \(o\)，用試除至平方根產生行總和嘅**全部因數**，保留原稿範圍內嘅 \(g\)。
2. 所有 \((o,g)\) 按 \(g\) 由大到細排序，唔用已知答案做起點或者下界。
3. 固定 \((o,g)\) 後，完整枚舉 \(g,2g,\ldots,\lfloor987654320/g\rfloor g\)。每個數補足九位，檢查九字互異同唔含 \(o\)。
4. 按每行線索過濾，得到九個行 domain；任何一行變空就已經證明呢個候選唔可行。
5. 否則用 MRV：揀剩餘候選最少嘅行，嘗試全部候選，同已放好嘅行檢查每列及同帶 3×3 宮冇重複。冇候選即回溯，九行齊先算成功。

第一個成功嘅 \(g\) 係全域最大，因為所有更大必要候選都已完整排除；較細同唔係行總和因數嘅整數毋須再試。回傳 `:excluded` 記錄每個已排除候選、有效行數同原因，` :optimal true` 只會喺呢個完整過程成功後設定。最後再計算九個行數嘅真正 GCD、驗證全部二十七個 unit 同已知線索，唔係只相信搜尋器。

Node 測試另外重新產生全部較大候選、逐個用獨立 JS 行枚舉／回溯排除。參考最優值只出現喺測試斷言，**唔會作為解題器嘅種子、目標常數或提前停止條件**。

### 成本同數值範圍

產生因數成本係 \(\sum_o O(\sqrt{111111111(45-o)})\)。固定候選嘅行枚舉係 \(O(9N_{\max}/g)\)，行配對回溯最壞係九個 domain 大小嘅乘積。呢題喺高 \(g\) 已經找到可行解，所以唔需要落到 \(g=1\) 巨大枚舉；呢個係觀察到嘅速度，唔係隱藏嘅剪枝假設。搜尋超過 120 秒會明確報錯。所有數字同乘積都小過 \(2^{53}\)，用 Number 做整數運算足夠，唔涉及容差或者 Kiso 嘅 BigInt 核心加乘。

```clojure
(ns puzzles.tutorial-recent-sudoku
  (:require [puzzles.y2025m01 :as p]))

(def example
  {:row (p/decimal-row 12345678)
   :divisors (set (p/divisors 36))
   :sum-of-rows (* 111111111 (- 45 4))})

(def tutorial-checks
  {:leading-zero-retained (= [0 1 2 3 4 5 6 7 8] (:row example))
   :row-value (= 12345678 (p/row-number (:row example)))
   :zero-is-a-digit (p/permitted-row? (:row example) 9)
   :omitted-zero-rejected (not (p/permitted-row? (:row example) 0))
   :complete-divisors (= #{1 2 3 4 6 9 12 18 36} (:divisors example))
   :column-sum-identity (= 4555555551 (:sum-of-rows example))})
```

## 2025-02 Top Score, Give or Take：字母多重集合同電影

### 人工資料、可執行驗證同原稿筆誤

原稿已經畀咗上下各十四組字詞對應、編號、片名模板同 John Williams 嘅身份。呢個移植如實標記 `:given-solution`；唔會假裝運行字典搜尋，亦唔會假裝由音樂資料庫獨立辨認作曲家。

對每對原字 \(w\) 同片名字 \(a\)，以 \(f_w(c)\) 計每個字母出現次數：

* 上表（藍色）：\(f_w-f_a\) 必須只有一個字母係 1，其餘全部 0。
* 下表（紅色）：\(f_a-f_w\) 必須只有一個字母係 1，其餘全部 0。

必須用**多重集合**，唔係 set；例如 `MEMOIRS` 有兩個 M，忽略次數會漏驗。撇號亦係字元，`CHILDREN'S`／`SCHINDLER'S` 會原樣保留同核對。

原稿 `OKRA → ROCK`／多餘 O 呢行唔符合字母條件，而且會砌出錯嘅 “Raiders of the Lost Rock”。實作只修正呢個對應為 **`OKRA → ARK`，刪 O**；`reference-corrections` 清楚保存原值、修正值同理由，原始參考檔完全冇改動。檢查亦明確證實原對應唔合格，唔係靜靜地略過限制。

每表按 1–14 排序後，額外字母都拼成 `FILMCOMPOSERJW`。片名模板用紅／藍索引抽取經驗證嘅單字，重建十二個片名，包括：

* `FIDDLER on the ROOF`、`STAR WARS`
* `CLOSE ENCOUNTERS of the THIRD KIND`、`The EMPIRE STRIKES BACK`
* `RAIDERS of the LOST ARK`、`INDIANA JONES and the LAST CRUSADE`
* `HOME ALONE`、`JURASSIC PARK`、`SCHINDLER'S LIST`
* `MINORITY REPORT`、`WAR of the WORLDS`、`MEMOIRS of a GEISHA`

呢啲片名同字母訊息解釋咗原稿人工結論 **John Williams**。程式回傳兩個完整驗證表、十二片名、訊息同修正記錄。排序成本 \(O(W\log W)\)，字母計數同模板代入係總字元數嘅線性時間；資料只有 28 行。全部係精確字串比較，冇數值誤差或者搜尋最優性聲稱。

```clojure
(ns puzzles.tutorial-recent-film
  (:require [puzzles.y2025m02 :as p]))

(def example (p/solve))

(def tutorial-checks
  {:explicit-manual-provenance (= :given-solution (:status example))
   :two-tables (= [14 14] [(count (:top example)) (count (:bottom example))])
   :derived-message (= "FILMCOMPOSERJW" (:clue example))
   :twelve-films (= 12 (count (:titles example)))
   :reference-typo-is-invalid (nil? (p/extra-letter "OKRA" "ROCK"))
   :corrected-anagram (= "O" (p/extra-letter "OKRA" "ARK"))
   :composer (= "John Williams" (:answer example))})
```

## 一次過驗證呢五題

只想驗證呢個範圍，可以喺例子根目錄執行 `node --test test/recent-grid.test.mjs`；先由專案現有 Kiso compiler 編譯對應五個模組到 `dist/puzzles`。測試檔內五題順序執行，每題完整解只喺隔離 worker 跑一次；唔共用 Z3 WASM context。測試會對實際回傳棋盤／路徑逐項檢查，而唔係淨係比較最後答案常數。完整專案建置同 78 題總驗證由上層整合流程負責。
