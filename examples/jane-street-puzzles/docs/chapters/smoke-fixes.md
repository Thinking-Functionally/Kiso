## 2023-03 Robot Long Jump：有零分原子嘅閾值博弈

機械人每次抽獨立均勻 \(U[0,1]\) 增量；累積位置未到閾值
\(\lambda\) 就等，到咗就跳。超過可起跳範圍會得零分。因此分數
\(S_\lambda\) 唔係純連續分佈：零分有正概率
\[
a_\lambda=P(S_\lambda=0)=1+(\lambda-1)e^\lambda.
\]
`cdf(lambda, s)` 計 \(F_\lambda(s)\)，`density(lambda, s)` 只計正分部分，
唔包括零分嘅原子。對 \(0\leq\lambda<1\)，密度係
\[
f_\lambda(s)=e^\lambda
\begin{cases}
0&s<\lambda,\\
s-\lambda&\lambda\leq s<1,\\
1-\lambda&1\leq s<1+\lambda,\\
2-s&1+\lambda\leq s<2,\\
0&s\geq2.
\end{cases}
\]
所以必須檢查 \(a_\lambda+\int_\lambda^2f_\lambda(s)\,ds=1\)，
唔可以淨係將密度當成總概率一。

兩個機械人都零分就重新開始。固定對手用 \(\mu\)，自己用 \(\lambda\)
嘅最終勝率因此係
\[
p(\lambda,\mu)=
\frac{(1-a_\lambda)a_\mu+
\int_0^2 f_\lambda(s)(F_\mu(s)-a_\mu)\,ds}
{1-a_\lambda a_\mu}.
\]
分母就係將雙零分重賽嘅幾何級數加返埋。正分相同嘅概率係零，
所以對稱策略一定滿足 \(p(\lambda,\lambda)=1/2\)。

實作將積分喺 `0, lambda, mu, 1, 1+lambda, 1+mu, 2` 排序去重後分段。
每段被積函數最多三次多項式，八小段 Simpson 法喺精確算術下可以積準。
Kiso 呢個版本嘅三參數 `partition` 唔支援步長；以前
`(partition 2 1 cuts)` 會靜靜地丟失全部積分。依家改用
`(map vector cuts (rest cuts))`，真正逐段計，唔係調常數補答案。

對稱候選策略由
\(\partial p(\lambda,\mu)/\partial\lambda|_{\mu=\lambda}=0\)
決定。`gradient(lambda)` 用步長 \(10^{-5}\) 中央差分，
`solve()` 喺 `[0.3,0.6]` 二分求根，返回：

* `checks.threshold` 約 **0.416195355**；
* `answer`，即零分概率，約 **0.114845886**；
* `checks.symmetric-win` 約 **0.5**，`checks.stationarity` 接近零；
* `checks.normalization` 約 **1**。

呢個係數值近似均衡候選，**唔係所有可能策略嘅全局 Nash 均衡證明**。
測試會固定對手閾值，真係改自己嘅閾值做正負擾動，亦會掃描
`0,0.01,...,1` 嘅單方偏離；唔會將兩邊同時改動而誤稱最佳反應。
有限網格同局部差分仍然唔等於連續域全局證明。

可直接用 Node 執行已編譯嘅 ClojureScript API：

```js
import { cljToJs } from '@thinking-functionally/kiso/runtime';
import { cdf, density, win, gradient, solve } from './dist/puzzles/y2023m03.js';
const result = cljToJs(solve());
console.log(result, win(0.4, 0.4), cdf(result.checks.threshold, 0));
```

以下直接用 ClojureScript 驗算數學不變量：

```clojure
(ns puzzles.tutorial-long-jump
  (:require [puzzles.y2023m03 :as p]))
(def example (p/solve))
(def tutorial-checks
  {:symmetry (< (js/Math.abs (- (p/win 0.4 0.4) 0.5)) 1e-12)
   :stationarity (< (js/Math.abs (:stationarity (:checks example))) 1e-8)
   :zero-score (< (js/Math.abs (- (:answer example) 0.114845886)) 1e-9)})
```

## 2024-03 Hooks 10：巢狀 L 形、鄰格和同連通性

棋盤有 \(9\times9\) 格。設 \(x_{ij}\in\{0,\ldots,9\}\)，零代表留白；
每個數字 \(d\) 要出現啱啱 \(d\) 次，所以填咗嘅格總共有
\(\sum_{d=1}^9d=45\)。九層 L 形每層用唔同數字 \(D_k\)，
\(D_0,\ldots,D_8\) 係 `1..9` 嘅排列；內兩層分別係 2 同 1。
每層可以選剩低正方形嘅四個角之一，移走嗰條邊行同邊列，
再喺細一格嘅正方形繼續。第 \(k\) 層覆蓋 \(2(9-k)-1\) 格；
每個格恰好屬於一層，屬於該層嘅非零值必須等於 \(D_k\)。
最後一格四種方向完全一樣，所以實作固定最後方向為零作對稱消除，
唔會排走任何棋盤解。

每個線索所在格必須留白，線索 \(c\) 表示上下左右存在嘅鄰格之和：
\[
x_{ij}=0,\qquad \sum_{(a,b)\sim(i,j)}x_{ab}=c.
\]
線索**唔係**要填入棋盤嘅數字。每個 \(2\times2\) 區域至少有一格零，
所有非零格要四方向連通。`hooks(ctx, 9)` 保留通用嘅嚴格遞減 rank
連通編碼；呢題用 `hooks(ctx, 9, false)`，先加每個填格都有填鄰格
嘅必要條件，再做精確嘅模型連通檢查。

`connected_model(ctx, problem)` 會洪水填色。若模型唔連通，就加入
\(\neg\bigwedge_{ij}(x_{ij}=m_{ij})\)，排除呢個**完整棋盤**，再問 Z3。
呢個方法同參考算法一樣，唔會將「有填鄰格」誤當成全局連通；
亦唔會將參考棋盤塞入正式求解器。數字出現次數用 Z3 `PbEq`
直接表達基數約束，避免額外嘅整數 `Sum(If(...))` 搜尋負擔。

原先即時 `UNSAT` 係另一個互通陷阱：呢版 Kiso 嘅 `into-array`
唔會正確轉換 lazy sequence。遺失嘅唔止計數，仲有變數範圍、
線索和、hook 邊界同連通候選。局部 helper 依家先 `vec` 實體化，
先至交去 JavaScript/Z3；冇改 Kiso runtime 或共用 solver adapter。

答案係所有留白四連通區域面積嘅乘積：
\[
A=\prod_{C\in\mathrm{components}(x=0)}|C|=\mathbf{8400}.
\]
測試入面嘅參考棋盤只係 **SAT 見證**：固定其格值後，仍然由 Z3 求
hook 方向同數字，並獨立核對直方圖、九層幾何、全部線索、填格連通、
每個 \(2\times2\) 同留白區域乘積。見證通過唔代表無提示搜尋已通過。
回傳嘅 `checks.orientations` 同 `checks.hook-digits` 方便逐格覆核。

```js
import { runModule } from './scripts/runner.mjs';
console.log(await runModule('y2024m03', 150000));
```

ClojureScript API 係非同步；要等 Promise 完成，先檢查棋盤同答案。
下面嘅 8400 只係事後驗證預期值，冇作為求解器輸入：

```clojure
(ns puzzles.tutorial-hooks10
  (:require [puzzles.y2024m03 :as p]))
(def example
  (.then (p/solve)
         (fn [result]
           (when-not (and (= (:answer result) 8400)
                          (:connected (:checks result)))
             (throw (js/Error. "Hooks 10 result failed independent expectations.")))
           result)))
```

**限制及驗證範圍：**無提示搜尋曾喺 30 秒限時下逾時；改用 `PbEq`、
lazy 連通檢查同最後一格對稱消除後，以 150 秒 worker 總時限實測，
約 **53 秒**返回真正嘅 `solved`，答案 **8400**，唔係硬編碼參考解。
目前每次 Z3 檢查上限 120 秒，外層 worker 可另外設總時限；
預設 35 秒 worker 仍可能逾時。lazy 連通排除可能要多次檢查，
唔保證每部機喺限時內完成，亦冇宣稱唯一解。
見證檢查同完整搜尋係分開嘅：

```sh
node --test test/smoke-fixes.test.mjs
```

同一條命令會執行數值回歸、全部見證約束同真正無提示搜尋，預設唔跳過慢測試。
完整搜尋必須
返回 `solved`、答案 8400 同合規棋盤，逾時會測試失敗，唔會假裝通過。
