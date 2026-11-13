(ns figgie.app
  (:require [su.core :as su :refer [defc]]
            [figgie.model :as model]
            [figgie.report :as report-io]))

(defonce state (atom {:tab :research :book nil :report nil :report-error nil
                      :prior 0.5 :like-up 0.6 :like-down 0.4 :quantity 0.25 :move 10
                      :signal 0.5 :fill-wrong 0.8
                      :n-spade 5 :n-club 2 :n-heart 2 :n-diamond 1}))

(def tabs [:research :math :figgie])

(defn fixed [n] (if (js/Number.isFinite n) (.toFixed n 4) "—"))
(defn percent [p] (str (.toFixed (* p 100) 2) "%"))

(defn sync-inputs! []
  (let [app (js/document.querySelector "lob-app")]
    (when app
      (.forEach (.querySelectorAll (.-shadowRoot app) "input[type=number]")
                (fn [input]
                  (let [value (.getAttribute input "value")]
                    (when (and value (not= (.-value input) value))
                      (set! (.-value input) value))))))))

(defn change! [key value]
  (swap! state assoc key value)
  (sync-inputs!))

(defn control [key label value minimum maximum step]
  [:label {:for (name key)} label
   [:input {:id (name key) :type "number" :value value :min minimum :max maximum :step step
            :on-change (fn [e] (change! key (.-valueAsNumber (.-target e))))}]])

(defn reset-lab! []
  (swap! state assoc :prior 0.5 :like-up 0.6 :like-down 0.4 :quantity 0.25 :move 10
         :signal 0.5 :fill-wrong 0.8
         :n-spade 5 :n-club 2 :n-heart 2 :n-diamond 1
         :bid-size (:size (first (:bids (:book @state))))
         :ask-size (:size (first (:asks (:book @state)))))
  (sync-inputs!))

(defn scenario [s]
  (-> (:book s) (assoc-in [:bids 0 :size] (:bid-size s)) (assoc-in [:asks 0 :size] (:ask-size s))))

(defn stat-box [label value]
  [:div.stat [:small label] [:strong value]])

(defn level-row [b a]
  [:tr [:td (str (:price b))] [:td (str (:size b))] [:td (str (:orders b))]
   [:td (str (:price a))] [:td (str (:size a))] [:td (str (:orders a))]])

(defn book-table [book]
  [:details [:summary "展開完整 20 層盤口"]
   [:div.table-wrap
    [:table [:caption "只修改最佳價 sz；其餘價位沿用來源 snapshot"]
     [:thead [:tr (map (fn [x] [:th x]) ["Bid px" "Bid BTC" "Bid n" "Ask px" "Ask BTC" "Ask n"])]]
     [:tbody (map level-row (:bids book) (:asks book))]]]])

(defn book-panel [s book features]
  [:section.panel
   [:h3 "01 / 真實 L2 起點，可核對的特徵"]
   [:p (str "來源：" (get-in book [:source :file]) " 第 1 行 · " (get-in book [:source :exchangeTime]) " · BTC")]
   [:p.muted "由真實 20 × 2 層 snapshot 起步；修改最佳價數量後係反事實情景，唔係另一段市場實測。n 係訂單數，唔係人數；sz 係掛單量，唔係成交量。"]
   [:div.hand-inputs
    (control :bid-size "最佳買價數量（BTC）" (:bid-size s) 0.00001 nil 0.01)
    (control :ask-size "最佳賣價數量（BTC）" (:ask-size s) 0.00001 nil 0.01)]
   (if (:error features)
     [:p.error {:role "alert"} (:error features)]
     [:div.stats (stat-box "Mid" (fixed (:mid features)))
      (stat-box "Spread" (fixed (:spread features)))
      (stat-box "Depth imbalance" (fixed (:imbalance features)))
      (stat-box "Microprice" (fixed (:microprice features)))])
   [:p.formula "m=(bid₁+ask₁)/2；I=(Σbid size−Σask size)/(Σbid size+Σask size)；micro=(ask₁×bid size₁+bid₁×ask size₁)/(bid size₁+ask size₁)"]
   [:p "Microprice 係當刻隊列加權代理，唔係已知的未來合理價；imbalance 唔可以直接當成上升機率。"]
   (book-table book)])

(defn bayes-panel [s posterior]
  [:section.panel
   [:h3 "02 / 貝葉斯：訊號只係證據，唔係答案"]
   [:p "Figgie 啟發的是由私人／市場資訊更新信念的方法；呢個項目唔再包含卡牌遊戲。H 代表某個 horizon 上升，E 代表觀測到的 L2 訊號。"]
   [:p.error "教學假設，唔係訓練結果：likelihood 由你指定，唔係由 imbalance 自動推導，亦未經歷史驗證。實測模型使用上／平／落三類；此處只示範 H 與非 H。"]
   [:div.hand-inputs
    (control :prior "P(H)：先驗" (:prior s) 0 1 0.05)
    (control :like-up "P(E | H)" (:like-up s) 0 1 0.05)
    (control :like-down "P(E | 非 H)" (:like-down s) 0 1 0.05)]
   [:p.formula "P(H|E) = P(H)P(E|H) / [P(H)P(E|H)+(1−P(H))P(E|非 H)]"]
   (if (:error posterior)
     [:p.error {:role "alert"} (:error posterior)]
     [:div.stats (stat-box "更新後 P(H | E)" (percent (:up posterior)))
      (stat-box "P(E)" (percent (:evidence posterior)))])
   [:details [:summary "逆向選擇：要對『有人肯成交』再作條件化"]
    [:p "假設 P(上升)=0.5，但 P(有人賣畀你|上升)=0.2、P(有人賣畀你|不上升)=0.8。見到賣方接受後，上升後驗係 0.2。呢啲係示範假設，snapshots 冇足夠資訊辨認真實接受機率。"]
    [:p "深度減少可以來自成交、撤單、改價或可見範圍移動；唔能夠據此斷言 spoofing。"]]])

(defn sweep-result [label result]
  [:div [:h4 label]
   (if (:error result)
     [:p.error {:role "alert"} (:error result)]
     [:p (str "總金額 " (fixed (:cost result)) "；VWAP " (fixed (:vwap result))
              "；用到 " (:levels result) " 層；最後價位 " (fixed (:worst result)))])])

(defn execution-panel [s book features posterior]
  (let [buy (model/sweep (:asks book) (:quantity s))
        sell (model/sweep (:bids book) (:quantity s))
        expected (when (and (not (:error buy)) (not (:error features)) (not (:error posterior)))
                   (model/expected-markout (:up posterior) (:move s) (:mid features) (:vwap buy)))]
    [:section.panel
     [:h3 "03 / 邊際價值：方向啱，唔等於成交後有利"]
     [:div.hand-inputs
      (control :quantity "假想即時交易數量（BTC）" (:quantity s) 0.00001 nil 0.01)
      (control :move "假設未來上下幅度（bps）" (:move s) 0 1000 1)]
     (sweep-result "向賣盤買入" buy)
     (sweep-result "向買盤賣出" sell)
     [:p.formula "C(q)=Σ priceᵢ×filled sizeᵢ；VWAP=C(q)/q；邊際成本由下一個被消耗價位決定。"]
     [:p.muted "只計可見 snapshot 的即時靜態 sweep。無排隊、無補單、無隱藏深度、無市場反應，唔係預測將來一定成交。超出可見深度會報錯，唔會外推。"]
     (when expected
       [:div.stats (stat-box "假設條件期望 future mid" (fixed (:future-mid expected)))
        (stat-box "相對買入 VWAP 的假設 markout（bps）" (fixed (:bps expected)))])
     [:p "教學條件期望假設未來 mid 只會上／落同一幅度。markout 已包含目前跨 spread／深度成本，未扣費用或延遲，唔係實測收益。"]]))

(defn math-view [s]
  (let [book (scenario s) features (model/features book)
        posterior (model/bayes (:prior s) (:like-up s) (:like-down s))]
    [:div {:role "tabpanel" :id "math-panel" :aria-labelledby "math-tab"}
     [:section.intro [:p.eyebrow "L2 DATA → BELIEFS → CONDITIONAL VALUE → DECISIONS"]
      [:h2 "用訂單簿研究資訊，而唔係模擬卡牌。"]
      [:p "由真實 BTC 盤口出發，將 Jane Street Figgie 背後的推斷、條件期望與逆向選擇思想，變成可以核對的市場微結構實驗。"]
      [:button {:type "button" :on-click (fn [_] (reset-lab!))} "還原真實盤口與教學假設"]]
     (book-panel s book features)
     [:div.split (bayes-panel s posterior) (execution-panel s book features posterior)]]))

(defn- path [o & ks] (reduce (fn [x k] (when x (aget x k))) o ks))

(defn pct1 [x] (if (js/Number.isFinite x) (str (.toFixed (* x 100) 1) "%") "—"))
(defn ci-text [ci]
  (if ci (str (pct1 (.-estimate ci)) " [" (pct1 (.-low ci)) ", " (pct1 (.-high ci)) "]") "—"))
(defn excludes-half? [ci] (boolean (and ci (or (> (.-low ci) 0.5) (< (.-high ci) 0.5)))))
(defn ci-cell [ci]
  [:td (ci-text ci) (when (excludes-half? ci) [:strong {:title "95% 區間不包含 50%"} " ◆"])])

(defn summary-row [h]
  (let [hold (.-holdout h)
        price (path h "holdoutUncertainty" "price" "directionAccuracy")
        combined (path h "holdoutUncertainty" "combined" "directionAccuracy")
        gain (path h "holdoutUncertainty" "combined" "logLossGainVsPrior")]
    [:tr {:class (when (or (excludes-half? price) (excludes-half? combined)) "flag")}
     [:th {:scope "row"} (.-label h)]
     [:td (if hold (str (.-testN hold)) "—")]
     [:td (if hold (.toFixed (.-thresholdBps hold) 1) "—")]
     (ci-cell price) (ci-cell combined)
     [:td (if gain (ci-text gain) "—")]]))

(defn summary-table [report]
  [:div.table-wrap
   [:table [:caption "持出期（最後 15% 時間）一次過計分；95% 區塊 bootstrap 區間。◆ ＝ 方向準確率區間不包含 50%。"]
    [:thead [:tr (map (fn [x] [:th {:scope "col"} x])
                      ["視野" "持出 n" "平市門檻 bps" "價格 方向準確率" "組合 方向準確率" "組合 log-loss 增益（對先驗）"])]]
    [:tbody (map summary-row (.-horizons report))]]])

(defn variant-row [label variant]
  [:tr [:th {:scope "row"} label] [:td (str (or (.-n variant) "—"))]
   [:td (pct1 (.-accuracy variant))] [:td (pct1 (.-balancedAccuracy variant))]
   [:td (if (js/Array.isArray (.-classRecall variant))
          (.join (.map (.-classRecall variant) pct1) " / ") "—")]
   [:td (fixed (.-logLoss variant))] [:td (fixed (.-maeBps variant))] [:td (fixed (.-ece variant))]])

(defn horizon-detail [h]
  [:details [:summary (str (.-label h) " · " (.-status h) "（4 個模型的持出期指標）")]
   (when (.-reason h) [:p (.-reason h)])
   [:p.muted (str "嶺迴歸強度 λ=" (or (.-chosenLambda h) "—") "（只由開發折數選出）；類別召回順序 下 / 平 / 上。")]
   [:div.table-wrap
    [:table [:caption "accuracy、召回為百分比；MAE 為 bps；ECE 為校準誤差；— 代表缺值而非零"]
     [:thead [:tr (map (fn [x] [:th {:scope "col"} x])
                       ["模型" "n" "Accuracy" "Balanced" "召回 下/平/上" "Log loss" "MAE" "ECE"])]]
     [:tbody (map (fn [pair] (variant-row (aget pair 0) (aget pair 1)))
                  (js/Object.entries (or (.-holdoutVariants h) #js {})))]]]])

(defn report-results [report]
  (let [data (.-dataset report)]
    [:div
     [:section.panel [:h3 "八個視野總表"]
      (summary-table report)]
     [:section.panel [:h3 "各視野詳細指標"]
      (map horizon-detail (.-horizons report))]
     [:section.panel [:h3 "已載入的研究資料"]
      [:p (str (.-start data) " → " (.-end data))]
      [:div.stats (stat-box "Snapshots" (str (.-snapshots data)))
       (stat-box "Minute rows" (str (.-minuteRows data)))
       (stat-box "Audited books" (str (or (.-auditedBooks data) "—")))
       (stat-box "Excluded stale arrivals" (str (or (.-lateSnapshots data) "—")))]
      [:details [:summary "資料來源 SHA-256 與研究 protocol"]
       [:pre (js/JSON.stringify #js {:dataset data :protocol (.-protocol report)} nil 2)]]]]))

(defn research-view [s]
  [:div {:role "tabpanel" :id "research-panel" :aria-labelledby "research-tab"}
   [:section.intro [:p.eyebrow "EIGHT HORIZONS / HOLDOUT EVIDENCE"]
    [:h2 "盤口究竟有冇額外預測力？"]
    [:p "持出期＝最後 15% 時間，只計分一次；模型強度只由開發折數揀選。準確率唔等於獲利。"]]
   [:section.panel
    [:div.horizons (map (fn [h] [:span.pill h]) model/horizons)]
    [:p.error "研究唔等於獲利：未計費用、滑點、延遲、排隊或成交概率。重疊標籤唔係獨立樣本（所以用區塊 bootstrap），亦唔保證將來有增益。"]
    [:p "預設載入本項目真實歷史預測結果（forecast.json）。每日指滾動 24h、每週指滾動 7 日；較長視野的持出區塊少，區間好闊，結論要保守。"]]
   [:section.panel [:h3 "載入另一份預測報告"]
    [:label {:for "report-file"} "選擇 forecast.json（formatVersion: 2，最多 20 MB）"
     [:input {:id "report-file" :type "file" :accept ".json,application/json"
              :on-change (fn [e] (report-io/upload-report e
                                  (fn [r] (swap! state assoc :report r :report-error nil))
                                  (fn [message] (swap! state assoc :report nil :report-error message))))}]]
    [:p.muted "檔案只在瀏覽器記憶體讀取，不上傳。重整會還原隨 app 建置的預測報告。"]
    (when (:report-error s) [:p.error {:role "alert"} (:report-error s)])
    (when (:report s) [:button {:type "button" :on-click (fn [_] (swap! state assoc :report nil :report-error nil))} "清除報告"])]
   (if (:report s) (report-results (:report s))
       [:div.empty {:role "status"} [:strong "尚未載入研究結果"] [:p "請選擇研究程式產生的 formatVersion: 2 報告。"]])])

(defn signal-likelihood
  "P(E|上升)，E 為真實盤口方向；強度 s 屬教學假設。"
  [imbalance strength]
  (+ 0.5 (/ (* strength imbalance) 2)))

(defn figgie-numbers [s]
  (let [book (scenario s) f (model/features book)]
    (when-not (:error f)
      (let [lu (signal-likelihood (:imbalance f) (:signal s))
            post (model/bayes (:prior s) lu (- 1 lu))
            buy (model/sweep (:asks book) (:quantity s))
            fill-wrong (:fill-wrong s)
            bid (:price (first (:bids book)))
            filled (when-not (:error post)
                     (model/bayes (:up post) (- 1 fill-wrong) fill-wrong))]
        {:f f :lu lu :post post :buy buy :bid bid :filled filled
         :half-bps (model/half-spread-bps f)
         :cond-buy (when-not (or (:error post) (:error buy))
                     (model/expected-markout (:up post) (:move s) (:mid f) (:vwap buy)))
         :rest-all (when-not (:error post)
                     (model/expected-markout (:up post) (:move s) (:mid f) bid))
         :rest-fill (when (and filled (not (:error filled)))
                      (model/expected-markout (:up filled) (:move s) (:mid f) bid))}))))

(defn bayes-step [s n]
  (let [{:keys [f lu post]} n side (if (>= (:imbalance f) 0) "買盤較厚" "賣盤較厚")]
    [:section.panel
     [:h3 "A / 貝葉斯更新：真實盤口當作證據"]
     [:p (str "真實 snapshot 的深度 imbalance I＝" (fixed (:imbalance f)) "，即 E＝「" side "」。假設訊號強度 s，令 P(E | 上升)＝0.5＋s·I/2，P(E | 唔升)＝1−該值。")]
     [:div.hand-inputs
      (control :prior "先驗 P(上升)" (:prior s) 0 1 0.05)
      (control :signal "訊號強度 s（0＝冇用）" (:signal s) 0 1 0.1)]
     [:p.formula (str "似然 P(E|上升)＝" (fixed lu) "；P(E|唔升)＝" (fixed (- 1 lu)))]
     (if (:error post)
       [:p.error {:role "alert"} (:error post)]
       [:div.stats (stat-box "先驗 P(上升)" (percent (:prior s)))
        (stat-box "後驗 P(上升 | E)" (percent (:up post)))
        (stat-box "證據 P(E)" (percent (:evidence post)))])
     [:p.muted "s 係教學假設，唔係由歷史訓練；預測結果見「01 預測結果」，盤口訊號喺長視野其實好弱。"]]))

(defn expectation-step [s n]
  (let [{:keys [post buy cond-buy f]} n]
    [:section.panel
     [:h3 "B / 條件期望：後驗 × 幅度 − 成本"]
     [:div.hand-inputs
      (control :move "假設未來上下幅度（bps）" (:move s) 0 1000 1)
      (control :quantity "假想買入數量（BTC）" (:quantity s) 0.00001 nil 0.01)]
     [:p.formula "E[未來 mid] = mid·(1 + (2P−1)·幅度)；markout = E[未來 mid]/VWAP − 1"]
     (cond (:error post) [:p.error {:role "alert"} (:error post)]
           (:error buy) [:p.error {:role "alert"} (:error buy)]
           :else [:div.stats (stat-box "VWAP（賣盤 sweep）" (fixed (:vwap buy)))
                  (stat-box "E[未來 mid]" (fixed (:future-mid cond-buy)))
                  (stat-box "買入 markout（bps）" (fixed (:bps cond-buy)))
                  (stat-box "Spread（bps of mid）" (fixed (* 2 (:half-bps n))))])
     [:p.muted "方向機率高過 50% 都未必贏：期望值要同時睇幅度同 spread／深度成本。未扣費用及延遲。"]]))

(defn adverse-step [s n]
  (let [{:keys [post filled half-bps rest-all rest-fill]} n]
    [:section.panel
     [:h3 "C / 逆向選擇：掛喺最佳買價，成交往往代表你錯咗"]
     [:p "掛買單賺到半個 spread，但市價下跌時先更易被打中。假設『價格其實跌』時成交機率 q，『升』時只有 1−q，成交本身就係新證據，要再作一次貝葉斯更新。"]
     [:div.hand-inputs (control :fill-wrong "P(成交 | 價格跌) = q" (:fill-wrong s) 0 1 0.05)]
     (cond (:error post) [:p.error {:role "alert"} (:error post)]
           (:error filled) [:p.error {:role "alert"} (:error filled)]
           :else [:div.stats (stat-box "成交前 P(上升)" (percent (:up post)))
                  (stat-box "成交後 P(上升 | 成交)" (percent (:up filled)))
                  (stat-box "半個 spread（bps）" (fixed half-bps))
                  (stat-box "成交後期望 markout（bps）" (fixed (:bps rest-fill)))])
     (when (and rest-all (not (:error post)) (not (:error filled)))
       [:p (str "冇成交篩選時，掛單 markout ≈ " (fixed (:bps rest-all)) " bps；計入成交篩選後為 "
                (fixed (:bps rest-fill)) " bps（兩者都已包含半個 spread " (fixed half-bps)
                " bps 嘅收益；假設幅度 " (fixed (:move s)) " bps）。")])
     [:p.muted "q 係示範假設，snapshots 冇足夠資訊辨認真實成交機率；唔係做市建議。"]]))

(def suit-labels {:spade "♠ 黑桃" :club "♣ 梅花" :heart "♥ 紅心" :diamond "♦ 方塊"})

(defn suit-row [suit twelve goal]
  [:tr [:td (suit-labels suit)] [:td (percent (get twelve suit))] [:td (percent (get goal suit))]])

(defn cards-step [s]
  (let [counts [(:n-spade s) (:n-club s) (:n-heart s) (:n-diamond s)]
        post (model/suit-posterior counts)]
    [:section.panel
     [:h3 "步驟 1 / Figgie 原版：由自己 10 張牌推斷隱藏嘅牌組"]
     [:p "Figgie 有 40 張牌：一個花色 12 張，同色另一花色 10 張（目標花色），另外兩個花色係 10 張同 8 張。你只見到自己 10 張，要估邊個花色有 12 張。先驗：8 種配置機會均等；似然：每個花色 C(花色張數, 你手上張數) 相乘。"]
     [:div.hand-inputs
      (control :n-spade "♠ 黑桃" (:n-spade s) 0 10 1)
      (control :n-club "♣ 梅花" (:n-club s) 0 10 1)
      (control :n-heart "♥ 紅心" (:n-heart s) 0 10 1)
      (control :n-diamond "♦ 方塊" (:n-diamond s) 0 10 1)]
     (if (:error post)
       [:p.error {:role "alert"} (:error post)]
       [:div.table-wrap
        [:table [:caption "後驗：隱藏資訊嘅概率"]
         [:thead [:tr (map (fn [x] [:th x]) ["花色" "P(呢個係 12 張)" "P(呢個係目標花色)"])]]
         [:tbody (map (fn [suit] (suit-row suit (:twelve post) (:goal post))) model/suits)]]])
     [:p.muted "睇到 5 張黑桃，黑桃係 12 張嘅概率升高，目標花色就推向同色嘅梅花。冇一手牌可以令你百分百肯定，所以要報價而唔係梭哈。"]]))

(defn book-reading-step [s n]
  (let [book (scenario s) f (:f n)
        bid-depth (reduce + (map :size (:bids book)))
        ask-depth (reduce + (map :size (:asks book)))]
    [:section.panel
     [:h3 "步驟 2 / 類比：盤口就係你手上嘅牌"]
     [:p "喺 Figgie 你由「自己手牌」推斷隱藏牌組；喺 L2 你由「20 層買賣盤」推斷隱藏嘅下一步方向。兩者都係部分資訊，所以都用貝葉斯。"]
     [:div.stats (stat-box "買盤總量 B（BTC）" (fixed bid-depth))
      (stat-box "賣盤總量 A（BTC）" (fixed ask-depth))
      (stat-box "不平衡 I＝(B−A)/(B+A)" (fixed (:imbalance f)))
      (stat-box "Mid＝(買一＋賣一)/2" (fixed (:mid f)))
      (stat-box "Microprice" (fixed (:microprice f)))
      (stat-box "Spread（USD）" (fixed (:spread f)))]
     [:div.table-wrap
      [:table [:caption "Figgie 同 L2 逐項對應"]
       [:thead [:tr (map (fn [x] [:th x]) ["Figgie" "數學" "L2 盤口"])]]
       [:tbody
        [:tr [:td "自己手牌嘅花色分佈"] [:td "似然 P(證據 | 假設)"] [:td "不平衡 I、microprice"]]
        [:tr [:td "邊個花色係 12 張"] [:td "後驗 P(假設 | 證據)"] [:td "P(下一步上升 | 盤口)"]]
        [:tr [:td "一張目標牌值幾多"] [:td "條件期望"] [:td "公平價 mid／microprice"]]
        [:tr [:td "報價即刻俾人接"] [:td "逆向選擇"] [:td "掛單成交後方向對你不利"]]
        [:tr [:td "持牌集中、買賣差價"] [:td "邊際成本"] [:td "spread、sweep VWAP"]]]]]]))

(defn figgie-view [s]
  (let [n (figgie-numbers s)]
    [:div {:role "tabpanel" :id "figgie-panel" :aria-labelledby "figgie-tab"}
     [:section.intro [:p.eyebrow "FIGGIE IDEAS ON A REAL ORDER BOOK"]
      [:h2 "Figgie 數學：由真實盤口學三個概念。"]
      [:p "先用 Figgie 手牌學貝葉斯（步驟 1），再類比到真實 BTC L2 snapshot（步驟 2），最後睇更新、條件期望同逆向選擇點樣連成一條鏈（A／B／C）。盤口輸入同「02 L2 數學實驗」共用。"]
      [:button {:type "button" :on-click (fn [_] (reset-lab!))} "還原真實盤口與教學假設"]]
     (if n
       [:div (cards-step s) (book-reading-step s n)
        (bayes-step s n) (expectation-step s n) (adverse-step s n)]
       [:p.error {:role "alert"} "盤口無效，無法計算。"])]))

(defn tab-index [tab] (count (take-while (fn [t] (not= t tab)) tabs)))

(defn tab-key! [e]
  (let [key (.-key e) i (tab-index (:tab @state)) n (count tabs)
        tab (cond (= key "Home") (first tabs) (= key "End") (last tabs)
                  (= key "ArrowRight") (nth tabs (mod (inc i) n))
                  (= key "ArrowLeft") (nth tabs (mod (dec i) n))
                  :else nil)]
    (when tab
      (.preventDefault e)
      (change! :tab tab)
      (.focus (.querySelector (.-shadowRoot (js/document.querySelector "lob-app"))
                             (str "#" (name tab) "-tab"))))))

(defn tab-button [tab panel label active]
  [:button {:id (str (name tab) "-tab") :type "button" :role "tab" :aria-selected (= active tab)
            :aria-controls panel :tabindex (if (= active tab) 0 -1) :on-keydown tab-key!
            :on-click (fn [_] (change! :tab tab))} label])

(defn app-view [s]
  [:div.shell
   [:header.masthead
    [:div [:p.eyebrow "KISO × SU / BTC LEVEL 2"] [:h1 "Figgie · L2 Lab"]
     [:p.muted "研究資訊、條件價值與預測限制；不是卡牌遊戲。"]]
    [:span.badge "20 層雙邊盤口 · 8 個預測視野"]]
   [:nav.tabs {:role "tablist" :aria-label "實驗室"}
    (tab-button :research "research-panel" "01  預測結果" (:tab s))
    (tab-button :math "math-panel" "02  L2 數學實驗" (:tab s))
    (tab-button :figgie "figgie-panel" "03  Figgie 數學" (:tab s))]
   [:main (case (:tab s) :math (math-view s) :figgie (figgie-view s) (research-view s))]
   [:footer "Kiso-compiled ClojureScript + su · 本研究不構成投資建議。"]])

(defc lob-app [] [:div (fn [] (app-view @state))])

(defn start [report example]
  (let [book (js->clj example :keywordize-keys true)]
    (swap! state assoc :report report :book book
           :bid-size (:size (first (:bids book))) :ask-size (:size (first (:asks book)))))
  (su/mount (js/document.getElementById "app") [::lob-app]))
