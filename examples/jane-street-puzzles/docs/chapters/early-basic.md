# 七題早期基本移植：整數最佳化、幾何同精確機率

呢章只涵蓋 **2014-01、2014-02、2020-06、2020-10、2021-01、2021-08、2021-10**。每題都跟足 `docs/reference/jane-street-puzzles/{年份}/{原始檔名}.py` 嘅數學模型，唔會執行 Python，亦唔會將參考答案當演算法輸入。七個實作原始檔全部係 `src/puzzles/yYYYYmMM.cljs`；JavaScript 只係 Kiso 產生嘅 `dist/puzzles/` 輸出。

## 編譯、呼叫同驗證

以下命令都喺 `examples/jane-street-puzzles` 執行，用現有本地依賴：

```sh
node --input-type=module <<'JS'
import { mkdir, readFile, writeFile } from 'node:fs/promises';
import { compile } from '@thinking-functionally/kiso/compiler';
const names = ['y2014m01', 'y2014m02', 'y2020m06', 'y2020m10',
               'y2021m01', 'y2021m08', 'y2021m10'];
await mkdir('dist/puzzles', { recursive: true });
for (const name of names) {
  const filename = `puzzles/${name}.cljs`;
  const source = await readFile(`src/${filename}`, 'utf8');
  const result = compile(source, { filename, target: 'js' });
  await writeFile(`dist/puzzles/${name}.js`, `${result.code}\n`);
}
JS
node --test test/early-basic.test.mjs
```

上面只重編七個所屬模組；共用 `math`、`exact`、`solver` 需要已有編譯輸出。測試有八項，包括 metadata 同七題；兩題 Z3 喺有時限嘅獨立 Node worker 執行，完成後 worker 會退出，避免 Z3 背景執行緒令測試掛住。唔需要 REPL。

所有模組都有 `info` 同 `solve()`。`info.id` 係原始 Python 檔名去掉 `.py`，另有 `category` 同 `description`。Z3 題嘅 `solve()` 回傳 Promise，其餘直接回傳 Kiso map。用 `cljToJs` 睇普通物件；精確整數仍然係原生 BigInt。唔好直接對有 BigInt 嘅結果做普通 `JSON.stringify`；需要 JSON 時加 replacer：`(_key, value) => typeof value === 'bigint' ? value.toString() : value`。

## 2014-01：Sum of Squares

**來源：** `2014/2014-01-sum-of-squares.py`  
**API：** namespace `puzzles.y2014m01`，`solve()` → Promise。

### 變數同約束

令 \(d_{ij}\in\{0,\ldots,9\}\)，\(0\le i,j<5\)。各行同各列都按原有順序讀成五位十進制數；開頭係零亦容許：

\[
 R_i=\sum_{j=0}^4 10^{4-j}d_{ij},\qquad
 C_j=\sum_{i=0}^4 10^{4-i}d_{ij}.
\]

要求 \(R_i\equiv0\pmod{i+1}\)，\(C_j\equiv0\pmod{j+6}\)。目標係最大化 \(S=\sum_{i,j}d_{ij}\)，唔係最大化拼接後嘅整數。

程式用真正嘅 **Z3 Optimize**，呼叫 `maximize(total)`。為咗縮細整數算術約束，會先將每個十進制權重換成其模數餘數：

\[
 \sum_k 10^{4-k}d_k\bmod m
 =\sum_k(10^{4-k}\bmod m)d_k\bmod m.
\]

例如除以 8 只需權重 `[0,0,4,2,1]`，唔使交畀求解器處理五位數大小嘅權重。呢個係等價改寫，唔係刪除約束。

Optimize 完成後，程式另外開一個 Solver，加入原有模型同 \(S>S_{\text{model}}\)。**只有結果係 `unsat` 先回傳 `:solved` 同 `:checks {:optimal true}`**。單有可行 model、`unknown` 或超時都唔當最佳解。兩個求解器各有 30 秒時限；範例 runner 另設總計 35 秒硬上限。慢機可能由 runner 回傳 `timeout`，或者因為求解器未能完成而回傳有錯誤訊息嘅 `error`；直接呼叫 `solve()` 時後者會 reject Promise，唔會冒充已證最優。

### 實際呼叫

以下 ClojureScript 直接呼叫同一個 solver；`example` 同 `tutorial-checks` 都係 Promise，最佳化完成同最優性證明成功之後先會完成：

```clojure
(ns puzzles.tutorial-y2014m01
  (:require [puzzles.y2014m01 :as p]))

(def example (p/solve))

(def tutorial-checks
  (.then example
         (fn [result]
           (assert (= (:status result) :solved))
           (assert (= (get-in result [:answer :digit-sum]) 205))
           (assert (= (count (get-in result [:answer :decimal])) 25))
           (assert (get-in result [:checks :optimal]))
           {:solved true :optimal true :decimal-is-25-digits true})))
```

```sh
node --input-type=module <<'JS'
import { runModule } from './scripts/runner.mjs';
const result = await runModule('y2014m01', 35000);
console.log(result.status, result.answer, result.checks);
JS
```

預期 digit sum 係 **205**，`optimal` 係 `true`。一個實際產生嘅結果：

```text
solved { 'digit-sum': 205, decimal: '9899999998798999989689890' } { optimal: true }
```

拼接數值有 **25 個字元**，必須保留做 **string**，唔可以轉成 JavaScript Number。唔同 Z3 版本可以揀另一個同分 model；測試核對每行／列嘅原始五位數整除關係、digit sum 同字串，唔會要求恰好同一個最優 grid。

### 複雜度同精度

有 25 個有限域整數、50 個範圍約束同 10 個整除約束。一般整數最佳化唔保證多項式時間；樸素上限係 \(10^{25}\) 個配置，實際靠 Z3 推理。模型算術全部係整數；25 位結果用字串輸出，所以無 Number 精度流失。

## 2014-02：Hooks

**來源：** `2014/2014-02-hooks.py`  
**API：** namespace `puzzles.y2014m02`，`solve()` → Promise。

### 固定 hook 模型

格仔索引係 \(0\le i,j<9\)。呢題唔需要搜尋 hook 朝向：原始程式已經固定

\[
 h(i,j)=1+\max(i,j),\qquad d_{ij}\in\{0,h(i,j)\}.
\]

第 \(k\) 個 hook 係所有 \(h(i,j)=k\) 嘅格仔，而且**恰好有 \(k\) 格填 \(k\)**。即係

\[
 \sum_{h(i,j)=k}[d_{ij}=k]=k,\qquad 1\le k\le9.
\]

另外每行／列總和分別係：

```text
rows = [26,42,11,22,42,36,29,32,45]
cols = [31,19,45,16,5,47,28,49,45]
```

實作逐項建立以上約束，再將 \(i+j\) 為偶數嘅棋盤陰影格相加。原始參考**無**連通性或「禁止填滿 2×2」條件，所以移植亦唔會擅自加落去。

下面嘅非同步例子核對實際模型結果，唔係用答案代替求解：

```clojure
(ns puzzles.tutorial-y2014m02
  (:require [puzzles.y2014m02 :as p]))

(def example (p/solve))

(def tutorial-checks
  (.then example
         (fn [result]
           (assert (= (:status result) :solved))
           (assert (= (:answer result) 158))
           (assert (= (mapv #(reduce + 0 %) (:grid result)) p/row-sums))
           {:solved true :shaded-sum true :row-sums true})))
```

```sh
node --input-type=module <<'JS'
import { runModule } from './scripts/runner.mjs';
const result = await runModule('y2014m02', 10000);
console.log(result.status, result.answer);
console.table(result.grid);
JS
```

預期 `solved 158`。測試重新計算全部 18 個行列總和、每格合法域、九個 hook 嘅填數次數，同陰影和 **158**。

### 複雜度同限制

81 格各有兩個選擇，直接枚舉上限 \(2^{81}\)；Solver 利用總和同 cardinality 約束剪枝。結果只聲稱找到符合原始固定模型嘅解，**唔聲稱唯一性**。全部數字同加總都喺安全整數範圍內。

## 2020-06：Circle Time

**來源：** `2020/2020-06-circle-time.py`  
**API：** namespace `puzzles.y2020m06`，`solve()` → map。

### 幾何比例同面積級數

大圓半徑正規化成 1；第一圈六個圓各有半徑 \(r=1/3\)。令：

- \(x\)：包含下一圈、同原圖相似嘅內圓半徑；
- \(z\)：參考圖中由大圓圓心沿細圓切線量出嘅距離；
- \(y=1/3-z\)：餘下嘅幾何線段；
- \(a\)：整個遞迴構造覆蓋嘅面積；\(p=a/\pi\)。

參考程式嘅三條幾何方程係：

\[
 3(y+z)=1,\qquad (2x)^2=x^2+9z^2,\qquad
 (1+x)^2=(1+3y)^2+x^2.
\]

取正長度 \(z=x/\sqrt3\)，代入 \(y\) 後得到

\[
 3x^2-(2+4\sqrt3)x+3=0.
\]

選擇令 \(0<x<1\)、\(y,z>0\) 嘅根：

\[
 x=\frac{1+2\sqrt3-2\sqrt{1+\sqrt3}}3
   \approx0.3861061048585384.
\]

另一個根唔符合內圓同正長度條件。每層面積縮細 \(x^2\)，所以

\[
 a=6\pi(1/3)^2+x^2a,\qquad
 p=\frac{2}{3(1-x^2)}
   \approx\mathbf{0.7834638278093472}.
\]

呢段 ClojureScript 將上面面積遞迴同幾何殘差寫成可執行嘅純 predicate；`tutorial-checks` 每個值都應該係 `true`：

```clojure
(ns puzzles.tutorial-y2020m06
  (:require [puzzles.y2020m06 :as p]))

(def example (p/solve))

(def tutorial-checks
  (let [x (:scale example)
        area (:answer example)
        residuals (map #(get-in example [:checks %])
                       [:definition :tangent :pythagorean :area])]
    {:approximate (= (:status example) :approximate)
     :positive-geometry (get-in example [:checks :positive])
     :self-similar-area (< (js/Math.abs (- area (/ 2 3) (* x x area))) 1e-12)
     :geometric-equations (every? #(< (js/Math.abs %) 1e-12) residuals)}))
```

```sh
node --input-type=module <<'JS'
import { cljToJs } from '@thinking-functionally/kiso/runtime';
import { solve } from './dist/puzzles/y2020m06.js';
const result = cljToJs(solve());
console.log(result.status, result.answer, result.scale, result.checks);
JS
```

預期 status 係 `approximate`，answer 約 **0.783464**。`checks` 包含三條原始幾何方程同面積遞迴方程嘅殘差；今次計算絕對值都少於 \(2\times10^{-15}\)。測試另外直接加 30 層幾何級數作核對。

### 複雜度同精度

公式評估係 \(O(1)\) 時間同空間，用 IEEE-754 double，所以輸出明確標成 `approximate`。呢個推導跟隨原始題解嘅特定相似圓環構造；唔係對任意大小、任意擺法嘅所有圓形填充問題作全域最優證明。

## 2020-10：Candy Collectors

**來源：** `2020/2020-10-candy-collectors.py`  
**API：** namespace `puzzles.y2020m10`，`solve()`、`coefficient()`、`terms(winner)`。

### 點解要多變量生成函數

有五種糖，每種五粒，派畀五個小朋友，每人最終五粒。將每粒糖視為可分辨，全部合法分配數目係

\[
 D=\frac{25!}{(5!)^5}.
\]

先固定「第 \(t\) 種糖由第 \(t\) 個小朋友獨佔最多」呢個配對。對某一種糖，令向量 \(v=(v_0,\ldots,v_4)\)，其中 \(v_j\) 係小朋友 \(j\) 收到該種糖嘅粒數。只保留

\[
 \sum_jv_j=5,\qquad v_t>v_j\ (j\ne t).
\]

對應 monomial 係 \(\prod_j a_j^{v_j}\)，其權重唔係 1，而係可分辨糖嘅多項式係數

\[
 w(v)=\frac{5!}{\prod_jv_j!}.
\]

每個指定贏家有 19 個合法分配向量：贏家拿 5、4、3、2 粒時分別有 1、4、10、4 個向量。贏家拿 2 粒時其餘三粒一定分畀三個不同小朋友，否則會出現並列。

令 \(f_t\) 係呢啲有權重 monomial 嘅和。乘齊五種糖，再抽出每個小朋友總共五粒嘅係數：

\[
 C=[a_0^5a_1^5a_2^5a_3^5a_4^5]\prod_{t=0}^4f_t.
\]

嚴格最多保證每種糖只有一個贏家；成功事件中五個小朋友各有一種，故可以將固定配對計數乘 \(5!\)，唔會重複計數：

\[
 P=\frac{5!C}{D}.
\]

### 精確 count-vector DP

程式逐種糖乘入生成函數，狀態係五個小朋友嘅累積粒數向量 \(s\in\{0,\ldots,5\}^5\)。只要任何分量超過 5 就捨棄；其餘用

\[
 \operatorname{DP}_{t+1}(s+v)\mathrel{+}=
 \operatorname{DP}_{t}(s)\,w(v).
\]

向量用六進制編碼 \(s_0+6s_1+36s_2+216s_3+1296s_4\) 做 map key；加法前逐分量檢查界限，唔會將進位當合法狀態。**所有係數、乘法、階乘、分子分母都係 BigInt**，經 `puzzles.exact` 運算；唔會先用 Number 計完再轉 BigInt。最後用 `math.rational` 以 gcd 約分。

以下 ClojureScript 用精確交叉相乘核對 \(P=(5!C)/D\)，唔會先將大整數轉做 Number：

```clojure
(ns puzzles.tutorial-y2020m10
  (:require [puzzles.y2020m10 :as p]
            [puzzles.exact :as exact]))

(def example (p/solve))

(def tutorial-checks
  (let [answer (:answer example)]
    {:solved (= (:status example) :solved)
     :numerator (= (:numerator answer) (exact/big "318281087"))
     :denominator (= (:denominator answer) (exact/big "8016470462"))
     :coefficient-weight (= (:favorable example)
                            (exact/mul (exact/big 120) (:coefficient example)))
     :exact-ratio (= (exact/mul (:favorable example) (:denominator answer))
                     (exact/mul (:total example) (:numerator answer)))
     :numeric-approximation (< (js/Math.abs (- (:approximation example)
                                             (/ 318281087 8016470462)))
                               1e-15)}))
```

```sh
node --input-type=module <<'JS'
import { cljToJs, get, keyword } from '@thinking-functionally/kiso/runtime';
import { solve } from './dist/puzzles/y2020m10.js';
const raw = solve();
const answer = get(raw, keyword('answer'));
console.log(get(answer, keyword('numerator')).toString());
console.log(get(answer, keyword('denominator')).toString());
const result = cljToJs(raw);
console.log(result.coefficient.toString(), result.approximation);
JS
```

預期：

```text
318281087
8016470462
206246144376 0.03970339421928004
```

中間計數係 \(C=206246144376\)、\(5!C=24749537325120\)、\(D=623360743125120\)。`answer` 係精確、最簡分數 **318281087/8016470462**；`approximation` 先至係獨立列出嘅浮點近似。測試有另一套用未編碼向量做 key 嘅 BigInt DP，逐種乘入，核對同一係數，亦驗證分子分母交叉相乘相等。

### 複雜度

最多 \(6^5=7776\) 個狀態，每次乘一種糖有 19 個項，共五輪；上限 \(O(5\cdot6^5\cdot19\cdot5)\) 個簡單分量／BigInt 操作，空間 \(O(6^5)\)。固定次數 BigInt 運算嘅位元成本另計。截斷係精確嘅，因為後續指數唔會減少。

## 2021-01：Figurine Figuring

**來源：** `2021/2021-01-figurine-figuring.py`  
**API：** namespace `puzzles.y2021m01`，`coefficients(cap)`、`solve()`。

### 隨機變數同條件計數

顏色 \(k\) 有 \(k\) 個球，\(1\le k\le12\)，總數 78。令 \(X\) 係抽中唯一一個顏色 1 球之前已抽出嘅球數；令 \(N\) 係呢段時間任何同色球抽出數量嘅最大值。

因為顏色 1 球喺隨機排列嘅位置均勻，\(X\) 喺 \(\{0,\ldots,77\}\) 均勻。固定 \(X=j\) 後，其餘 77 球嘅每個 \(j\) 元子集等可能。

對上限 \(i\) 同顏色 \(k\)，定義

\[
 f_{i,k}(x)=\sum_{\ell=0}^{\min(i,k)}\binom{k}{\ell}x^\ell,
 \qquad
 g_i(x)=\prod_{k=2}^{12}f_{i,k}(x)
       =\sum_jc_{i,j}x^j.
\]

\(c_{i,j}\) 計嘅係選 \(j\) 個球、每個顏色最多選 \(i\) 個嘅方法數。指數超出多項式長度就當係零。於是

\[
 \Pr(N=i\mid X=j)
 =\frac{c_{i,j}-c_{i-1,j}}{\binom{77}{j}},
 \quad
 E[N]=\frac1{78}\sum_{i=1}^{12}\sum_{j=0}^{77}
       i\frac{c_{i,j}-c_{i-1,j}}{\binom{77}{j}}.
\]

當 \(i=12\) 時無任何截斷，故

\[
 g_{12}(x)=(1+x)^{2+3+\cdots+12}=(1+x)^{77},
 \qquad c_{12,j}=\binom{77}{j}.
\]

程式以 **BigInt 二項式係數同 BigInt convolution** 逐個相乘，連兩個 cap 嘅係數差都先精確相減，然後先將每個比率嘅分子分母轉成 Number，計近似期望。唔會用浮點多項式先卷積。

下面將 \(g_{12}(x)=(1+x)^{77}\) 嘅全部係數恒等式直接寫成 executable ClojureScript：

```clojure
(ns puzzles.tutorial-y2021m01
  (:require [puzzles.y2021m01 :as p]
            [puzzles.math :as math]))

(def example (p/solve))

(def tutorial-checks
  (let [full (p/coefficients 12)]
    {:approximate (= (:status example) :approximate)
     :binomial-identity (every? (fn [j] (= (nth full j) (math/choose 77 j)))
                               (range 78))
     :constant-terms (get-in example [:checks :constant-terms])
     :expectation (< (js/Math.abs (- (:answer example) 6.859787373340946)) 1e-12)}))
```

```sh
node --input-type=module <<'JS'
import { cljToJs } from '@thinking-functionally/kiso/runtime';
import { coefficients, solve } from './dist/puzzles/y2021m01.js';
console.log(cljToJs(coefficients(0))); // [1n]
console.log(cljToJs(coefficients(12)).length); // 78
const result = cljToJs(solve());
console.log(result.status, result.answer, result.checks);
JS
```

預期：

```text
approximate 6.859787373340946 { 'full-polynomial': true, 'constant-terms': true }
```

測試核對全部 78 個 \(c_{12,j}\)，另用尾和公式
\(E[N]=\sum_{i=0}^{11}\Pr(N>i)\)，以 **BigInt 有理數**累加，再同實作嘅近似期望比較。咁樣唔會只係比對參考答案嘅六個小數位。

### 複雜度同精度

有 13 個 cap、11 種非 singleton 顏色。用樸素 convolution，若以最大多項式長度 \(L=78\)、單個因子長度 \(K\le13\) 表示，時間 \(O(13\cdot11\cdot L\cdot K)\) 次 BigInt 操作，保存係數表空間 \(O(13L)\)。係數可超過 Number 安全整數，但遠低於 Number overflow；轉比率仍有舍入誤差，所以期望 status 係 `approximate`，唔係精確分數。

## 2021-08：Robot Tug-of-War

**來源：** `2021/2021-08-robot-tug-of-war.py`  
**API：** namespace `puzzles.y2021m08`，`win-probability(x)`、`integral-residual(x)`、`solve()`；JS 匯出名用底線。

### 由反射積分方程到正弦解

令 \(x\in[-1/2,1/2]\) 係標記起點，\(p(x)\) 係當前先手 R1 最終勝率。R1 拉動 \(u\) 後，若未越過勝利邊界，換手時將座標反射，另一個先手狀態係 \(-x-u\)。對均勻抽樣嘅 \(u\) 分條件積分：

\[
 p(x)=1-\int_0^{1/2-x}p(-x-u)\,du
     =1-\int_x^{1/2}p(-v)\,dv.
\]

微分得

\[
 p'(x)=p(-x),\qquad p''(x)=-p(x).
\]

反射關係限制咗正弦／餘弦係數相同；再用 \(p(1/2)=1\)（等價亦可用 \(p'(-1/2)=1\)）：

\[
 p(x)=\frac{\sin(x+\pi/4)}{\sin(1/2+\pi/4)}.
\]

喺有效區間內 \(p'(x)>0\)，所以公平點唯一。解 \(p(x)=1/2\)：

\[
 x_*=\arcsin\!\left(\frac{\sin(1/2+\pi/4)}2\right)-\frac\pi4
 \approx\mathbf{-0.2850001217863375}.
\]

### 唔只重代公式嘅核對

`integral-residual(x)` 直接用 256 格 Simpson 積分去計

\[
 r(x)=p(x)-\left(1-\int_x^{1/2}p(-v)\,dv\right),
\]

唔係只計另一個代數等價正弦式。`solve()` 喺 `[-0.5, x*, 0, 0.25, 0.5]` 全部回傳殘差；測試另用 10,000 格梯形積分，並以中央差分核對 \(p'(x)=p(-x)\)。

可執行 ClojureScript 同時核對公平點、邊界同原始積分方程：

```clojure
(ns puzzles.tutorial-y2021m08
  (:require [puzzles.y2021m08 :as p]))

(def example (p/solve))

(def tutorial-checks
  {:approximate (= (:status example) :approximate)
   :fairness (< (js/Math.abs (- (p/win-probability (:answer example)) 0.5)) 1e-12)
   :boundary (= (p/win-probability 0.5) 1)
   :integral-equation (every? #(< (js/Math.abs %) 2e-12)
                             (get-in example [:checks :integral-residuals]))})
```

```sh
node --input-type=module <<'JS'
import { cljToJs } from '@thinking-functionally/kiso/runtime';
import { solve, win_probability, integral_residual } from './dist/puzzles/y2021m08.js';
const result = cljToJs(solve());
console.log(result.status, result.answer, win_probability(result.answer));
console.log(integral_residual(0), result.checks['integral-residuals']);
JS
```

預期 `approximate -0.2850001217863375 0.5`。五個積分殘差嘅最大絕對值約 \(9.2\times10^{-13}\)，`integral_residual(0)` 約 \(2.1\times10^{-14}\)。

### 複雜度同精度

公平點公式係 \(O(1)\)；五個積分檢查用 \(O(5M)\) 時間、\(M=256\)。積分遍歷序列嘅空間成本視乎 runtime 嘅序列實現，保守計 \(O(M)\)。雙精度三角函數同數值積分都有誤差，殘差係獨立一致性檢查，唔係嚴格區間算術誤差證書。

## 2021-10：Robot Swimming Trials

**來源：** `2021/2021-10-robot-swimming-trials.py`  
**API：** namespace `puzzles.y2021m10`，`win-probability(n)`、`occupancy-step(n, probabilities)`、`solve()`。

### 空 race 同 occupancy DP

有 \(n\) 場 race，其餘 \(3n-1\) 個機械人各自等機率揀一場。依照參考解嘅模型，玩 uniform 嘅機械人勝出機率等於**至少有一場無其他機械人**：

\[
 p(n)=1-\frac{n!\,S(3n-1,n)}{n^{3n-1}},
\]

其中 \(S(m,n)\) 係第二類 Stirling number，計將 \(m\) 個有標記物件分成 \(n\) 個非空集合嘅方法數。

直接用浮點階乘容易 overflow。實作改用機率狀態：令 \(q_{t,k}\) 係派咗 \(t\) 個機械人之後，恰好 \(k\) 場已有機械人嘅機率。初值 \(q_{0,0}=1\)，其餘為零。下一個機械人可以揀已佔用場，亦可以開新場：

\[
 q_{t+1,k}
 =q_{t,k}\frac{k}{n}
 +q_{t,k-1}\frac{n-k+1}{n}.
\]

做完 \(3n-1\) 次後，

\[
 p(n)=\sum_{k=0}^{n-1}q_{3n-1,k}.
\]

直接加未填滿狀態，亦避開由 \(1-q_{3n-1,n}\) 減出一個細機率時嘅消去誤差。`solve()` 由 \(n=1\) 逐個試，遇到第一個**嚴格大過** \(1/3\) 嘅值就停，並保留全部先前機率作核對。

以下 ClojureScript 唔單止核對答案，亦重新計晒較細 \(n\) 嘅機率，驗證係第一次嚴格跨過門檻：

```clojure
(ns puzzles.tutorial-y2021m10
  (:require [puzzles.y2021m10 :as p]))

(def example (p/solve))

(def tutorial-checks
  {:solved (= (:status example) :solved)
   :first-n (= (:answer example) 8)
   :strict-crossing (> (:probability example) (/ 1 3))
   :all-earlier-below (every? #(<= (p/win-probability %) (/ 1 3))
                             (range 1 (:answer example)))
   :two-races (= (p/win-probability 2) (/ 1 16))})
```

```sh
node --input-type=module <<'JS'
import { cljToJs } from '@thinking-functionally/kiso/runtime';
import { solve, win_probability } from './dist/puzzles/y2021m10.js';
const result = cljToJs(solve());
console.log(result.status, result.answer, result.probability);
console.log(result.probabilities.map((p) => p.toFixed(6)));
console.log(win_probability(2));
JS
```

預期：

```text
solved 8 0.334578325799579
['0.000000','0.062500','0.116598','0.166012',
 '0.212093','0.255368','0.296128','0.334578']
0.0625
```

所以最細 \(n\) 係 **8**；\(p(7)\approx0.2961283718824898\)，\(p(8)\approx0.334578325799579\)。後者同 \(1/3\) 相差約 0.001245，唔係貼住浮點精度邊界。

### 獨立精確驗證同成本

測試另外用容斥原理計算有空場嘅**整數計數**：

\[
 A_n=\sum_{e=1}^n(-1)^{e+1}\binom ne(n-e)^{3n-1},
 \qquad D_n=n^{3n-1}.
\]

所有項用 BigInt；對 \(1\le n\le8\) 同時核對 \(p(n)\approx A_n/D_n\)，並用精確比較 \(3A_n>D_n\) 證實只有 \(n=8\) 跨過門檻。因此 `answer` 係已驗證嘅整數 `8`，但結果內各機率仍然明確係 double，唔聲稱係精確有理數。

單次 `win-probability(n)` 用 \(O(n^2)\) 時間、\(O(n)\) 工作空間；逐個試至 \(N\) 嘅總時間係 \(O(N^3)\)。輸入必須係正安全整數，零、負數、非整數同非有限數都會拋錯。對非常大 \(n\)，時間同機率累積誤差仍會增加；本題只需要驗證至 8，唔需要階乘或 Stirling 浮點近似。
