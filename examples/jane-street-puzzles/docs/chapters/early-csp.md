# 早期格仔謎題：由規則到可驗證搜尋

呢十題全部用真正 ClojureScript 建模同搜尋，唔係載入答案格。`solve` 係零參數函數，回傳 Promise；完成後得到含 `:status :solved`、`:answer` 同 `:grid` 嘅 map。以下小例子刻意唔重跑大型 SMT 搜尋：佢哋示範實際公開 API、核對中間量，而完整求解同獨立規則驗證由 `node --test test/early-csp.test.mjs` 預設全部執行，唔需要 opt-in 環境變數。

座標全部由零開始。`x[i,j]=0` 表示空格；有數字嘅格就係正整數。基數限制用原生偽布林等式 `PbEq`，即係 \(\sum_i [P_i]=k\)，唔使展開成大量整數加法。陣列互通一律先 `vec` 再 `into-array`，避免惰性序列喺 Kiso 變成空 JS array。

## 2015-08 Number Cross 2

呢題唔係普通「所有線索都係和」嘅 crossnumber。同一條線索 \(t\)，一段連續白格 \(d_1,\ldots,d_\ell\) 只要滿足
\[
  \sum d_i=t\quad\text{或者}\quad\prod d_i=t
\]
就得；唔需要標明係邊一種，亦唔限制兩種恰好一種成立。黑格必須係零，白格範圍係 1 至 9。圖上正整數係線索編號，唔係已填數字。

`run-cells` 由起點一直行，遇黑格或者邊界先停。`across` 同 `down` 分開查，避免將只有一個方向嘅編號誤加第二條限制。乘積分支唔用非線性整數乘法：逐個嘗試整除剩餘目標嘅數字，將 \(t\) 換成 \(t/d\)，最後要求剩餘值為 1。呢個遞迴恰好列出所有合法因數序列；同線性和分支取 OR 就係原規則。

如果段長為 \(\ell\)，未剪枝枚舉上限係 \(9^\ell\)；整除剪枝令實際分支細好多。全盤用 SMT 同時處理交叉格，無貪心假設。求解後答案係全部格嘅總和，實際結果 276；呢個數唔係輸入限制。

```clojure
(ns puzzles.tutorial-early-number-cross
  (:require [puzzles.y2015m08 :as p]))
(def worked-run (p/run-cells 3 0 0 1))
(def tutorial-checks
  {:seven-white-cells (= 7 (count worked-run))
   :first-cell (= 27 (first worked-run))
   :across-target (= 42 (get p/across 14))
   :black-stops-run (= 3 (count (p/run-cells 6 0 0 1)))})
```

## 2016-03 Knight Moves

設 \(x_p\in\{0,\ldots,28\}\)。每個步數 1 至 28 恰好出現一次，四個原題提示位置固定。非零而唔係 28 嘅格，必須有一個馬步鄰格等於自己加一；因為每個步數只出現一次，「存在下一步」已經保證下一步唯一。橫直差嘅絕對值必須係 \(\{1,2\}\)，唔可以普通相鄰格代替。

每行每列數字總和等於外側標籤。旋轉限制只限制**佔用形狀**：一個格非空，逆時針轉九十度後嘅格亦非空，唔要求兩格數字相同。有限四次旋轉構成循環，所以單向蘊含已經令四格佔用狀態相同。

為咗加快搜尋，`knight-domains` 先由原題提示建立每步可達位置，再反覆刪除冇前步／後步支援嘅位置。呢個係安全嘅弧一致性剪枝，唔會加入已知答案。粗略成本係 \(O(LN^2)\) 個位置配對，最壞要反覆刪除 \(LN\) 次；SMT 搜尋仍可能指數級。

最後逐行逐列將空格當乘積單位 1，取最大乘積，實際係 19675656。總標籤必須等於 \(1+\cdots+28=406\)，係一個好用嘅輸入自檢。

```clojure
(ns puzzles.tutorial-early-knight-one
  (:require [puzzles.y2016m03 :as p]
            [puzzles.early-csp :as e]))
(def tutorial-checks
  {:row-total (= 406 (reduce + 0 p/row-labels))
   :column-total (= 406 (reduce + 0 p/col-labels))
   :corner-knight-moves (= [10 17] (e/knight-neighbours 8 0))
   :empty-product-unit (= 1 (p/answer [[0 0 0 0 0 0 0 0]
                                      [0 0 0 0 0 0 0 0]
                                      [0 0 0 0 0 0 0 0]
                                      [0 0 0 0 0 0 0 0]
                                      [0 0 0 0 0 0 0 0]
                                      [0 0 0 0 0 0 0 0]
                                      [0 0 0 0 0 0 0 0]
                                      [0 0 0 0 0 0 0 0]]))})
```

## 2016-05 Hooks 2

九層 L 形鉤逐層剝去一行一列。第 \(k\) 層由零起計，唯一可填嘅數字係 \(9-k\)，但可以留空。每個數字 \(d\) 全盤恰好有 \(d\) 個，所以共 45 個填格、總和 \(1^2+\cdots+9^2=285\)。

每層方向 \(o_k\in\{0,1,2,3\}\)。0、3 取頂行；0、1 取左列。之前取咗幾多頂行同左列，就決定目前剩餘正方形左上角。呢個表示法涵蓋四個角嘅所有鉤，而且層與層唔重疊、合埋覆蓋全盤。**本題 Python 來源冇全盤連通或者每個 2×2 要空格嘅限制，呢度亦唔額外加入。**

實作用更快嘅完整剝鉤搜尋，而唔係將所有方向留畀 SMT。剝數字 \(d\) 嗰層時，將被移除嘅行列已經唔會再被內層填，所以佢哋剩餘和必須分別係 \(dA,dB\)。鉤恰好填 \(d\) 格，故角格是否有數嘅指示值必須係 \(A+B-d\in\{0,1\}\)。枚舉兩條臂上所有指定數量嘅子集，扣除對尚未移除行列嘅貢獻，再遞迴內層。負剩餘和、或者大於內層每格最大值乘格數嘅分支即刻排除。呢啲全部係必要條件剪枝，冇預放解格；枚舉覆蓋全部可能。最壞分支由各層二項係數乘積決定，仍係指數級，但比通用 SMT 快得多。

答案唔係任意一條行乘積，而係每行每列恰取一格嘅最大乘積。令 \(F(S)\) 為已用列集合 \(S\) 嘅最佳值，下一行係 \(|S|\)：
\[
 F(S\cup\{j\})=\max(F(S\cup\{j\}),F(S)x_{|S|,j}).
\]
初值 \(F(\varnothing)=1\)。所有值非負，保留較大部分乘積唔會錯過最優延伸。動態規劃時間 \(O(n2^n)\)、空間 \(O(2^n)\)，唔使跑 \(n!\) 個排列。實際最大值係 17418240。

```clojure
(ns puzzles.tutorial-early-hooks-two
  (:require [puzzles.y2016m05 :as p]
            [puzzles.early-csp :as e]))
(def tutorial-checks
  {:row-total (= 285 (reduce + 0 p/row-labels))
   :column-total (= 285 (reduce + 0 p/col-labels))
   :transversal-not-row-product (= 56 (e/assignment-product [[1 8] [7 2]]))
   :zero-row-forces-zero (= 0 (e/assignment-product [[0 0] [2 3]]))})
```

## 2017-04 Knight Moves 2

呢次棋盤係 10×10，十二個不規則區域。設總步數 \(m\)，每行每列同樣多個填格 \(a\)，每區同樣多個填格 \(b\)。所以 \(m=10a=12b\)。提示包括第 49 步，而最細區只有五格，故 \(49\le m\le12\cdot5=60\)。10 同 12 嘅最小公倍數係 60，唯一可能係 \(m=60,a=6,b=5\)。

據此令步數 1 至 60 各出現一次，每行每列恰六個非零，每區恰五個非零。每次馬步仲必須跨區；`knight-path` 過濾掉同區嘅馬步候選，並固定全部原題提示。唯一性加相鄰步限制保證係一條完整有序路徑，唔會變成幾條互不相干嘅路。

答案取**空格**四連通分量面積乘積。唔可以用八連通，斜角接觸唔算連接；亦唔可以將區域分隔線當成空格嘅牆。以 DFS/BFS 算每個空分量只要 \(O(100)\) 時間同空間；路徑 SMT 搜尋最壞仍係指數級。完整搜尋結果為 17280。

```clojure
(ns puzzles.tutorial-early-knight-two
  (:require [puzzles.y2017m04 :as p]
            [puzzles.early-csp :as e]))
(def tutorial-checks
  {:ten-rows (= 10 (count p/regions))
   :smallest-region-five (= 5 (apply min (map (fn [r] (count (e/region-cells p/regions r))) (range 12))))
   :uniform-total (= (* 10 6) (* 12 5) 60)
   :diagonal-empty-cells-separate (= [1 1] (e/areas [[0 1] [1 0]]))})
```

## 2017-11 Block Party

每個區有 \(N\) 格，就必須填齊 \(1,\ldots,N\)。建模時加 `Distinct` 同上下界，兩者合埋正好係一個排列，唔使枚舉 \(N!\) 種順序。

最容易誤讀嘅係「最近相同數字距離」。只睇同一行或者同一列，**唔係**曼哈頓距離嘅菱形。如果格 \(p\) 填 \(k\)，則同軸距離 \(1,\ldots,k-1\) 所有格都唔可以係 \(k\)，而同軸距離恰好 \(k\) 至少有一個 \(k\)。呢兩條合埋先保證最近距離恰係 \(k\)。唔需要四個方向全部都有，亦唔只檢查同一區。

單格區只能填 1，但仍然要滿足距離規則；四個印好嘅數字亦必須固定。81 格逐一對候選值加限制，直接掃描格對成本約 \(O(N_{\max}n^4)\)，之後由有限域 SMT 解全盤。

答案計法特別：每個區逐行抽出屬於該區嘅數字，由左至右串成十進制數；同一區取最大，再將各區最大值相加。中間隔咗其他區嘅格亦只係略過，唔會當零插入。實際結果 6647。

```clojure
(ns puzzles.tutorial-early-block-one
  (:require [puzzles.y2017m11 :as p]
            [puzzles.early-csp :as e]))
(def tutorial-checks
  {:single-cell-region (= [2] (e/region-cells p/regions 22))
   :axial-distance (= 3 (e/nearest-distance 9 0 3))
   :diagonal-excluded (> (e/nearest-distance 9 0 10) 9)
   :concatenation (= 12 (e/block-answer [[0 0] [1 1]] [[1 2] [0 0]]))})
```

## 2018-02 Hooks 3

鉤幾何同 2016-05 一樣：第 \(k\) 層填 \(9-k\)，每個 \(d\) 有 \(d\) 個。但今次外側提示唔係和，而係由某個方向見到嘅**頭兩個非零數字乘積**。程式方向同來源完全一致：第 0 側由下向上睇列，第 1 側由左向右睇行，第 2 側由上向下睇列，第 3 側由右向左睇行。零提示表示冇限制。

為一條線枚舉首兩個非零位置 \(k<\ell\)：要求 \(k\) 之前、\(k\) 同 \(\ell\) 中間全部為零，再枚舉 \(ab=t\) 嘅非零因數對。後面其他格唔受呢條提示影響。每線位置對最多 \(\binom92=36\)，每對因數最多九種；呢個係精確析取，唔係近似。

每個 2×2 至少有一個空格。所有非空格必須四連通：為每個填格配置有限非負階數，除唯一數字 1 嘅根以外，必須有一個較低階數嘅填格鄰居。嚴格下降必定抵達根，排除孤島；反過來，連通圖沿根距離賦值就滿足，所以唔會誤刪解。

最後將空分量面積相乘，搜尋結果 20736。原始方向數組有 \(4^9\) 種表示、格子仍有填空選擇，最壞係指數搜尋；幾何同可見性提供強剪枝。

```clojure
(ns puzzles.tutorial-early-hooks-three
  (:require [puzzles.y2018m02 :as p]
            [puzzles.early-csp :as e]))
(def tutorial-checks
  {:bottom-column-start (= 73 (first (get-in (p/side-lines (vec (range 81))) [0 1])))
   :left-row-start (= 9 (first (get-in (p/side-lines (vec (range 81))) [1 1])))
   :first-product-clue (= 49 (get-in p/clues [0 1]))
   :filled-diagonal-not-connected (not (e/connected? [[1 0] [0 1]]))})
```

## 2018-06 Twenty Four Seven

設每格 \(x\in\{0,\ldots,7\}\)，零係空。全盤一個 1、兩個 2……七個 7，共 \(1+\cdots+7=28\) 個非空格；數字總和 \(1^2+\cdots+7^2=140\)。每行每列恰四個非空而且和為 20，兩邊總數同總和都一致：\(7\cdot4=28,7\cdot20=140\)。

呢啲總量一致只係必要條件，唔可以代替逐行逐列限制。模型仲固定全部原題提示、要求每個 2×2 有空格、以及所有填格四連通。連通性同上題一樣用嚴格下降階數，以唯一嘅 1 作根。有限階數上界取格數 49 已足夠，因為最長簡單根路徑唔會超過 48 條邊。

Python 來源冇明寫每格上下界，但其餘數量限制同每行四格合計已迫使所有非零格都係 1 至 7；喺移植明寫範圍係等價嘅安全加強，唔係改題。空分量用四連通，面積乘積得到 240。

每格八種初始選擇，粗上界 \(8^{49}\)；偽布林基數同線性和大幅壓低搜尋樹。回傳格之後，測試會重新計數、和、2×2 同連通性，唔會只信求解器狀態。

```clojure
(ns puzzles.tutorial-early-twenty-four-seven
  (:require [puzzles.y2018m06 :as p]
            [puzzles.early-csp :as e]))
(def tutorial-checks
  {:board-size (= 7 (count p/clues))
   :occupied-total (= 28 (reduce + 0 (range 1 8)))
   :digit-total (= 140 (reduce + 0 (map (fn [d] (* d d)) (range 1 8))))
   :line-total (= 140 (* 7 20))
   :four-connected-path (e/connected? [[1 1] [0 1]])})
```

## 2018-12 Block Party 2

本題係最小化，唔係上一題嘅最近同值距離。十五個三格區要填 \(\{a,b,ab\}\)，其中 \(2\le a<b\le6\)；最後四格區額外包含 1。每行、每列、每區數字互異，相鄰兩格唔可以同時係各自區域最大值。依照參考實作嘅有限因數範圍（候選上界 7、排除 0 同 1），求各區最大值之和最小。

先忽略幾何做下界。令 \(c_{ab}\) 表示使用因數對 \((a,b)\) 嘅區域數，\(\sum c_{ab}=16\)。每個值 \(v\) 喺七行最多出現七次，所以
\[
 \sum_{a,b:\,v\in\{a,b,ab\}}c_{ab}\le7.
\]
最小化 \(\sum ab\,c_{ab}\)。呢個整數規劃係原盤嘅放鬆：任何合法格必然產生合法計數，因此最佳值係下界，唔係憑直覺估計。

第二階段將**求出嚟**嘅各因數對數量帶入全盤 SMT；每區用六種（三格）或者二十四種（四格）排列嘅布林選項，精確填齊嗰組數。每區恰選一項、每種因數對選指定次數；同一行或者列出現同一值嘅所有選項合計最多選一項。每格是否區最大值亦由選項直接得出，再禁止相鄰兩格同時為最大。呢個純布林基數表示比混合整數表更容易傳播。

放鬆問題可能有幾個同分計數方案；第一個未必排到實際格。所以如果全盤證明該方案不可行，程式只排除嗰一組計數，再優化下一組，唔會將 UNSAT 誤當成原題無解。呢個有限迭代最多試 257 組，超額或者超時會明確拋錯，唔會冒充已解。實際下界同合法格得分都係 210，所以喺上述來源因數範圍內已證全域最優。回傳 `:lower-bound`、`:pair-counts` 同 `:rejected-histograms` 作證據，唔會將 210 直接當已知答案。

下界只有十種因數對計數；上界有 49 個有限域變數，兩段最壞都係組合搜尋。求解預算分別 120 秒同 240 秒；實際可能因機器負載不同而變動。

```clojure
(ns puzzles.tutorial-early-block-two
  (:require [puzzles.y2018m12 :as p]
            [puzzles.early-csp :as e]))
(def tutorial-checks
  {:ten-factor-pairs (= 10 (count p/pairs))
   :sixteen-regions (= 16 (inc (apply max (mapcat identity p/regions))))
   :one-four-cell-region (= 4 (count (e/region-cells p/regions 15)))
   :all-other-regions-three (every? (fn [r] (= 3 (count (e/region-cells p/regions r)))) (range 15))})
```

## 2019-04 Remote Sudoku

呢題最重要係：印咗 \(d\) 嘅格**唔係**已填 \(d\)。佢表示由嗰格向上、下、左、右走恰好 \(d\) 格，至少有一個仍喺盤內嘅位置填 \(d\)。越界候選要刪除；唔要求所有有效方向都係 \(d\)，亦唔要求中途經過嘅格有任何特性。

變數係 81 個 1 至 9 整數，九行、九列同九個 3×3 宮各用 `Distinct`。對每個非零提示取上述候選等式嘅 OR。呢套限制正好係遠端提示同普通數獨合取，唔會誤固定提示所在格，所以重複印出相同提示亦冇問題。

答案係**原提示位置**上求解數字嘅平方和：\(\sum_{p:\,g_p>0}x_p^2\)，唔係遠端符合位置嘅平方和，亦唔係印出數字嘅平方和。完整搜尋得 1105。

每提示最多四個候選，建模線性於提示數；一般數獨搜尋仍可能指數級。`box` 可獨立檢查宮索引，避免將三行誤當一宮。測試會直接遍歷幾何距離重新核對全部遠端提示。

```clojure
(ns puzzles.tutorial-early-remote-sudoku
  (:require [puzzles.y2019m04 :as p]))
(def tutorial-checks
  {:top-left-box-indices (= [0 1 2 9 10 11 18 19 20] (vec (p/box (vec (range 81)) 0 0)))
   :bottom-right-box-start (= 60 (first (p/box (vec (range 81)) 2 2)))
   :remote-not-fixed (= 2 (get-in p/clues [0 0]))
   :nine-rows (= 9 (count p/clues))})
```

## 2019-09 Block Party 3

呢題沿用 2017-11 嘅精確規則，但換咗二十區嘅新地圖同七個固定提示，唔可以將上一題解或者區大小套過嚟。例如今次區 2 有八格，所以必須包含 1 至 8；區 4 同區 6 各一格，必須係 1，仍受最近同值限制。

對每區加 1 至區大小嘅值域同 `Distinct`。對每格每個可能 \(k\)，如果格填 \(k\)，就禁止所有同軸距離少於 \(k\) 嘅 \(k\)，同時要求距離恰 \(k\) 嘅四個可能方向之中至少一個亦係 \(k\)。斜格一律唔參與。邊界冇有效候選時，該 \(k\) 自然被排除；呢個處理唔需要額外特判角落。

建模沿用同一個 `block-model`，但所有資料都由本題 `regions` 同 `clues` 傳入。共用演算法唔等於共用答案。逐格掃描候選值同全盤同軸位置，粗略成本 \(O(N_{\max}n^4)\)，有限域求解最壞指數級。

輸出同上一個 Block Party 一樣：各區各行抽取數字後十進制串接，取該區最大，最後求和。實際答案 6092。獨立測試直接算最近相同數字距離，再重新串接答案，唔只檢查預期總和。

```clojure
(ns puzzles.tutorial-early-block-three
  (:require [puzzles.y2019m09 :as p]
            [puzzles.early-csp :as e]))
(def tutorial-checks
  {:region-two-eight-cells (= 8 (count (e/region-cells p/regions 2)))
   :singleton-four (= [5] (e/region-cells p/regions 4))
   :singleton-six (= [7] (e/region-cells p/regions 6))
   :given-distance-four (= 4 (get-in p/clues [6 7]))})
```
