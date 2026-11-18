## 其他已移植題目：由模型推導至程式

以下每個 `solve` 都由 CLI 真正執行。需要人工輸入嘅題目會明確保留呢個前提，
唔會將字謎辨認、圖片閱讀或者已填好嘅面積冒充自動求解。

### 2022-05 Robot Updated Swimming Trials

[原程式](docs/reference/jane-street-puzzles/2022/2022-05-robot-updated-swimming-trials.py)
將其他 23 個機械人揀離散賽事嘅概率記為 \(p\)。
條件於有 \(i\) 個揀離散策略，其數量服從 \(\mathrm{Binomial}(23,p)\)。
再令 \(Q_{i,j}\) 為呢 \(i\) 個機械人佔用八場比賽中 \(j\) 場嘅概率：

\[
Q_{i+1,j}=\frac j8Q_{i,j}+\frac{9-j}{8}Q_{i,j-1},
\quad Q_{0,0}=1.
\]

第一項係落喺已有賽事，第二項係開一場新賽事。
對全部 \(i,j\) 加權，得到均勻策略勝率，解勝率等於 \(1/3\) 嘅方程，
得到 \(p\approx0.9995604819367\)。每次評估只涉及有限 occupancy DP，
唔需要產生全部 \(8^{23}\) 種安排。方程殘差同概率總質量都會驗證。

```clojure
(ns puzzles.tutorial-swimming
  (:require [puzzles.y2022m05 :as p]))
(def example (p/solve))
(def tutorial-checks
  {:root (< (js/Math.abs (- (:answer example) 0.9995604819367)) 1e-11)})
```

### 2022-07 Andy's Morning Stroll

[原程式](docs/reference/jane-street-puzzles/2022/2022-07-andys-morning-stroll.py)
有兩個不同問題。足球上 20 個對稱狀態嘅平穩概率係 \(1/20\)，
由平均回歸時間 \(1/\pi_i\) 得到 20；呢個唔係無限平面上嘅結果。

廚房問題則喺每步有三條邊嘅無限格圖上移動。將起點設成吸收狀態，
每一步只傳播「仲未返過起點」嘅概率質量。
20 步後剩餘質量就係未回歸概率 \(0.448032556171802\)，
而唔係「第 20 步唔喺起點」嘅概率；後者會錯計離開再回來嘅路徑。
用聚合狀態避免枚舉 \(3^{20}\) 條路徑。

```clojure
(ns puzzles.tutorial-stroll
  (:require [puzzles.y2022m07 :as p]))
(def example (p/solve))
(def tutorial-checks
  {:two-step (< (js/Math.abs (- (p/survival 2) (/ 2 3))) 1e-12)
   :twenty-step (< (js/Math.abs (- (:answer example) 0.448032556171802)) 1e-12)})
```

### 2023-01 Lesses More

[原程式](docs/reference/jane-street-puzzles/2023/2023-01-lesses-more.py)
反覆應用
\[
D(a,b,c,d)=(|b-a|,|c-b|,|d-c|,|a-d|).
\]
平移全部座標唔改變差分；除以共同因數亦唔改變達到零嘅步數。
參考程式先對小範圍做枚舉，再**假設**最長壽命候選滿足逆向遞迴。
由 \((0,q,u,v)\) 產生下一候選：
\[
(b,c,d)=\frac{k}{2}(v-q-u,\;2(v-u),\;3v-q-u),
\]
其中 \(k\) 用嚟確保座標係整數。

程式重現呢條候選序列，得到 `[0 1389537 3945294 8646064]`，壽命 44。
**呢個移植保留原程式嘅猜想限制，`:optimal false`，唔宣稱已證全域最長。**

```clojure
(ns puzzles.tutorial-difference
  (:require [puzzles.y2023m01 :as p]))
(def example (p/solve))
(def tutorial-checks
  {:lifetime (= (p/lifetime (:answer example)) 44)
   :not-a-proof (= (:optimal example) false)})
```

### 2023-04 Arc Edge Acreage

[原程式](docs/reference/jane-street-puzzles/2023/2023-04-arc-edge-acreage.py)
將四分一圓弧換成同端點線段，每段面積修正為
\(s_i(\pi-2)/4\)，其中 \(s_i\in\{-1,1\}\)。
目標面積係整數；由 \(\pi\) 無理，必須 \(\sum_i s_i=0\)。
所以長度 \(n\) 嘅邊界有 \(\binom n{n/2}\) 種凸凹選擇。

再枚舉 18 個標記格中移除兩格，共 \(\binom{18}2=153\) 個候選；
只保留內外恰好兩個連通區域嘅簡單曲線。
周長直方圖為 `{18 1, 20 18, 22 28, 24 8}`，最後因兩種對齊方式乘二。
結果係 `89519144`。呢個係有限枚舉，唔係 Monte Carlo。

```clojure
(ns puzzles.tutorial-arcs
  (:require [puzzles.y2023m04 :as p]))
(def example (p/solve))
(def tutorial-checks {:count (= (:answer example) 89519144)})
```

### 2023-08 Single Cross 2

[原程式](docs/reference/jane-street-puzzles/2023/2023-08-single-cross-2.py)
先條件於線段方向，再將三個座標方向恰有一個越界嘅概率相加，
對球面方向積分。喺 \(0\le d\le1\) 範圍得到
\[
P(d)=\frac{d(3d^2-16d+6\pi)}{4\pi}.
\]
令 \(P'(d)=0\)，選較小根
\[
d=\frac{16-\sqrt{256-54\pi}}9\approx0.745257209088,
\quad P(d)\approx0.509534602143.
\]
程式以角度積分獨立核對公式。原參考對 \(d>1\) 嘅全域判斷依賴實驗，
所以保留 `:optimal false`，唔將區間內駐點冒充全域證明。

```clojure
(ns puzzles.tutorial-crossing
  (:require [puzzles.y2023m08 :as p]))
(def example (p/solve))
(def tutorial-checks
  {:stationary (< (js/Math.abs (p/derivative (first (:answer example)))) 1e-12)})
```

### 2024-02 Some Off Squares

[原程式](docs/reference/jane-street-puzzles/2024/2024-02-some-off-squares.py)
以隨機兩點嘅中點 \(C=(x,y)\) 作條件。
兩點均勻唔代表中點均勻：中點密度係兩個三角形密度嘅乘積。
利用正方形八重對稱，限制到 \(0<y<x<1\)。
給定中點後，可行端點係寬 \(2(1-x)\)、高 \(2(1-y)\) 嘅矩形；
圓完全喺正方形內嘅端點區域係半徑 \(1-x\) 嘅圓。
面積比乘中點密度再積分，得到 \(P(\text{內含})=\pi/6\)。
答案係補事件 \(1-\pi/6=0.476401224401701\)。

```clojure
(ns puzzles.tutorial-squares
  (:require [puzzles.y2024m02 :as p]))
(def example (p/solve))
(def tutorial-checks {:complement (< (js/Math.abs (- (:answer example) (- 1 (/ js/Math.PI 6)))) 1e-12)})
```

呢個「取樣之後再條件化」嘅密度改變，正好連接交易中成交樣本偏差。

### 2024-04 Robot Capture the Flag

[原程式](docs/reference/jane-street-puzzles/2024/2024-04-robot-capture-the-flag.py)
將對稱策略縮成一個半徑參數 \(x\)。固定另一方半徑 \(r\) 後，
可成功嘅角度比例可以用反餘弦表示；再按圓盤徑向密度 \(2r\) 積分，
唔可以將半徑當成均勻分布。
程式嘅 `conditional` 實作條件概率，`probability` 實作解析積分，
再用黃金分割搜尋候選最小值。
變量代換 \(r=x/2+(1-x/2)t^2\) 改善端點附近積分嘅平滑性。
最小概率約 `0.166186486474`，獨立數值積分差距約 \(1.6\times10^{-9}\)。
駐點及數值一致性唔代替策略空間之外嘅最優性證明。

```clojure
(ns puzzles.tutorial-capture
  (:require [puzzles.y2024m04 :as p]))
(def example (p/solve))
(def tutorial-checks {:quadrature (< (js/Math.abs (:residual (:checks example))) 1e-7)})
```

### 2024-07 More Happy Returns

[原程式](docs/reference/jane-street-puzzles/2024/2024-07-more-happy-returns.py)
先有人工識別嘅上下兩組字謎答案。程式將上組字倒轉，
喺下組字中找包含關係，再以指定一基索引抽字。
例如一基索引 \(i\) 要轉成 `subs` 嘅半開區間 `[i-1,i)`。
檢查每個字有唯一匹配，最後組成 `saidthedairyproducer`。
呢題主要係字串約束同資料驗證，**唔係概率題，亦無必要硬套交易模型**。
狀態係 `given-solution`，因為字謎答案唔係程式自動推導。

```clojure
(ns puzzles.tutorial-returns
  (:require [puzzles.y2024m07 :as p]))
(def example (p/solve))
(def tutorial-checks {:matches (:unique-matches (:checks example))})
```

### 2024-08 Tree Edge Triage

[原程式](docs/reference/jane-street-puzzles/2024/2024-08-tree-edge-triage.py)
令 \(a\) 為 A 先行時 A 可勝嘅概率，\(b\) 為 B 先行時 A 可勝嘅概率。
A 可以揀可勝分支，對應「至少一條」；B 可以阻擋，
所以 A 必須喺兩條分支都可勝。獨立子樹因此給出
\[
a=1-(1-pb)^2,\quad b=p^2a^2.
\]
令 \(q=p^3\)，消去 \(b\)：
\[
a=qa^2(2-qa^2),\qquad q(a)=\frac1{a(1+\sqrt{1-a})}.
\]
第二個式係將較易相消嘅 \((1-\sqrt{1-a})/a^2\) 有理化。
正解首次出現係切點，解 \(q'(a)=0\) 得
\(a=8/9,q=27/32,p=(27/32)^{1/3}\approx0.944940787421\)。
程式另外數值最小化 \(q(a)\)，核對固定點殘差同切點。

```clojure
(ns puzzles.tutorial-tree
  (:require [puzzles.y2024m08 :as p]))
(def example (p/solve))
(def tutorial-checks
  {:fixed-point (< (js/Math.abs (:fixed-point (:checks example))) 1e-12)
   :critical (< (js/Math.abs (- (:answer example) (js/Math.pow (/ 27 32) (/ 1 3)))) 1e-12)})
```

### 2024-09 Fences 2

[原程式](docs/reference/jane-street-puzzles/2024/2024-09-fences-2.py)
直接使用手解圖形嘅六個面積 `2,14,19,19,20,2`，計乘積 `404320`。
移植只重現同一計算；無聲稱從邊界條件重新搜尋圖形。
時間成本係面積數量嘅線性函數。

```clojure
(ns puzzles.tutorial-fences
  (:require [puzzles.y2024m09 :as p]))
(def example (p/solve))
(def tutorial-checks {:product (= (:answer example) 404320)
                      :given (= (:status example) :given-solution)})
```

### 2024-11 Beside the Point

[原程式](docs/reference/jane-street-puzzles/2024/2024-11-beside-the-point.py)
固定藍點 \(B=(x,y)\) 後，符合等距條件嘅紅點區域，
可以寫成兩個圓與正方形交集嘅對稱差。
條件概率就係面積；八重對稱將總概率寫成
\[
P=8\int_0^{1/2}\int_0^x P(A\mid B=(x,y))\,dy\,dx
 =-\frac{\log2}{6}+\frac1{12}+\frac{\pi}{6}.
\]
每個圓弓面積由「扇形減三角形」得出。
程式保留條件面積函數，做二維 Simpson 積分核對解析值，
得到 `0.491407578838308`；冇以 Monte Carlo 當精確證明。

```clojure
(ns puzzles.tutorial-point
  (:require [puzzles.y2024m11 :as p]))
(def example (p/solve))
(def tutorial-checks {:integration (< (js/Math.abs (:residual (:checks example))) 1e-8)})
```

### 2024-12 Games Night

[原程式](docs/reference/jane-street-puzzles/2024/2024-12-games-night.py)
輸入係人工識別嘅遊戲、提示字母同缺少嘅棋子名稱。
先組字母得到 `MISSINGONES`，再取棋子名稱首字母，
得到 `YOU SUNK MY`，語意完成為 `BATTLESHIP`。
最後一步係語意推理，唔係字首計數可以唯一證明；所以標成 `given-solution`。

```clojure
(ns puzzles.tutorial-games
  (:require [puzzles.y2024m12 :as p]))
(def example (p/solve))
(def tutorial-checks {:instruction (= (:instruction example) "MISSINGONES")
                      :extraction (= (:message example) "YOU SUNK MY")})
```

### 2025-04 Sum One Somewhere

[原程式](docs/reference/jane-street-puzzles/2025/2025-04-sum-one-somewhere.py)
令 \(b\) 為全零無限路徑存在概率，\(a\) 為最多一個 1 嘅路徑存在概率。
每個節點有兩個獨立子樹，因此
\[
b=p\,b(2-b),\quad
a=p\,a(2-a)+(1-p)b(2-b).
\]
取非零分支 \(b=2-1/p\)，代入要求 \(a=1/2\) 求根，
得到 \(p\approx0.530603575430005\)。
由深度零時概率皆為 1 開始，反覆套用有限樹遞迴到深度 2000，
可以獨立核對無限樹公式；有限深度會保留尚未被排除嘅路徑，唔係額外獨立試驗。

```clojure
(ns puzzles.tutorial-one
  (:require [puzzles.y2025m04 :as p]))
(def example (p/solve))
(def tutorial-checks {:finite-tree (< (js/Math.abs (:a-residual (:checks example))) 1e-10)})
```

### 2025-07 Robot Road Trip

[原程式](docs/reference/jane-street-puzzles/2025/2025-07-robot-road-trip.py)
兩輛車嘅速度原本均勻，但條件於「發生超車」後，
較大速度差更常出現。用出生位置／時間平面嘅可超車區域面積推導：
\[
w(u,v)\propto\frac{v-u}{uv},\quad 1\le u<v\le2.
\]
慢車喺慢線損失 \(u^2\)，喺快線損失 \((u-a)^2\)。
先積分較快車速度，
\[
K(u,c)=\int_u^c\frac{v-u}{uv}\,dv
       =\frac{c-u}{u}-\log(c/u).
\]
所以參考目標函數為
\[
L(a)=\int_1^a u^2K(u,a)\,du+
     \int_a^2(u-a)^2K(u,2)\,du.
\]
兩個三角區域對應原參考嘅車道分類；忽略共同正規化常數唔改變最優 \(a\)，
但未正規化嘅 \(L\) 唔應直接叫作金額期望。
程式求 \(L'(a)=0\) 得 `1.17714141665044`，
並以有限差分核對導數、比較兩端損失。
呢個直接連接交易中「已成交」樣本同整體訂單樣本唔同嘅問題。

```clojure
(ns puzzles.tutorial-road
  (:require [puzzles.y2025m07 :as p]))
(def example (p/solve))
(def tutorial-checks {:stationary (< (js/Math.abs (:stationary (:checks example))) 1e-10)
                      :endpoints (:better-than-ends (:checks example))})
```

### 2025-08 Dogs Playing Poker

[原程式](docs/reference/jane-street-puzzles/2025/2025-08-dogs-playing-poker.py)
先人工辨認 emoji 名稱及圖中計數，再移除名稱空白、轉大寫、按索引取字。
Caesar 位移將字母編成 \(0,\ldots,25\)，計 \((x+n)\bmod26\) 再轉返字母。
得到 `THECANINEOFCLUBS`；原參考據此解讀成 `KC,9C`。
後者屬謎語語意解讀，程式只驗證抽字同模運算，唔宣稱自動理解圖片。

```clojure
(ns puzzles.tutorial-poker
  (:require [puzzles.y2025m08 :as p]))
(def example (p/solve))
(def tutorial-checks {:modular-extraction (= (:message example) "THECANINEOFCLUBS")})
```

### 2025-10 Robot Baseball

[原程式](docs/reference/jane-street-puzzles/2025/2025-10-robot-baseball.py)
每個球數狀態對應一個二人零和策略矩陣。
由保送／出局終端往回算；使對手兩種純策略收益相等，
就得到該狀態嘅混合概率 \(a\)。
`state` 同時計價值 \(x\) 同最終到達 full count 嘅概率 \(q\)，
`game` 按依賴次序計 12 個狀態，唔係假設每個狀態策略相同。
再數值搜尋擊球成功參數，最大 full-count 概率約 `0.295967993374272`。
檢查全部混合概率喺 `[0,1]`、導數近零同附近擾動較差。
呢啲驗證唔自動證明任意外部棒球規則下都成立；模型係原題嘅簡化博弈。

```clojure
(ns puzzles.tutorial-baseball
  (:require [puzzles.y2025m10 :as p]))
(def example (p/solve))
(def tutorial-checks {:probabilities (:strategies-in-range (:checks example))
                      :local (:local-maximum (:checks example))})
```

### 2025-12 Robot Javelin

[原程式](docs/reference/jane-street-puzzles/2025/2025-12-robot-javelin.py)
先求公平遊戲嘅閾值均衡 \(d=(\sqrt5-1)/2\)。
對手知道第一擲是否低於 \(d\) 後，可以條件化策略，得到
\(y=(5-\sqrt5)/4\)；原玩家再利用「對手仍以為自己冇改策略」作反制。
按兩人保留／重擲及洩露訊息分六個互斥事件，
每項「事件概率 × 條件勝率」加總成 `game-three`。
對己方閾值微分得 \(x=7/12\)，勝率
\[
\frac{229-60\sqrt5}{192}\approx0.493937090364649.
\]
程式分別計六項總和及數值最優閾值交叉核對。
交易類比係資訊洩露同策略適應；但對手學習後，固定閾值優勢未必持續。

```clojure
(ns puzzles.tutorial-javelin
  (:require [puzzles.y2025m12 :as p]))
(def example (p/solve))
(def tutorial-checks {:cases (< (js/Math.abs (- (:answer example) (:case-sum (:checks example)))) 1e-12)})
```
