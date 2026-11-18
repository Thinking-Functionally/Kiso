## 混合題型：十個完整移植，同時講清楚邊部分係人手

呢章包括幾何機率、固定淘汰賽、常微分方程、字典搜尋、骰仔搜尋，同埋原作者純文字嘅解題紀錄。所有實作都喺 `src/puzzles/yYYYYmMM.cljs`，毋須 Python、SymPy、pandas 或網上即時資料。`solve` 可以直接回傳 map，涉及檔案嘅版本就回傳 Promise。

`data/reference-inputs.json` 只保存原來嘅輸入：104 對藝人／唱片、Study and Ponder 字串，以及 15×15 字陣；**冇預先計好答案**。ticker 同英文字典直接讀凍結參考資料。`mixed_helpers.cljs` 用編譯後模組嘅 `import.meta.url` 定位檔案，唔依賴呼叫者目前目錄。大字典有四十幾萬行，逐行 `reduce` 加入向量，避開 JavaScript 展開參數數目上限。

狀態嘅意思要分清楚：

* `:solved`：由輸入計算答案；「最大」之類主張另有數學論證。
* `:approximate`：數值算法，附獨立閉式同細化誤差，唔冒充符號精確解。
* `:given-solution`：有來源明講嘅人手語義判斷或缺失圖像；仍然實作可以計算嘅抽字、搜尋、驗證部分，唔將手填字串包裝成全自動解題。

以下十個小例子都可以各自編譯執行；每段 `tutorial-checks` 嘅值應全部係 `true`。完整十題隔離執行及獨立不變量測試：

```text
cd examples/jane-street-puzzles
node --test test/mixed-ports.test.mjs
```

### 2020-02 Single Cross：先積分，再證明最大值

輸入係線段長度 \(D\)，起點喺單位正方形內均勻分佈，方向均勻；計線段恰好穿越一條方格邊嘅機率。固定角度 \(\theta\)，兩個投影長度係 \(u=D|\cos\theta|\)、\(v=D|\sin\theta|\)。一維穿越零次、一次嘅機率分別係

\[
q_0(t)=\max(0,1-t),\qquad q_1(t)=\max(0,1-|t-1|).
\]

起點兩個座標獨立，所以條件機率係 \(q_1(u)q_0(v)+q_0(u)q_1(v)\)。用對稱性，只積第一象限，再乘 \(2/\pi\)。積分後：

\[
p(D)=\frac{2D(2-D)}{\pi}\quad(0\le D\le1),
\]
\[
p(D)=\frac{2}{\pi}
\left(2D^2-4\sqrt{D^2-1}-4D+4\arccos(1/D)+3\right)
\quad(1<D\le\sqrt2).
\]

**唔可以淨係畫圖或者抽樣就話證明咗最優。** 第一段導數 \(4(1-D)/\pi>0\)。第二段導數係

\[
\frac8\pi\left(D-1-\frac{\sqrt{D^2-1}}D\right)<0.
\]

後一個不等式等價於 \(D^2(D-1)<D+1\)；喺 \(1<D\le\sqrt2\)，左邊不超過 \(2(\sqrt2-1)<2\)，右邊大過 2。當 \(D\ge\sqrt2\)，每個方向至少一個投影大過或等於 1；恰好一次嘅條件機率就只剩 \((2-\max(u,v))_+(1-\min(u,v))_+\)，隨長度逐點非增。因此全域最大係 \(D=1\)，值 \(2/\pi\)。

要留意：\(D=\sqrt2\) 之後機率**唔係立即變零**！一次穿越可以容納喺兩個相鄰格嘅 2×1 矩形內，最大長度係 \(\sqrt5\)。實作亦補齊呢段：喺 \(\theta\in[\ell,h]\)，\(\ell=0\)（\(D\le2\)）或 \(\arccos(2/D)\)，\(h=\arcsin(1/D)\)，積分 \((2-D\cos\theta)(1-D\sin\theta)\)，原函數為

\[
F(\theta)=2\theta+2D\cos\theta-D\sin\theta+\tfrac12D^2\sin^2\theta.
\]

`angular-integral` 另外直接對投影機率做 Simpson 積分；`num-crossings-1d` 保留負投影反射座標嘅規則，測試用固定種子做 Monte Carlo。閉式求值 \(O(1)\)，數值核對 \(O(N)\)；模擬唔參與最優性證明。

```clojure
(ns puzzles.tutorial-mixed-cross
  (:require [puzzles.y2020m02 :as p]))
(def tutorial-checks
  {:unit-length (< (js/Math.abs (- (p/probability 1) (/ 2 js/Math.PI))) 1e-12)
   :negative-projection (= 1 (p/num-crossings-1d -0.7 0.2))
   :long-but-possible (pos? (p/probability 2))
   :too-long (zero? (p/probability 3))})
```

### 2020-08 Study and Ponder：凍結 ticker，而唔係重新上網

原 Python 逐個讀 `2020/tickers.txt`，只做 `string.find(ticker)`，打印所有搵唔到嘅 ticker。佢冇要求只輸出一個 ticker；亦明講 S&P 500 成分股之後有變。所以移植答案係**實際缺少嘅完整 list**，包含 `SPGI`，唔係只硬填 `SPGI`。

來源嘅反斜線續行保留咗縮排空格，JSON 入面亦逐字保存。唔 trim、唔移除內部空白、唔改標點或大小寫，否則會將本來隔開嘅片段錯誤拼成 ticker。檔案最後換行唔係 ticker，因此只略過空行。若 ticker 數目為 \(T\)，文字長度為 \(L\)，直接搜尋最壞約 \(O(TL)\)，額外輸出空間 \(O(T)\)。回傳 `:ticker-count` 幫手核對輸入完整性。

```clojure
(ns puzzles.tutorial-mixed-tickers
  (:require [puzzles.y2020m08 :as p]))
(def tutorial-checks
  {:literal-space-matters (= ["AB"] (p/missing-tickers "A B SPGI" ["AB" "SPGI"]))
   :not-token-matching (= [] (p/missing-tickers "XSPGIY" ["SPGI"]))})
```

### 2021-04 Bracketology 101：淘汰賽冇重新排種子

輸入位置依次係 `[1 16 8 9 5 12 4 13 6 11 3 14 7 10 2 15]`。種子 \(k\) 對 \(j\) 嘅勝率係 \(j/(k+j)\)。原碼枚舉每輪結果，用子集做動態規劃；但相鄰配對淘汰後保留位置，所以固定左右子樹可以用更細嘅勝者分佈做完全等價嘅計算。

設左右半區勝者分佈係 \(L,R\)。對左半區選手 \(k\)，

\[
P(k\text{ 贏全區})=L_k\sum_{j\in R}R_j\,\frac{j}{k+j}.
\]

右區對稱處理，單一葉節點機率係 1。每個半區總有一位勝者，左右獨立，所以上式冇漏事件，亦冇重新排種子。`distribution` 保留全部 16 個原始勝率；`solve` 完整枚舉 \(\binom{16}{2}=120\) 對互換，喺換完位置之後重新搵種子 2，而唔係沿用舊 index。

計出最佳互換 `[3 16]`，種子 2 冠軍機率由約 `0.2160396878170165` 升至 `0.2816191915195929`，增加 `0.06557950370257642`。原本全部機率、120 對互換機率、總和檢查一併回傳，唔只保存最佳答案。每次分佈 \(O(n^2)\)，完整互換 \(O(n^4)\)，呢題 \(n=16\) 好細。

```clojure
(ns puzzles.tutorial-mixed-bracket
  (:require [puzzles.y2021m04 :as p]))
(def tiny (p/distribution [1 2]))
(def tutorial-checks
  {:first-seed (= (/ 2 3) (get tiny 1))
   :normalization (= 1 (+ (get tiny 1) (get tiny 2)))
   :one-leaf (= {7 1} (p/distribution [7]))})
```

### 2021-05 Past Tens：抽字係算法，認歌係人手知識

104 對藝人、唱片資料由來源輸入 JSON，唔重新分類、排序或估唱片年份。取零起算 index 9、19、…、99 嘅唱片名，然後各取第一個詞，依原始大小寫拼接：

```text
whats The band for the #1 1973 Song My Love
```

呢個句子係程式實際從資料算出嚟，`extraction.records` 保留十張被抽中嘅唱片。由「1973 年冠軍歌 My Love」認出 **Paul McCartney & Wings** 係來源提供嘅音樂知識，冇宣稱用字串算法查出藝人；所以狀態係 `:given-solution`。一般 \(R\) 張唱片線性取樣，字串工作量隨被選唱片長度增長；唔需要網絡服務。

```clojure
(ns puzzles.tutorial-mixed-albums
  (:require [puzzles.y2021m05 :as p]))
(def records (mapv (fn [i] ["Artist" (str "Word" i " Album")]) (range 20)))
(def extracted (p/extract records))
(def tutorial-checks
  {:every-tenth (= "Word9 Word19" (:question extracted))
   :two-selected (= 2 (count (:records extracted)))})
```

### 2021-12 Robot Archery：用正確導數系統，唔照抄敘述 typo

假設靶半徑為 1，每箭距靶心嘅**半徑**均勻，唔係面積均勻。令 \(p_{n,k}(x)\) 係當前最佳距離 \(x\)，共 \(n\) 個機械人時，第 \(k\) 位最後勝出嘅機率。條件分解會產生從 0 至 \(x\) 嘅積分，加上 \((1-x)p_{n-1,k-1}(x)\)。對後一項微分必須用乘積法則。

來源敘述有漏寫導數、求和上限等 typo；以實際可執行方程為準。令六個狀態係 \(a=p_{2,1}\)、\(b=p_{3,1}\)、\(c=p_{3,2}\)、\(d=p_{4,1}\)、\(e=p_{4,2}\)、\(f=p_{4,3}\)，初值全部 0：

\[
\begin{aligned}
a'&=1-a,&b'&=1-b-c,&c'&=b-a+(1-x)a',\\
d'&=1-d-e-f,&e'&=d-b+(1-x)b',&f'&=e-c+(1-x)c'.
\end{aligned}
\]

每個 \(n\) 嘅最後一位機率用總和為 1 補回。RK4 每步取四個斜率，權重 \(1,2,2,1\)，由 0 積至 1；用 256、512 步比較，另以來源符號解喺 1 嘅閉式交叉核對：

\[
p_{4,4}(1)=-\frac{5\sqrt2}4\sin(\pi/4+1)
+e^{-1/2}\cos(\sqrt3/2)+\frac{e^{-1}}2
+\frac{5\sqrt3}3e^{-1/2}\sin(\sqrt3/2).
\]

結果約 `0.18343765086186`。回傳全部九個機率、步數、細化差及閉式差。RK4 喺光滑方程嘅全域截斷誤差為 \(O(h^4)\)，工作量 \(O(N)\)、狀態空間 \(O(1)\)。細化差同閉式差係誤差證據，唔係區間算術嘅嚴格包絡，狀態保持 `:approximate`。

```clojure
(ns puzzles.tutorial-mixed-archery
  (:require [puzzles.y2021m12 :as p]))
(def initial-derivative (p/derivative 0 [0 0 0 0 0 0]))
(def tutorial-checks
  {:initial-system (= [1 1 1 1 1 1] initial-derivative)
   :closed-value (< (js/Math.abs (- (p/closed-form) 0.18343765086176345)) 1e-12)})
```

### 2022-03 Hidden Warning：唔偷偷修補原始抽字

來源已人手列好 17 條提示、答案、對應字母群及額外字母。移植逐行保留呢四欄，將第四欄串起。呢一步只有 \(O(C)\) 字元工作，冇字典 solver，也冇扮成會自動解英文提示。

重要嘅資料矛盾要原樣呈現：來源實際抽出 `BRIGETROL`，但註解最終答案係 `BRIDGETROLL`。回傳同時包括 `:raw-extraction "BRIGETROL"` 及 `:answer "BRIDGETROLL"`，方法註明後者係人手解讀，狀態 `:given-solution`。唔可以聲稱程式已逐字抽出 BRIDGETROLL；測試特別確認兩者唔相等。

```clojure
(ns puzzles.tutorial-mixed-warning
  (:require [puzzles.y2022m03 :as p]))
(def result (p/solve))
(def tutorial-checks
  {:all-cases (= 17 (count (:rows result)))
   :raw-preserved (= "BRIGETROL" (:raw-extraction result))
   :not-falsely-identical (not= (:answer result) (:raw-extraction result))})
```

### 2022-08 A New York Minute：同時替換，八方向搵字

15×15 字陣先做一次**同時**代換：`c→d, m→c, μ→m, n→μ, p→n, f→p, a→f, z→a`。同時即係每格只查一次原字元；例如 `z` 只變 `a`，唔會沿鏈一路變成 `d`。Greek `μ` 係一個獨立字元，唔好同普通 `m` 混淆。

來源人手認出 24 個紐約地標及交通詞，包括翻譯後特別拼法 `yabars`、`bronxyoo`、`newμseum`、`chinatoon`。程式接受呢批來源詞，對每個起點、八個方向建立完整路徑，逐格比對；唔 wrap-around。所有命中路徑嘅格取**集合聯集**，重疊字只計一次，最後按由上至下、由左至右抽出未用格，轉大寫，真正算出 `LITTLEITALY`。

回傳翻譯字陣、24 詞全部命中路徑及用格數；人手認地標嘅部分有明示，狀態 `:given-solution`，但剩餘字母絕對唔係常數。若格數為 \(G\)、總搜尋詞長為 \(S\)，時間 \(O(8GS)\)，用格集合 \(O(G)\)。

```clojure
(ns puzzles.tutorial-mixed-soup
  (:require [puzzles.y2022m08 :as p]))
(def translated (p/translate ["zm"]))
(def tutorial-checks
  {:simultaneous (= [["a" "c"]] translated)
   :rightward (= [[0 0] [0 1]] (p/word-path translated "ac" [0 0] [0 1]))
   :no-wrap (nil? (p/word-path translated "ca" [0 1] [0 1]))})
```

### 2022-09 Pair Dance：首次出現順序唔等於字母排序

每個答案詞每種字母恰好出現兩次。依**第一次出現嘅順序**列不同字母，再記錄兩次出現 index 嘅差。例如 `appall`，字母順序係 `[a p l]`，距離 `[3 1 1]`。若有字母唔係兩次，`pair-pattern` 回傳 nil，唔會亂取第二個 index。

12 個原提示距離 tuple、粗體 index 同原作者揀嘅 12 個詞保留喺模組；但所有候選詞都真正掃凍結 `utils/words.txt` 生成。來源依提示語義揀 `appall`、`appeases`、`arraigning`、`chowchow`、`couscous`、`horseshoer`、`hotshots`、`intestines`、`nonordered`、`pullup`、`reappear`、`teammate`。每個都重新驗證字典成員身份及距離，粗體 index 亦係首次出現字母序列嘅零起算 index。

抽出 `pancchhenpea` 之後，程式搵長度同每字元頻率**完全相同**嘅字典詞，唔只搵「六種字母各兩次」。實際唯一命中係 `happenchance`；最後答案 `[7 7 1 7 4 4]` 再由呢個命中詞計出，冇硬填最終 pattern。

人手揀提示詞所以 `:given-solution`；候選、粗體抽字、anagram、最終距離全係計算。設字典 \(W\) 詞，詞長上限 \(L\)，直接頻率及字元位置計算最壞 \(O(WL^2)\)；本題只對長度 6、8、10 詞建候選，並線性掃 12 字母 anagram。輸出完整 12 行候選，方便查錯。

```clojure
(ns puzzles.tutorial-mixed-pairs
  (:require [puzzles.y2022m09 :as p]))
(def tutorial-checks
  {:first-occurrence-order (= [3 1 1] (p/pair-pattern "appall"))
   :reject-singletons (nil? (p/pair-pattern "abc"))
   :computed-final (= [7 7 1 7 4 4] (p/pair-pattern "happenchance"))})
```

### 2022-12 Die Agony：未知面值約束、可重訪同最早終點

輸入 6×6 整數格，起點左下 `[5 0]`，終點右上 `[0 5]`。骰仔面序為 `[top bottom up down left right]`，六個值最初全部 nil。每次向四鄰格滾，先按來源一致嘅置換轉骰，再要求

\[
\text{new tile}=\text{old tile}+(\text{step}+1)\times\text{new top}.
\]

已知面直接驗等式；未知面只有當分數差可被新步數整除先賦值。**零值係已知面值**，唔可照抄 Python `if face` 將 0 當未知；實作用 `nil?` 分辨。呢個輸入冇相鄰同值格，因此任何實際賦值都非零，修正唔會改變來源答案。

BFS 每層保存步數、座標、六面值及路徑，按來源 `[右、左、上、下]` 次序擴展。允許重訪，否則會漏正解；同一層相同座標及六面值有完全相同未來，保留第一次出現嘅路徑即可。最早終點係 32 步，最終面值 `[7 9 -3 9 5 -9]`。

搜尋係有限：每次移動差值等於正步數乘非零整數，因此步數唔大過最大相鄰絕對差，本格係 596。BFS 最壞仍指數級，粗略 \(O(4^B B)\)（保存長度 \(B\) 路徑），唔聲稱適用任意大棋盤。無解或耗盡上界會明確拋錯，唔係靠無限重試。

答案係所有**未踏過格**嘅值總和，必須將走過座標先取集合，唔可以因重訪重複扣分。格總和 9767，29 個唯一已訪格總和 7832，差 1935。驗證另外將最終六面沿逆路徑復原，然後帶住固定六面值重播每一步，確認全部分數等式、路徑及終點。

```clojure
(ns puzzles.tutorial-mixed-die
  (:require [puzzles.y2022m12 :as p]))
(def labeled [0 1 2 3 4 5])
(def right (p/tilt [0 1] labeled))
(def tutorial-checks
  {:source-orientation (= [3 2 0 1 4 5] right)
   :inverse-roll (= labeled (p/tilt [0 -1] right))
   :finite-bound (= 596 (p/step-bound))
   :first-move (= 5 (first (:die (p/move [-1 0] p/initial)) ))})
```

### 2023-12 Hall of Mirrors 2：純敘述檔唔等於有射線輸入

呢份 Python **只有 docstring**，原作者自己寫明唔使編程。佢講兩個步驟：由兩塊唔喺格中心嘅鏡之間畫出特殊光線；再將全圖當 4×4 大格，每格兩條光線配黃／紅色旗，按 semaphore 解讀出 `SEASON'S GREETINGS`。

但來源冇提供鏡座標、角度格、完整圖像、光線路徑或者逐格旗號資料。忠實移植因此係帶 `:given-solution` 嘅資訊結果，保存兩步解釋同人手訊息；**唔聲稱自動射線追蹤，更唔虛構 semaphore 輸入**。

可計算而獨立嘅小工具係八方向鏡面反射：以 45 度為單位、鏡軸 index 為 \(a\)，入射方向 \(d\) 反射為 \((2a-d)\bmod8\)。對全部 64 個入射／鏡軸組合驗證反射兩次回到原方向。呢個工具 \(O(1)\)，只驗證一般幾何規則，唔代表已解缺失圖格。

```clojure
(ns puzzles.tutorial-mixed-mirrors
  (:require [puzzles.y2023m12 :as p]))
(def tutorial-checks
  {:diagonal-reflection (= 2 (p/reflect-direction 0 1))
   :involution (= 7 (p/reflect-direction (p/reflect-direction 7 3) 3))
   :manual-status (= :given-solution (:status (p/solve)))})
```

### 驗證範圍同限制

`mixed-ports.test.mjs` 先只編譯呢十題及自己 helper，再逐題用 `runModule` 隔離完整執行，冇全域重編譯、冇 Python、冇下載新資料。之後獨立測試角度中點積分及固定種子模擬、逐輪淘汰賽機率、原始 ticker 全表、唱片抽取、ODE 機率總和與四階收斂、原始額外字母、逐條八方向路徑、完整字典候選及頻率 anagram、每步骰面分數及唯一訪格總和、64 組反射。

手動資料唔可以被呢啲驗證變成「已全自動求得」：認歌、英文提示選詞、地標辨認及缺失圖像嘅旗語訊息，仍然按上面各節明確標記。
