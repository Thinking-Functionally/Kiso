(ns figgie.model)

(def horizons ["5m" "10m" "15m" "30m" "1h" "4h" "24h" "7d"])

(defn probability? [x]
  (and (js/Number.isFinite x) (<= 0 x) (<= x 1)))

(defn bayes [prior likelihood-up likelihood-down]
  (if (not (every? probability? [prior likelihood-up likelihood-down]))
    {:error "先驗及 likelihood 必須介乎 0 同 1。"}
    (let [up (* prior likelihood-up)
          down (* (- 1 prior) likelihood-down)
          evidence (+ up down)]
      (if (= evidence 0)
        {:error "呢個證據的機率為零，後驗未定義；唔可以當成 0%。"}
        {:up (/ up evidence) :down (/ down evidence) :evidence evidence}))))

(defn valid-level? [level]
  (and (js/Number.isFinite (:price level)) (> (:price level) 0)
       (js/Number.isFinite (:size level)) (> (:size level) 0)
       (js/Number.isInteger (:orders level)) (> (:orders level) 0)))

(defn sorted-side? [side descending?]
  (and (seq side) (every? valid-level? side)
       (every? (fn [pair] (if descending? (> (first pair) (second pair)) (< (first pair) (second pair))))
               (partition 2 1 (map :price side)))))

(defn valid-book? [book]
  (and (sorted-side? (:bids book) true) (sorted-side? (:asks book) false)
       (< (:price (first (:bids book))) (:price (first (:asks book))))))

(defn features [book]
  (if (not (valid-book? book))
    {:error "需要正數價格／數量、整數訂單數、排序正確而未交叉的雙邊盤口。"}
    (let [bid (first (:bids book)) ask (first (:asks book))
          bid-depth (reduce + (map :size (:bids book)))
          ask-depth (reduce + (map :size (:asks book)))
          bid-n (reduce + (map :orders (:bids book)))
          ask-n (reduce + (map :orders (:asks book)))]
      {:mid (/ (+ (:price bid) (:price ask)) 2)
       :spread (- (:price ask) (:price bid))
       :imbalance (/ (- bid-depth ask-depth) (+ bid-depth ask-depth))
       :count-imbalance (/ (- bid-n ask-n) (+ bid-n ask-n))
       :microprice (/ (+ (* (:price ask) (:size bid)) (* (:price bid) (:size ask)))
                      (+ (:size bid) (:size ask)))})))

(defn half-spread-bps
  "半個 spread（bps of mid）。避免三參數 `/`：Kiso 編譯後會得出錯誤結果。"
  [f]
  (* 10000 (/ (/ (:spread f) 2) (:mid f))))

(defn sweep [side quantity]
  (if (or (not (js/Number.isFinite quantity)) (<= quantity 0) (not (seq side))
          (not (every? valid-level? side)))
    {:error "交易數量必須係有限正數；可見價位亦必須有效。"}
    (let [available (reduce + (map :size side))]
      (if (> quantity available)
        {:error "超出可見深度：無法估計完整成交成本，唔會向隱藏價位外推。" :available available}
        (loop [levels side filled 0 cost 0 used 0 worst nil]
          (if (>= filled quantity)
            {:quantity quantity :cost cost :vwap (/ cost quantity) :levels used :worst worst}
            (let [level (first levels)
                  next-filled (min quantity (+ filled (:size level)))
                  taken (- next-filled filled)]
              (recur (rest levels) next-filled (+ cost (* taken (:price level)))
                     (inc used) (:price level)))))))))

(defn expected-markout [posterior move-bps mid vwap]
  (if (or (not (probability? posterior))
          (not (every? js/Number.isFinite [move-bps mid vwap]))
          (< move-bps 0) (>= move-bps 10000) (<= mid 0) (<= vwap 0))
    {:error "條件期望需要有效機率、正數價格及介乎 0（包括）同 10000（不包括）bps 的假設波幅。"}
    (let [future-mid (* mid (+ 1 (/ (* (- (* 2 posterior) 1) move-bps) 10000)))]
      {:future-mid future-mid :bps (* 10000 (- (/ future-mid vwap) 1))})))

(defn binom [n k]
  (if (or (< k 0) (> k n))
    0
    (reduce (fn [acc i] (/ (* acc (- n i)) (inc i))) 1 (range k))))

(def suits [:spade :club :heart :diamond])
(def partner {:spade :club :club :spade :heart :diamond :diamond :heart})

(defn configuration [twelve big-first?]
  (let [goal (partner twelve)
        others (filter (fn [s] (and (not= s twelve) (not= s goal))) suits)
        a (first others) b (second others)]
    {:twelve twelve :goal goal
     :sizes {twelve 12 goal 10 a (if big-first? 10 8) b (if big-first? 8 10)}}))

(def configurations
  (vec (mapcat (fn [s] [(configuration s true) (configuration s false)]) suits)))

(defn config-weight [counts config]
  (reduce * (map (fn [suit k] (binom (get (:sizes config) suit) k)) suits counts)))

(defn share [weights key total]
  (into {} (map (fn [suit]
                  [suit (/ (reduce + (map (fn [c w] (if (= (key c) suit) w 0)) configurations weights))
                           total)])
                suits)))

(defn suit-posterior
  "Figgie：由自己 10 張牌嘅花色分佈，對 8 種牌組配置（哪個花色 12 張，另兩花色係 10／8 定 8／10）作貝葉斯更新。先驗均勻；似然 ∝ ∏ C(花色張數, 手上張數)。"
  [counts]
  (if (not (and (= (count counts) 4) (every? js/Number.isInteger counts)
                (every? (fn [k] (>= k 0)) counts) (= (reduce + counts) 10)))
    {:error "4 個花色合共必須係 10 張非負整數。"}
    (let [weights (mapv (fn [c] (config-weight counts c)) configurations)
          total (reduce + weights)]
      (if (= total 0)
        {:error "呢手牌喺任何配置下機率都係零。"}
        {:twelve (share weights :twelve total) :goal (share weights :goal total)}))))
