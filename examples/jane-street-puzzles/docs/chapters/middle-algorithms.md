# 五題中期移植：五邊形、字詞抽取、整數冪同三維騎士

呢章涵蓋 **2022-11、2023-05、2023-09、2023-10、2023-11**。來源分別係 `docs/reference/jane-street-puzzles/2022/2022-11-pent-up-frustration-2.py` 同 `2023/` 底下四個同名題目。所有算法都喺 `src/puzzles/yYYYYmMM.cljs`，冇執行 Python、NumPy、Pandas、SymPy 或 Shapely。

三題來源本身提供語義答案／路線，而唔係用程式搜尋佢哋：Game Night 嘅人工揀詞、A Weird Tour 嘅填詞、Knight Moves 5 嘅行棋表。因此佢哋如實標示 `:given-solution`，**重新計算同驗證**抽取或每一步物理變化；唔會將呢啲資料冒充由通用搜尋器搵出。Pent Up Frustration 係真正 DFS，Getting from A to B 係精確整數最小化，兩者都冇放入已知最佳路徑／答案做搜尋種子。

## 只編譯本章同測試

喺 example 根目錄執行以下命令；只會重編本章五個模組，唔會全域 build 或安裝依賴：

```sh
node --test test/middle-algorithms.test.mjs
```

測試按次序用 `scripts/runner.mjs` 嘅獨立 Node worker 完整呼叫每題 `solve()`。幾何題內部預算 60 秒、worker 硬上限 75 秒；其餘四題各 5 秒。較寬鬆嘅幾何上限係為咗同其他 solver 共用機器時仍然有足夠時間。worker 會將 BigInt 序列化做十進制字串。直接由 compiled API 取得嘅 BigInt 就仍然係 BigInt，唔好轉成唔安全嘅 Number。

一輪實測（時間隨機器同其他工作負載變動）：

| 題目 | 狀態 | 結果 | worker 實測 |
|---|---|---|---|
| 2022-11 | `approximate` | `0.13875727571288962` | 7623 ms |
| 2023-05 | `given-solution` | `SIEVE` | 98 ms |
| 2023-09 | `solved` | `"26273633422851562500"` | 142 ms |
| 2023-10 | `given-solution` | `permutation` | 100 ms |
| 2023-11 | `given-solution` | 44 步，總時間 185 | 115 ms |

教學例子全部用平面 `puzzles.tutorial-...` namespace，方便 Kiso 正確解析 sibling import。幾何例子只搜六塊，唔會為教學驗證重跑昂貴嘅完整搜尋。

## 2022-11：Pent Up Frustration 2

### 點樣唔用 Shapely

令五邊形邊長為 1，點 \(a,b\in\mathbb R^2\)，定義旋轉矩陣

\[
 R=\begin{pmatrix}\cos(3\pi/5)&-\sin(3\pi/5)\\
 \sin(3\pi/5)&\cos(3\pi/5)\end{pmatrix}.
\]

跟原碼建構 \(e=a+R(b-a)\)、\(d=e+R(a-e)\)、\(c=d+R(e-d)\)，頂點依序係 \((a,b,c,d,e)\)。`pentagon(side,x,y)` 再循環移位，令共享邊一直保留原本嘅 side 標號。`attach` 用上一塊第 \(s+1\)、\(s\) 個點作為**反向**基邊，所以新五邊形會喺共享邊另一側，而唔係疊住上一塊。

對兩個凸五邊形 \(P,Q\)，**分離軸定理（SAT）**話：佢哋唔相交，當且僅當至少一個邊法向量 \(u\) 令投影區間分開：

\[
 \max_{p\in P}p\cdot u < \min_{q\in Q}q\cdot u
 \quad\text{或反方向。}
\]

只需檢查兩個五邊形合共十條邊嘅法向量。先用 axis-aligned bounding boxes 快速排除遠離嘅情況，再做 SAT。**只碰邊／頂點都係相交**，對應 Shapely `intersects`，唔係只排除正面積重疊。

如果相交，`polygon-distance` 係零。否則對每個頂點 \(p\) 同另一多邊形每條邊 \([a,b]\)，計

\[
 t=\operatorname{clamp}_{[0,1]}
       \frac{(p-a)\cdot(b-a)}{\lVert b-a\rVert^2},\qquad
 d(p,[a,b])=\lVert p-a-t(b-a)\rVert.
\]

兩邊交換再做一次，取最小值，就係兩個凸多邊形嘅歐氏距離，唔係頂點距離近似。

### 真正搜尋、剪枝同數值界線

`initial-chain` 只建構參考題指定嘅三塊前綴：第一塊基邊 `(0,0)` 至 `(1,0)`，之後 side `1`、`4`。DFS 對每一步嘗試五條邊，排除上一條共享邊；碰撞檢查同原碼一樣針對 `polyform[:-2]`，最近兩塊由連接結構另行處理。測試額外用獨立 polygon clipping 核對**所有**塊之間都冇正面積重疊，並核對遠隔至少三塊者連接觸都冇。

每個節點都計首尾距離，所以會比較由三塊至最多十七塊嘅鏈。初始前綴距離為 1。五邊形直徑係 \(\varphi=(1+\sqrt5)/2<1.7\)，加一塊共享邊嘅五邊形最多令端點集合嘅 Hausdorff 距離改變 \(\varphi\)。若餘下 \(r\) 步而目前距離已達 \(1.7(r+1)\)，就冇可能改善目前不超過 1 嘅紀錄，可以安全剪枝。實作保留寬鬆嘅 `1.7` 界線，唔用來源較緊但冇喺原碼解釋嘅 `1.4`。

狀態保存當前最佳嘅**實際頂點同 side 序列**，冇預放已知距離。實測完整走過 **2,363,120** 個節點，`checks.exhaustive=true`，搵到約 `0.1387572757`；如果慢機撞到時間上限，會保留已搵到嘅合法鏈同 `exhaustive=false`，唔會假稱窮盡。呢度嘅窮盡只指指定三塊前綴、最多十七塊同以下浮點規則之下嘅搜尋，唔係任意起始圖形嘅形式化證明。

座標用 Float64。SAT 同 bounding-box 用 **\(10^{-9}\)** 保守接觸容差，會將極細間隙視為碰撞；距離不超過 **\(10^{-6}\)** 當作零唔列入候選，紀錄更新亦同原碼用 **\(10^{-6}\)** 改善門檻，唔追逐舍入雜訊。答案所以一直係 `:approximate`，即使 DFS 完成亦唔冒充代數精確值。邊長、轉角、獨立距離測試用 \(10^{-8}\)。

每塊只有五個頂點，SAT、距離係常數工作；每個節點要同最多 \(L\) 塊比較。粗略最壞時間 \(O(L\,4^{L-3})\)，DFS 當前路徑及最佳鏈空間 \(O(L)\)，碰撞同距離剪枝會大幅減少實際節點。

```clojure
(ns puzzles.tutorial-middle-pentagons
  (:require [puzzles.y2022m11 :as p]))

(def example (p/search 6 1000))
(def base (p/pentagon 0 (array 0 0) (array 1 0)))
(def neighbor (p/attach base 0))
(def tutorial-checks
  {:small-search-complete (:exhaustive example)
   :positive-gap (pos? (:distance example))
   :edge-touch-counts (p/intersects? base neighbor)
   :touch-distance-zero (= 0 (p/polygon-distance base neighbor))
   :no-more-than-six (<= (.-length (:pentagons example)) 6)})
```

## 2023-05：Game Night

### 由三個字盤逐層讀指令

三個盤各有 \(5\times5\) 個詞。原碼提供咗人工語義分類：第一盤衣物、第二盤動物、第三盤食物。`given-selections` 保留呢個來源輸入，唔聲稱程式識得判斷語義。

對一行五個詞，設符合指令嘅 indicator 為 \(b_0,\dots,b_4\in\{0,1\}\)。左邊係最高位：

\[
 v=\sum_{j=0}^{4}b_j2^{4-j},\qquad
 \text{字元}=\operatorname{chr}(64+v).
\]

所以 1 對應 `A`、26 對應 `Z`，**0 對應 `@`**，唔係空白或 `A`。三個盤上下串起共十五行，依次算：

1. 人工分類指示矩陣 → **`SCRABBLESUMODD@`**。
2. 對全部 75 個詞按標準英文 Scrabble 分數 \(s(w)=\sum_{c\in w}\text{points}(c)\) 計奇偶，唔係只對第一輪選中嘅詞計 → **`LONGERTHANFIVE@`**。
3. 再對全部詞用 \(|w|>5\) → **`MIDDLELETTEROF@`**。
4. 按來源指定嘅最後一行 `ASH KID QUEEN NOVEL JET`，取零起始下標 \(\lfloor |w|/2\rfloor\) 嘅字元 → **`SIEVE`**。

`middle-letter` 對偶數長度採原碼一樣嘅右中位，唔會擅自取兩個字母。所有字詞都係 ASCII 大寫，所以呢題嘅字元位置唔涉及 Unicode combining character 問題。

設全部詞總字母數為 \(C\)、詞數為 \(N=75\)，Scrabble 計分時間 \(O(C)\)，其餘各層 \(O(N)\)，資料空間 \(O(C)\)。全程係小整數同字串，冇數值容差。測試唔止檢查 `SIEVE`，亦逐一核對三句中間指令同 `QUIZ` 嘅分數 22。

```clojure
(ns puzzles.tutorial-middle-game
  (:require [puzzles.y2023m05 :as p]))

(def example (p/solve))
(def tutorial-checks
  {:given-input-labelled (= :given-solution (:status example))
   :answer-correct (= "SIEVE" (:answer example))
   :first-instruction (= "SCRABBLESUMODD@" (get-in example [:checks :selection-clue]))
   :second-instruction (= "LONGERTHANFIVE@" (get-in example [:checks :odd-score-clue]))
   :third-instruction (= "MIDDLELETTEROF@" (get-in example [:checks :length-clue]))
   :zero-is-at (= "@" (p/decode-row [false false false false false]))
   :quiz-score (= 22 (p/scrabble-score "QUIZ"))})
```

## 2023-09：Getting from A to B

### 點解唔逐個計 \(n^n\)

隱藏句每個詞嘅第一個字母重算出 `IntothenEqualsatotheb`，提示 \(n^n=a^b\)。對 \(n>1\)，令

\[
 n=\prod_p p^{m_p},\qquad h=\gcd\{m_p:m_p>0\},\qquad
 g=nh.
\]

\(a^b=n^n\) 需要 \(b\) 整除所有指數 \(nm_p\)，等價於 \(b\mid g\)。每個正除數 \(b\) 對應一個正底數 \(a\)；當 \(b\) 偶數，仲有負底數 \(-a\)。寫 \(g=2^{u_2}\prod_{p\text{ odd}}p^{u_p}\)，則表示法數目

\[
 f(n)=\#\{\text{奇除數}\}+2\#\{\text{偶除數}\}
      =(2u_2+1)\prod_{p\text{ odd}}(u_p+1).
\]

例如 \(n=4\)，\(m_2=2,h=2,g=8,u_2=3\)，所以 \(f(4)=7\)。\(n=1\) 有無限多表示法，唔係呢個有限因數計數公式嘅輸入；負指數亦唔可能令整數底數嘅冪等於 \(n^n>1\)。

### 精確搵最小值，而唔只驗證參考答案

因為 \(2023=7\cdot17\cdot17\)，程式列出所有

\[
 d=2u_2+1\mid2023
\]

同餘數 \(2023/d\) 嘅**所有有序乘法分拆**。例如餘數 \(289\) 包括 `[289]` 同 `[17,17]`，唔只考慮預先揀好嘅 `[7,17,17]`。每個奇素數槽位滿足 \(u_p=\text{factor}-1\)，最多三個槽位。

要從 \(g\) 反推 \(n\)，唔可以假設 \(h\) 嘅素因子原本一定喺 \(n\) 入面。例如 \(n=9\) 時 \(h=2\)，但 \(n\) 係奇數。實作用

\[
 e_p=v_p(h),\qquad m_p=u_p-e_p\ge0,\qquad
 h=\gcd(m_p),\qquad h=\prod_p p^{e_p}.
\]

最後一條會排除有遺漏素因子嘅配置；容許 \(m_p=0\) 正正處理咗上面嘅情況。由 \(h\le\max m_p\le\max u_p\)，只需要有限枚舉 \(1\le h\le\max u_p\)。

對固定 \(h\)，奇素數有兩類：

* 整除 \(h\) 者：素數同 \(v_p(h)\) 已經由 \(h\) 決定，要逐個安排到槽位。
* 唔整除 \(h\) 者：\(e_p=0\)，所以 \(m_p=u_p>0\)。如果用咗較大素數而有較小、未用、同樣唔整除 \(h\) 嘅素數，換過去會保留所有指數條件並減少 \(n\)。因此只需考慮最細嗰幾個可用奇素數，數量唔超過槽位數。

`assignments` 對呢個有限 pool 做無重複排列，`exact-candidate` 重驗 gcd 同完整 \(h\) 分解，先用 BigInt 算 \(n=\prod p^{m_p}\) 比較。呢個步驟補足「只揀最細三個素數」未必自行成立嘅論證。

計出最小配置

\[
 (p,m_p)=(2,2),(3,16),(5,16),\quad h=2,\quad
 (u_2,u_3,u_5)=(3,16,16),
\]

\[
 \boxed{n=2^2 3^{16}5^{16}=26273633422851562500},\qquad
 f(n)=7\cdot17\cdot17=2023.
\]

答案超過 \(2^{53}-1\)，一定要保留精確 BigInt／十進制字串。`puzzles.exact` 嘅 `add/sub/mul/div/rem` 用原生 BigInt primitive interop，避免 Kiso 一般 `+`／`*` 累積器由 Number 起步造成混型。冇浮點對數、冇數值容差；試除判斷素數嘅平方根只控制小整數試除上限，整除仍然係整數運算。

若有 \(P\) 個指數 pattern、\(U\) 係最大指數、pool 大小 \(M\)、奇素數槽位數 \(k\le3\)，候選枚舉上界 \(O(PU\,M!/(M-k)!)\)，另加試除分解同 BigInt 乘法成本。記憶體以每個小型排列列表同最大 BigInt 位數為主，唔會建造 \(n^n\)。測試另外直接用 BigInt 二分底數，核對 \(n=2,\dots,12\) 嘅所有正／負底數表示法數目，並測較細 target 嘅最小解。

```clojure
(ns puzzles.tutorial-middle-powers
  (:require [puzzles.y2023m09 :as p]))

(def example (p/smallest 7))
(def tutorial-checks
  {:four-is-minimum (= "4" (.toString (:n example)))
   :four-has-seven-representations (= 7 (p/representation-count [2]))
   :six-has-six-representations (= 6 (p/representation-count [1 1]))
   :gcd-correct (= 2 (p/gcd 2 16))
   :exact-power (= "43046721" (.toString (p/power 3 16)))})
```

## 2023-10：A Weird Tour

### 將交通工具解讀成置換

五個母音有 \(5!=120\) 種排列，對應題目嘅 120 regions。初始次序係 `aeiou`。每種交通工具恰有兩個母音，代表喺**目前排列中交換呢兩個母音嘅位置**；唔係按交通工具字母下標交換。

依次用 `plane, tour, big bus, subway, tunnel, train, boat, bike, horse, limo`，得到：

```text
aeiou → eaiou → eaiuo → eauio → euaio → ueaio
      → ueiao → ueioa → uieoa → uioea → uoiea
```

原碼人工填出各 clue 答案。實作保留完整最終詞表，並驗證每個答案按原順序濾出母音之後，恰等於當行排列：

| 行 | region | 母音序 |
|---|---|---|
| 1 | facetious | aeiou |
| 2 | gregarious | eaiou |
| 3 | reading up on | eaiuo |
| 4 | exhaustion | eauio |
| 5 | permutation | euaio |
| 6 | super mario | ueaio |
| 7 | lupe fiasco | ueiao |
| 8 | question mark | ueioa |
| 9 | businesswoman | uieoa |
| 10 | burst into tears | uioea |
| 11 | subcontinental | uoiea |

數字 tuple 係**一開始數 1**嘅下標，先刪空格再取字。對應 tuple 依序係 `[], [1,6,8], [8,9], [], [], [4], [1], [3], [11], [11], [9,12]`，抽出 `gro`、`up`、`e`、`l`、`e`、`m`、`e`、`nt`，串成 **`groupelement`**。

呢個就係第 5 行缺少嘅 clue「group element」，語義答案係 **permutation**；佢嘅母音序真係 `euaio`。第 5 行 tuple 係空，故此抽出 clue 並冇循環依賴其答案。`solve` 亦檢查所有 region 詞數係 `[1,1,3,1,1,2,2,2,1,3,1]`。

呢題冇通用字典／語言推理搜尋；`given-regions` 明確係來源人工解答。計算部分係真正重做十次 transposition、全部母音核對同字母抽取。若總字串長度為 \(C\)、總索引數為 \(I\)，時間 \(O(C+I)\)、儲存排列 \(O(5T)\)，此處 \(T=11\)。全程精確字串操作，冇數值容差。

```clojure
(ns puzzles.tutorial-middle-tour
  (:require [puzzles.y2023m10 :as p]))

(def example (p/solve))
(def tutorial-checks
  {:answer-correct (= "permutation" (:answer example))
   :clue-recomputed (= "groupelement" (get-in example [:checks :extracted-clue]))
   :every-vowel-order (get-in example [:checks :all-orders-match])
   :every-word-count (get-in example [:checks :all-word-counts-match])
   :one-based-indexing (= "gro" (p/extract "gregarious" [1 6 8]))
   :swap-by-letter (= "eaiou" (p/swap-vowels "aeiou" "plane"))})
```

## 2023-11：Knight Moves 5

### 狀態係整個高度場，唔只係棋子座標

原碼已提供 44 個 `(等待時間,目的格)`。程式移植做精確 verifier，唔係將一條已知路線當作搜尋種子；輸出 `:given-solution`，答案保留完整路線。

令棋盤高度為 \(z_i\in\mathbb Q\)、到訪次數為 \(v_i\)、目前格為 \(q\)、總時間為 \(t\)。索引 \(i=8r+c\)，`a1` 對應 \((r,c)=(7,0)\)，`h8` 係 \((0,7)\)。對角旋轉 180 度嘅格 \(q^\ast=63-q\)。初始 `a1` 已經到訪一次，唔可以漏計。

等待 \(\Delta t\) 時，先用**等待開始前**嘅高度凍結 rate：

\[
 d_i=-\mathbf1[z_i=z_q]+\mathbf1[i=q^\ast],
 \qquad
 N=\#\{i:d_i=-1\},
 \qquad
 z'_i=z_i+\frac{\Delta t}{N}d_i.
\]

注意如果對角格同當前格一樣高，兩個 indicator 會抵消，嗰格 rate 為 0，唔計入 \(N\)。唔可以簡化成「同高度嘅格數」，亦唔可以逐格更新之後再重新判斷相等，否則會改變線性演化規則。

其實可以將更新寫成 \(z'=z+(\Delta t/N)d\)：每次等待係對狀態向量加上一個固定有理方向，唔需要載入通用矩陣套件。由於下一次 rate 又依賴整個 \(z'\)，圖嘅頂點應該係完整 \((z,v,q,t)\) 狀態，唔係靜態 64 格 adjacency matrix。

### 三維騎士邊同終點條件

等待完成先判斷跳躍。由 \(q=(r,c)\) 跳至 \(q'=(r',c')\)，必須

\[
 \{\,|r'-r|,\ |c'-c|,\ |z'_{q'}-z'_q|\,\}=\{0,1,2\}.
\]

即三個座標差係 0、1、2 嘅一個排列，唔係普通平面騎士規則；垂直方向可以係 0、1 或 2。目的格跳前須 \(v_{q'}<3\)，跳後加一。驗證全程之後再要求：

* 最後位置係 `h8`；
* `h8` 到訪恰好一次；
* 每格最多三次；
* 總時間至少 180。

逐步重算得到 **44 步、總時間 185、終點 h8、全部合法**。`checks.steps` 保留每步等待時下沉格數同實際有理高度差，`checks.heights`、`checks.visits` 保留最後完整狀態，可以獨立審核，唔係只有一個寫死嘅 `true`。

### 點解要有理數

高度用約分後嘅 BigInt pair `{:numerator n :denominator d}`，其中 \(d>0\)。每次加法用

\[
 \frac ab+\frac cd=\frac{ad+bc}{bd}
\]

再用 gcd 約分；高度相等係規範化後精確相等，騎士高度差則精確比較 \(|n|=k d\)，\(k\in\{0,1,2\}\)。冇浮點誤差、冇 epsilon，亦唔會因為看似相同但舍入唔同而漏咗一整組下沉平台。

對 \(J\) 步、\(V=64\) 格，時間係 \(O(JV)\) 次有理數操作，另乘 BigInt gcd／乘法嘅位元成本。高度同 visits 工作空間 \(O(V)\)，保留逐步證據係 \(O(J)\)；測試另外用獨立 JavaScript BigInt 分數模擬器，逐步核對騎士差值、訪問次數、總時間，同最後全部 64 個精確高度。

```clojure
(ns puzzles.tutorial-middle-knight
  (:require [puzzles.y2023m11 :as p]))

(def example (p/verify p/given-moves))
(def tutorial-checks
  {:all-jumps-legal (:valid example)
   :wait-total (= 185 (:time example))
   :correct-target (= "h8" (:position example))
   :forty-four-jumps (= 44 (count (:steps example)))
   :target-visited-once (= 1 (nth (:visits example) 7))
   :all-visit-limits (every? #(<= % 3) (:visits example))
   :a1-coordinate (= [7 0] (p/coordinate "a1"))})
```
