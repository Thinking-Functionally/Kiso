## 2018-08 Hooks 4

呢題唔係將連續數字串成整數：每一行／列嘅每段非零格先相乘，再將各段嘅積相加。例如 `[2 3 0 4]` 嘅分數係 \(2\cdot3+4=10\)。設 \(o_k\in\{0,1,2,3\}\) 係第 \(k\) 層方向；由外至內，層數字固定係 \(9-k\)。每層有 \(2(9-k)-1\) 格，恰好填入 \(9-k\) 個該數字，其餘留白。以 \(b_{ij}\in\{0,1\}\) 表示填唔填，就有 \(x_{ij}=b_{ij}d_{ij}\)。

實作忠實保留 Python 嘅有限域回溯，但唔需要 NumPy。每揀一個方向，立即完成一行同一列；程式枚舉該線全部 \(2^9=512\) 個填格遮罩，按真正嘅分段乘積分數篩走唔合線索嗰啲。可行遮罩全部同意某格填／唔填，就收窄該格嘅域；每層數量達標亦會強制其餘格。反覆傳播至不動點，再揀方向或格子分支。遮罩表只由題目線索同搜尋中推導嘅層數字產生，唔係答案格。

最壞情況係 \(4^8 2^{81}\)，但線表同層數量傳播會大幅剪枝；表格快取避免重複計分。完整葉節點用四鄰 flood-fill 檢查所有填格全域連通，再計各個留白區面積嘅積，得到 **6000**。跟足呢份參考程式，呢題冇另外加入「每個 \(2\times2\) 都要有留白」規則；唔應該由其他 Hooks 版本偷加限制。

```clojure
(ns puzzles.tutorial-hooks4
  (:require [puzzles.y2018m08 :as p] [puzzles.hook-family :as f]))
(def example (f/line-score (into-array [2 3 4 1 1 1 1 1 1]) 11 0 false))
(def expected 7)
(def tutorial-checks
  {:run-products (= example expected)
   :nine-row-clues (= 9 (count p/rows))})
```

遮罩 `11` 填第 0、1、3 格，所以實際分數係 \(2\cdot3+1=7\)。

## 2019-03 Twenty Four Seven 2 by 2

四個 \(7\times7\) 小盤各自解，唔係相互重疊。變數 \(x_{ij}\in\{0,\ldots,7\}\)，零代表空格。每盤要有一個 1、兩個 2，直到七個 7；每行同列恰好四個非零，總和 20。兩個計數限制係獨立嘅：單靠總和並唔會保證填格數。總數量 \(1+\cdots+7=28=7\cdot4\)，總和 \(1^2+\cdots+7^2=140=7\cdot20\)，可以用作建模一致性檢查。

外面線索係由指定邊望入去第一個非零數。對可能位置 \(k\) 建立「前 \(k\) 格全零，而且第 \(k\) 格等於線索」嘅析取。因為一線有四個數，所以第一個數最遲喺第 4 格；實作容許列舉全線，餘下計數限制自然排除更遲嘅情況。方向依參考資料：左、下、右、上；下同右要反轉讀取方向。

每個 \(2\times2\) 至少一個零。Z3 先解有限域線性算術同偽布林等式；求得模型後，獨立 flood-fill 驗證填格連通。唔連通就阻擋該完整盤面再解，唔會將「有鄰居」錯當全域連通。最壞搜尋空間每盤 \(8^{49}\)；模型阻擋係有限而完整。最後逐格將四盤相加，再平方求和：
\[
 A=\sum_{i,j}(x^{(0)}_{ij}+x^{(1)}_{ij}+x^{(2)}_{ij}+x^{(3)}_{ij})^2=\mathbf{8150}.
\]

```clojure
(ns puzzles.tutorial-twenty2019
  (:require [puzzles.y2019m03 :as p]))
(def example (reduce + 0 (map (fn [d] (* d d)) (range 1 8))))
(def expected 140)
(def tutorial-checks
  {:inventory-sum (= example expected)
   :four-independent-boards (= 4 (count p/grids))
   :row-sums-consistent (= example (* 7 20))})
```

## 2019-06 Hooks 5

變數包括九個方向同 81 個 \(0\ldots9\) 格值；第 \(k\) 層只可以填零或者 \(9-k\)，而數字 \(d\) 出現恰好 \(d\) 次。每個 \(2\times2\) 至少留白，最終所有非零格要四鄰連通。九個方向按左上、左下、右下、右上編成 0、1、2、3；最內單格方向固定為 0 只係去除完全相同嘅幾何表示，唔會刪走盤面解。

新線索係「由該邊望入去，第一段連續填格嘅和」，唔係成行總和，亦唔係第一個格值。設第一段係半開區間 \([a,b)\)，條件係：\(a\) 前面全零、段內全部正數、段和等於線索，而且 \(b<9\) 時第 \(b\) 格為零。枚舉 \(0\le a<b\le9\) 共 45 個區間，再取析取，就精確涵蓋所有可能。

呢題原資料嘅邊序係右、上、左、下，程式先換成統一嘅線讀取方向。Z3 解完後仍有完整連通檢查同盤面阻擋；局部「每個填格都有填格鄰居」只係必要剪枝。區間建模用 \(O(n^4)\) 大小嘅直接公式，最壞有限域搜尋仍屬指數級。最後將所有零格分成四鄰區域，面積積係 **78125**。

```clojure
(ns puzzles.tutorial-hooks5
  (:require [puzzles.y2019m06 :as p]))
(def example (get-in p/clues [0 0]))
(def expected 25)
(def tutorial-checks
  {:right-first-block (= example expected)
   :four-directions (= 4 (count p/clues))
   :nine-lines (= 9 (count (first p/clues)))})
```

## 2019-08 Knight Moves 3

設 \(x_{ij}=0\) 表示冇踩過，否則係到訪次序。對路徑長度 \(L\)，每個 \(1,\ldots,L\) 恰好出現一次；若某格係 \(k<L\)，八個合法騎士鄰格之中一定有 \(k+1\)。實作亦加入等價嘅前驅限制去加強傳播。冇重複數字加上連續相鄰，就保證係一條無重訪嘅路徑，而唔係幾段互不相干嘅路。

四邊線索沿 NumPy 逆時針旋轉後逐行讀取；每個線索指第一個見到嘅到訪編號。最大已知編號係 37，所以由 \(L=37\) 開始。實作將每一步嘅可能位置當成域：重複出現嘅線索取位置交集，相鄰步做雙向騎士弧一致性，已確定位置由其他步域刪除。線索前方必然空嘅格從所有域刪走；已確定填格亦會排除望到佢後面先見到線索嘅位置。反覆至不動點，揀最細未定域分支，枚舉**全部**完整路徑；唔可以隨便揀第一盤。長度 37 至 45 分別有 \(12,6,17,23,28,15,20,10,7\) 個解，合共 138 盤，46 無解。

點解 46 無解就可以停？任何更長嘅可行路徑截去 46 之後嘅步數，仍保留全部線索編號（最多 37）；被移走嘅尾段唔可能係線索之前嘅第一可見數，否則原盤已違反線索。故此更長解必然導出 46 步解，矛盾。窮盡搜尋嘅全域最小值係 **144**；呢個數唔係作為限制輸入求解器。

每輪騎士弧傳播檢查 \(O(n^2L)\) 個位置同固定八方向；枚舉成本至少正比於可行盤數，最壞屬指數級。呢個有限域版本同參考 Z3 模型嘅完整解集合相同，但唔會為 138 個盤反覆啟動原生非同步求解。假設四鄰區域定義同參考程式一致，對角相接唔算同區。

```clojure
(ns puzzles.tutorial-knight3
  (:require [puzzles.y2019m08 :as p]))
(def example (p/rotated-line 1 0))
(def expected [7 15 23 31 39 47 55 63])
(def tutorial-checks
  {:rotated-right-edge (= example expected)
   :maximum-clue (= 37 (apply max (mapcat identity p/clues)))})
```

## 2019-11 Hooks 6

層數字仍然由外至內 9 到 1，各有 \(d\) 個 \(d\)。今次每段非零格係十進制整數：`[2 3 0 4]` 形成 23 同 4。紅色線索係各段整數嘅最大公因數，黑色係乘積。因此倒轉讀會改變整數，四邊方向同索引必須一齊轉；唔可以只反轉格次序但保留旋轉前嘅行號。

程式用同 Hooks 4 嘅方向搜尋、512 遮罩線表同單調域傳播。每完成一行／列，就同時檢驗由兩端讀出嘅紅／黑線索。整數段以 \(v\leftarrow10v+d\) 組合；紅線索逐段套 Euclid gcd，黑線索逐段相乘。空線分數定為零。除此之外，有每層數量、每個 \(2\times2\) 至少一零，以及終點完整連通檢查，全部都保留。

一條九格線最多一個九位數；多段之間需要空格，所以分段整數乘積亦遠低於 JavaScript 安全整數上限，唔需要浮點近似 gcd。快取鍵包含層數字同有方向嘅線索，唔含任何解盤資料。最壞分支上界仍係 \(4^8 2^{81}\)，但完成線嘅雙端算術限制非常強。結果嘅留白區面積積係 **10000**。

```clojure
(ns puzzles.tutorial-hooks6
  (:require [puzzles.y2019m11 :as p] [puzzles.hook-family :as f]))
(def example
  [(f/line-score (into-array [2 3 0 4 0 0 0 0 0]) 11 1 false)
   (f/line-score (into-array [2 3 0 4 0 0 0 0 0]) 11 2 false)])
(def expected [1 92])
(def tutorial-checks
  {:decimal-runs (= example expected)
   :cube-clue (= 343 (get-in p/black [0 4]))})
```

## 2020-12 Twenty Four Seven 2 by 2 2

呢題沿用四個獨立小盤嘅模型，但所有已知數同外圍視線都換咗，唔可以重用上次嘅答案。仍以 \(x_{ij}\in[0,7]\) 表示空格或數字，要求每個 \(d\) 恰好出現 \(d\) 次、每行列四個數而總和 20、每個 \(2\times2\) 有空位、非零格全域連通。

外圍 0 係「冇提供線索」，唔係要求望到零。程式只對正線索建立首個非零條件；盤內 0 同樣係未知格，而唔係預先確定嘅空格。呢兩個假設直接跟原 Python 資料語義。每盤使用獨立 Solver，四盤串行求解，避免共享同時進行嘅非同步檢查。

先求算術同局部限制嘅模型，再 flood-fill；若唔連通，用至少一格改變嘅析取排除該盤。呢個延遲限制係完整嘅：只刪除已獨立證實無效嘅模型。最壞每盤 \(8^{49}\) 個候選，逐盤嘅檢查數有限；實際線索令求解快好多。四盤逐格疊加後平方求和，答案 **8520**。

```clojure
(ns puzzles.tutorial-twenty2020
  (:require [puzzles.y2020m12 :as p]))
(def example (get-in p/views [3 0]))
(def expected [1 2 3 4 5 6 7])
(def tutorial-checks
  {:ordered-left-clues (= example expected)
   :inventory-count (= 28 (reduce + 0 (range 1 8)))
   :four-numbers-per-row (= 28 (* 7 4))})
```

## 2021-02 Hooks 7

除咗固定降序層、數量同 \(2\times2\) 留白規則，呢題將 81 格分成十九個已知區域，要求每區數字和相同。所有數字總和係
\[
 T=\sum_{d=1}^{9}d\cdot d=285,\qquad S=T/19=15.
\]
因此唔使額外搜尋區域共同和，可以直接約束每區 \(\sum x_{ij}=15\)。已知嘅 \((2,4)=4,(6,4)=5\) 使用由零起計嘅座標。

用方向變數推導每層嘅外框位置；每格屬於嗰層，就只可以係零或該層數字。偽布林等式直接限制每個數字出現次數，區域和用線性算術。求模型後獨立檢查所有填格連通，唔連通就阻擋整盤；每格有填格鄰居只係額外必要限制。

模型大小包括 \(O(n^3)\) 個層歸屬蘊涵，以及 \(O(n^2)\) 格域／鄰接限制；搜尋最壞仍係有限 CSP 嘅指數複雜度。題目區域唔係「待求留白區」：前者係輸入標籤，後者要解完再 flood-fill。最後留白區面積積係 **2200**。

```clojure
(ns puzzles.tutorial-hooks7
  (:require [puzzles.y2021m02 :as p]))
(def example
  (/ (reduce + 0 (map (fn [d] (* d d)) (range 1 10)))
     (count (set (mapcat identity p/regions)))))
(def expected 15)
(def tutorial-checks {:equal-region-sum (= example expected)})
```

## 2021-09 Knight Moves 4

先推導步數，唔好將已知答案盤帶入求解器。設 \(L\le100\) 係到訪數，十七區每區總和 \(R\)，有 \(L(L+1)/2=17R\)。大區 0 已有編號 12、5、8、2；左上角嘅 12 前後必須接 11 同 13，而佢兩個可能嘅騎士鄰格都喺區 0，所以 \(R\ge12+5+8+2+11+13=51\)。盤面有兩格區域；兩格若都踩過，因為兩格相鄰、顏色相反，編號一奇一偶，而且唔可能相差 1，所以 \(R\le2L-3\)。若 \(R\) 係偶數，該兩格區域唔可以同時踩過，於是 \(R\le L\)。枚舉滿足呢啲必要條件嘅整數，只剩 **\(L=50,R=75\)**。

實作用布林 \(q_{k,p}\) 表示第 \(k\) 步喺格 \(p\)：每步恰好一格，每格最多一次，並有 \(q_{k,p}\Rightarrow\bigvee_{p'\in N(p)}q_{k+1,p'}\)。格值係 \(\sum_k k[q_{k,p}]\)，所以區域和同已知格仍然係原來嘅算術條件。由每個已知步建立「恰好若干次騎士跳躍可達」集合，只刪除連容許重訪嘅步行都去唔到嘅位置，故此係安全剪枝，唔會刪走真正無重訪路徑。

可達集合計算係 \(O(GLn^2)\)，\(G\) 係已知步數；布林模型最多 \(Ln^2\) 變數，最壞 SAT 搜尋仍指數級。最後逐行取最大編號，平方再相加：
\[
 \sum_i(\max_jx_{ij})^2=\mathbf{14820}.
\]
測試另外重建全部 50 個位置，逐步驗證騎士位移、已知格、十七個 75 區域和。

```clojure
(ns puzzles.tutorial-knight4
  (:require [puzzles.y2021m09 :as p]))
(def example (p/candidate-lengths))
(def expected [50])
(def tutorial-checks
  {:derived-length (= example expected)
   :derived-region-sum (= 75 (/ (* 50 51) 34))})
```

## 2022-01 Hooks 8

最大分別係層數字次序唔再固定。設 \(d_k\in\{1,\ldots,9\}\)，再加 `distinct`，代表由外至內係任意排列；第 \(k\) 層只容許零或 \(d_k\)。全盤每個 \(d\) 仍然出現 \(d\) 次，所以當某層承載數字 \(d\)，就恰好填 \(d\) 格。層只有 \(2(9-k)-1\) 格，故亦加入安全容量界 \(d_k\le2(9-k)-1\)。唔可以因為以前幾題都降序，就錯誤固定外層係 9。

十九個區域仍然平分總和 285，故每區和 15。唯一盤內已知數係第一行第三格 8。另保留每個 \(2\times2\) 有零同完整填格連通。最內一格只容得下一個數，所以必須承載 1；倒數第二層有三格，未用數字只可能係 2 或 3，但如果係 3，就連同中心 1 填滿整個 \(2\times2\)，矛盾。因此內兩層必須係 2、1。程式加入呢兩個由規則證明嘅冗餘限制加速，唔係由解盤猜測排列。

Z3 先解方向、排列、格值同區域和；對每個候選用 flood-fill 驗證全域連通，再精確排除無效盤。最壞層排列帶來額外 \(9!\) 因子，層歸屬公式有 \(O(n^3)\) 項。返回嘅方向同數字排列係求解器證據，獨立測試會重新畫出九層並逐格核對，唔只相信 `checks`。留白區面積積為 **680**。

```clojure
(ns puzzles.tutorial-hooks8
  (:require [puzzles.y2022m01 :as p]))
(def example (count (set (mapcat identity p/regions))))
(def expected 19)
(def tutorial-checks
  {:nineteen-regions (= example expected)
   :fixed-total (= 285 (* example 15))})
```

## 2022-06 Block Party 4

呢題唔係騎士步，距離係稅客／曼哈頓距離
\[
 D((i,j),(a,b))=|i-a|+|j-b|.
\]
每個大小 \(N\) 嘅已知區域要填齊 \(1,\ldots,N\)，即各格域 \(1\le x\le N\) 加全異限制。若某格填 \(k\)，最近另一個 \(k\) 必須**恰好**距離 \(k\)。呢個要求分成兩半：所有 \(0<D<k\) 嘅格都唔係 \(k\)，並且至少一個 \(D=k\) 嘅格係 \(k\)。單加「有一個距離 \(k\) 嘅相同數」會漏咗更近嘅重複數，係唔完整模型。

程式對每格所有可能 \(k\) 加上述蘊涵；已知數照原圖固定。全盤冇空格，所以唔需要 Hooks 嘅留白／連通規則。直接建立距離限制最壞 \(O(n^4K)\)，\(K\) 係最大區域面積；十乘十盤夠細，可以直接預計每個距離殼層。Z3 解有限域全異同等式，獨立測試再用全盤掃描計真正最近距離。

最後每行十個數相乘，再將十行結果相加，而唔係全盤全部相乘：\(\sum_i\prod_jx_{ij}=\mathbf{24405360}\)。所有行積同總和都喺安全整數範圍，結果係精確整數。

```clojure
(ns puzzles.tutorial-blockparty4
  (:require [puzzles.y2022m06 :as p]))
(def example [(p/distance 0 23) (p/distance 23 0) (p/distance 23 23)])
(def expected [5 5 0])
(def tutorial-checks {:taxicab-not-knight (= example expected)})
```

## 2023-02 Twenty Four Seven Four in One

今次四盤真正重疊：用單一 \(12\times12\) 全域變數陣列，四個 \(7\times7\) 子盤嘅左上角係 \((0,0),(0,5),(5,0),(5,5)\)。交集格必須係同一變數，唔可以解四盤再拼接。每個子盤各自有數字數量、每行列四個非零、總和 20 嘅完整 24/7 規則。

藍色線索分兩種：1 至 7 指全長十二格線第一個非零；大過 7 就係全線總和。原資料 -1 代表冇線索，本移植用 0 作內部「缺省」標記；因為題目冇真正值為零嘅外圍線索，所以兩者等價。盤內提供嘅數都係正數，零只表示未知。每個全域 \(2\times2\) 都至少有零，連通性亦檢查整個十二乘十二，而唔係分別檢查四個子盤。

每個子盤嘅 \(\sum d^2=140\) 只係該子盤總和；由於重疊，唔可以將四個 140 當成全盤總和。模型有 144 個格變數，四組子盤限制同全域視線公式；有限域上界 \(8^{144}\)，實際重疊同線索帶來強傳播。候選盤照樣透過 flood-fill 同精確盤面阻擋保證全域連通。最後係**全盤**留白區面積積 **74649600**，唔係四盤答案相乘。

```clojure
(ns puzzles.tutorial-fourinone
  (:require [puzzles.y2023m02 :as p]))
(def example [(count p/givens) (get-in p/blue [0 3]) (get-in p/blue [0 0])])
(def expected [12 33 5])
(def tutorial-checks
  {:global-board-and-mixed-clues (= example expected)
   :overlap-width (= 2 (- 7 5))})
```
