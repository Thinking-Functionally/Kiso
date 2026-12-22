(ns scalp-watch.shadow-research)

(def default-cost-bps [0 2 5 10 20])
(def default-reference-targets [2 5 10])
(def default-early-closes {"2026-11-27" 780})
(def module-names ["parity" "costs" "reference-orb" "statistics" "early-close" "optimization" "paper-findings" "fixed-index-microstructure" "dynamic-exits" "entry-confirmation" "index-regime-exits" "baseline-improvements" "baseline-tail-close"])

(defn finite-number? [value]
  (and (number? value)
       (= value value)
       (not (= value js/Infinity))
       (not (= value (- 0 js/Infinity)))))

(defn number-value [value fallback]
  (if (finite-number? value) value fallback))

(defn normalize-number-list [value fallback min-value max-value limit]
  (let [values (if (sequential? value) value fallback)]
    (vec (take limit (map #(max min-value (min max-value (number-value % 0))) values)))))

(defn normalize-early-closes [value]
  (reduce (fn [out [day minute]]
            (if (and (re-matches #"\d{4}-\d{2}-\d{2}" (str day))
                     (integer? minute)
                     (>= minute 570)
                     (<= minute 960))
              (assoc out (str day) minute)
              out))
          {}
          value))

; Converts the host boundary into a bounded, explicitly typed research config.
(defn normalize-config [options]
  (let [modules (get options :shadowResearch (get options :shadow-research {}))
        enabled (get modules :enabled modules)
        sample-count (number-value (get modules :bootstrapSamples
                                        (get modules :bootstrap-samples 500)) 500)
        seed (number-value (get modules :seed 20261201) 20261201)
        configured-closes (get modules :earlyCloseByDay
                               (get modules :early-close-by-day {}))]
    {:enabled
     (reduce (fn [out module-name]
               (assoc out module-name
                      (let [camel-key (case module-name
                                        "reference-orb" :referenceOrb
                                        "early-close" :earlyClose
                                        "paper-findings" :paperFindings
                                        "fixed-index-microstructure" :fixedIndexMicrostructure
                                        "dynamic-exits" :dynamicExits
                                        "entry-confirmation" :entryConfirmation
                                        "index-regime-exits" :indexRegimeExits
                                        "baseline-improvements" :baselineImprovements
                                        "baseline-tail-close" :baselineTailClose
                                        (keyword module-name))
                            default-value (and (not= module-name "dynamic-exits")
                                               (not= module-name "entry-confirmation")
                                               (not= module-name "index-regime-exits")
                                               (not= module-name "baseline-improvements")
                                               (not= module-name "baseline-tail-close"))
                            value (get enabled (keyword module-name)
                                       (get enabled camel-key default-value))]
                        (if (boolean? value) value default-value))))
             {} module-names)
     :cost-bps (normalize-number-list
                (get modules :costBps (get modules :cost-bps default-cost-bps))
                default-cost-bps 0 500 20)
     :reference-targets (normalize-number-list
                         (get modules :referenceTargets
                              (get modules :reference-targets default-reference-targets))
                         default-reference-targets 0.1 20 20)
     :bootstrap-samples (max 10 (min (int sample-count) 5000))
     :seed (int seed)
     :early-close-by-day (merge default-early-closes
                                (normalize-early-closes configured-closes))}))

(defn mean [values]
  (if (empty? values)
    0
    (/ (reduce + 0 values) (count values))))

(defn standard-deviation [values]
  (if (< (count values) 2)
    0
    (let [average (mean values)]
      (js/Math.sqrt
       (/ (reduce + 0 (map #(* (- % average) (- % average)) values))
          (dec (count values)))))))

(defn position-r [position]
  (number-value (get position :netR (get position :net-r (get position :r 0))) 0))

(defn r-values [positions]
  (vec (map position-r positions)))

(defn maximum-drawdown [values]
  (:drawdown
   (reduce (fn [{:keys [running peak drawdown]} value]
             (let [next-running (+ running value)
                   next-peak (max peak next-running)]
               {:running next-running
                :peak next-peak
                :drawdown (min drawdown (- next-running next-peak))}))
           {:running 0 :peak 0 :drawdown 0}
           values)))

(defn longest-loss-run [values]
  (:longest
   (reduce (fn [{:keys [current longest]} value]
             (let [next-current (if (<= value 0) (inc current) 0)]
               {:current next-current
                :longest (max longest next-current)}))
           {:current 0 :longest 0}
           values)))

(defn summarize-positions [positions]
  (let [values (r-values positions)
        wins (filter pos? values)
        losses (filter #(<= % 0) values)
        average-win (mean wins)
        average-loss (if (empty? losses) 0 (js/Math.abs (mean losses)))
        expectancy (mean values)
        deviation (standard-deviation values)
        count-value (count values)]
    {:trades count-value
     :wins (count wins)
     :winRate (if (= count-value 0) 0 (* 100 (/ (count wins) count-value)))
     :totalR (reduce + 0 values)
     :averageR expectancy
     :averageWinR average-win
     :averageLossR average-loss
     :payoffRatio (if (> average-loss 0) (/ average-win average-loss) 0)
     :breakEvenWinRate (if (> (+ average-win average-loss) 0)
                         (* 100 (/ average-loss (+ average-win average-loss)))
                         0)
     :expectancyR expectancy
     :standardErrorR (if (> count-value 0) (/ deviation (js/Math.sqrt count-value)) 0)
     :tradeSharpe (if (> deviation 0) (/ expectancy deviation) 0)
     :maximumDrawdownR (maximum-drawdown values)
     :longestLossRun (longest-loss-run values)}))

(defn next-random [state]
  (let [next-state (mod (+ (* 1664525 state) 1013904223) 4294967296)]
    {:state next-state :value (/ next-state 4294967296)}))

(defn quantile [values fraction]
  (if (empty? values)
    0
    (let [ordered (vec (sort values))
          index (* (dec (count ordered)) fraction)
          lower (int (js/Math.floor index))
          upper (int (js/Math.ceil index))]
      (if (= lower upper)
        (get ordered lower)
        (+ (get ordered lower)
           (* (- (get ordered upper) (get ordered lower)) (- index lower)))))))

(defn bootstrap-expectancy [positions samples seed]
  (let [values (r-values positions)
        count-value (count values)]
    (if (= count-value 0)
      [0 0]
      (let [draws
            (:draws
             (reduce
              (fn [{:keys [state draws]} _]
                (let [{next-state :state total :total}
                      (reduce
                       (fn [{:keys [state total]} _]
                         (let [pick (next-random state)
                               index (int (js/Math.floor (* (:value pick) count-value)))]
                           {:state (:state pick)
                            :total (+ total (get values index))}))
                       {:state state :total 0}
                       (range count-value))]
                  {:state next-state
                   :draws (conj draws (/ total count-value))}))
              {:state seed :draws []}
              (range samples)))]
        [(quantile draws 0.025) (quantile draws 0.975)]))))

(defn permutation-p-value [positions samples seed]
  (let [values (r-values positions)
        observed (mean values)]
    (if (empty? values)
      nil
      (let [extreme
            (:extreme
             (reduce
              (fn [{:keys [state extreme]} _]
                (let [{next-state :state signed :signed}
                      (reduce
                       (fn [{:keys [state signed]} value]
                         (let [draw (next-random state)]
                           {:state (:state draw)
                            :signed (+ signed
                                       (* (if (< (:value draw) 0.5) -1 1) value))}))
                       {:state state :signed 0}
                       values)]
                  {:state next-state
                   :extreme (if (>= (/ signed (count values)) observed)
                              (inc extreme)
                              extreme)}))
              {:state seed :extreme 0}
              (range samples)))]
        (/ (inc extreme) (inc samples))))))

(defn positions-with-statistics [positions config]
  (let [samples (min (:bootstrap-samples config) 1000)]
    (assoc (summarize-positions positions)
           :bootstrapExpectancy95
           (bootstrap-expectancy positions samples (:seed config))
           :permutationP
           (permutation-p-value positions samples (inc (:seed config))))))

(defn regular-bars [dataset close-minute]
  (vec (sort-by :minute
                (filter #(and (integer? (:minute %))
                              (>= (:minute %) 570)
                              (< (:minute %) close-minute))
                        (:bars dataset)))))

(defn aggregate-range [bars minute]
  (let [rows (vec (filter #(and (>= (:minute %) minute)
                                (< (:minute %) (+ minute 5)))
                          bars))]
    (when (= (count rows) 5)
      {:minute minute
       :open (get (first rows) :open 0)
       :high (reduce max (map :high rows))
       :low (reduce min (map :low rows))
       :close (get (last rows) :close 0)})))

(defn reference-plan [dataset close-minute]
  (let [bars (regular-bars dataset close-minute)
        first-bar (aggregate-range bars 570)
        second-bar (aggregate-range bars 575)]
    (when (and first-bar second-bar (not= (:close first-bar) (:open first-bar)))
      (let [direction (if (> (:close first-bar) (:open first-bar)) 1 -1)
            entry (:open second-bar)
            stop (if (= direction 1) (:low first-bar) (:high first-bar))
            risk (* direction (- entry stop))]
        (when (> risk 0)
          {:day (:day dataset)
           :symbol (:symbol dataset)
           :side (if (= direction 1) "long" "short")
           :direction direction
           :minute 575
           :entry entry
           :stop stop
           :risk risk
           :bars bars})))))

(defn reference-result [plan price minute reason target]
  {:day (:day plan)
   :symbol (:symbol plan)
   :side (:side plan)
   :signalMinute (:minute plan)
   :entry (:entry plan)
   :stop (:stop plan)
   :target target
   :risk (:risk plan)
   :exitPrice price
   :exitMinute minute
   :reason reason
   :r (/ (* (:direction plan) (- price (:entry plan))) (:risk plan))})

; Batch-shaped path uses the same conservative stop-first rule as live paper trades.
(defn reference-exit-batch [plan target-r]
  (let [target (+ (:entry plan) (* (:direction plan) target-r (:risk plan)))
        bars (filter #(>= (:minute %) (:minute plan)) (:bars plan))]
    (loop [remaining bars]
      (if-let [bar (first remaining)]
        (let [stopped? (if (= (:direction plan) 1)
                         (<= (:low bar) (:stop plan))
                         (>= (:high bar) (:stop plan)))
              targeted? (if (= (:direction plan) 1)
                          (>= (:high bar) target)
                          (<= (:low bar) target))]
          (cond
            stopped? (reference-result plan (:stop plan) (:minute bar) "stop" target)
            targeted? (reference-result plan target (:minute bar) "target" target)
            :else (recur (next remaining))))
        (let [final-bar (last bars)]
          (reference-result plan
                            (if final-bar (:close final-bar) (:entry plan))
                            (if final-bar (:minute final-bar) (:minute plan))
                            "close"
                            target))))))

; Event-shaped state machine processes one completed candle at a time.
(defn reference-exit-event [plan target-r]
  (let [target (+ (:entry plan) (* (:direction plan) target-r (:risk plan)))]
    (loop [state {:phase "open"}
           remaining (filter #(>= (:minute %) (:minute plan)) (:bars plan))]
      (if-let [bar (first remaining)]
        (let [stopped? (if (= (:direction plan) 1)
                         (<= (:low bar) (:stop plan))
                         (>= (:high bar) (:stop plan)))
              targeted? (if (= (:direction plan) 1)
                          (>= (:high bar) target)
                          (<= (:low bar) target))]
          (cond
            stopped? (reference-result plan (:stop plan) (:minute bar) "stop" target)
            targeted? (reference-result plan target (:minute bar) "target" target)
            :else (recur (assoc state :phase "open") (next remaining))))
        (let [final-bar (last (:bars plan))]
          (reference-result plan
                            (if final-bar (:close final-bar) (:entry plan))
                            (if final-bar (:minute final-bar) (:minute plan))
                            "close"
                            target))))))

(defn same-exit? [left right]
  (and (= (:reason left) (:reason right))
       (= (:exitMinute left) (:exitMinute right))
       (< (js/Math.abs (- (:r left) (:r right))) 0.000000001)))

(defn reference-runs [datasets config]
  (reduce
   (fn [{:keys [runs parity]} target-r]
     (let [positions-and-parity
           (reduce
            (fn [{:keys [positions checked mismatches]} dataset]
              (let [close-minute (if (get-in config [:enabled "early-close"])
                                   (get-in config [:early-close-by-day (:day dataset)] 960)
                                   960)
                    plan (reference-plan dataset close-minute)]
                (if plan
                  (let [batch (reference-exit-batch plan target-r)
                        event (reference-exit-event plan target-r)]
                    {:positions (conj positions batch)
                     :checked (if (get-in config [:enabled "parity"]) (inc checked) checked)
                     :mismatches (if (and (get-in config [:enabled "parity"])
                                          (not (same-exit? batch event)))
                                   (conj mismatches {:day (:day dataset)
                                                     :symbol (:symbol dataset)
                                                     :targetR target-r
                                                     :batch batch
                                                     :event event})
                                   mismatches)})
                  {:positions positions :checked checked :mismatches mismatches})))
            {:positions [] :checked 0 :mismatches []}
            datasets)
           key (str "target-" target-r "R")]
       {:runs (assoc runs key {:targetR target-r
                               :positions (:positions positions-and-parity)
                               :summary (summarize-positions (:positions positions-and-parity))})
        :parity {:checked (+ (:checked parity) (:checked positions-and-parity))
                 :mismatches (into (:mismatches parity)
                                   (:mismatches positions-and-parity))}}))
   {:runs {} :parity {:checked 0 :mismatches []}}
   (:reference-targets config)))

(defn apply-cost [positions cost-bps]
  (map
   (fn [position]
     (let [signal (get position :signal {})
           entry (number-value (get position :entry
                                    (get signal :price (get signal :entry))) 0)
           stop (number-value (get position :stop (get signal :stop)) entry)
           risk (js/Math.abs (- entry stop))
           side-cost-r (if (> risk 0)
                         (/ (* (/ cost-bps 10000) entry) risk)
                         0)]
       (assoc position
              :grossR (:r position)
              :costR (* side-cost-r 2)
              :netR (- (:r position) (* side-cost-r 2))
              :costBps cost-bps)))
   positions))

(defn cost-sensitivity [positions config]
  (mapv
   (fn [cost-bps]
     (let [adjusted (vec (apply-cost positions cost-bps))]
       {:costBps cost-bps
        :summary (summarize-positions adjusted)}))
   (:cost-bps config)))

(defn signal-metric [position key]
  (get position key (get (:signal position) key)))

(defn position-day [position]
  (or (:day position)
      (when-let [time (:time (:signal position))]
        (subs (str time) 0 10))))

(defn grouped-metric [positions key-fn]
  (vec
   (map (fn [[key rows]]
          {:key key :summary (summarize-positions rows)})
        (group-by key-fn positions))))

(defn loss-attribution [positions]
  {:side (grouped-metric positions #(signal-metric % :side))
   :exitReason (grouped-metric positions :reason)
   :entryMinuteBucket
   (grouped-metric positions
                   #(let [minute (number-value (signal-metric % :minute) 570)]
                      (str (quot (- minute 570) 15) "-15m")))
   :volumeBucket
   (grouped-metric positions
                   #(let [ratio (number-value (signal-metric % :vol-ratio) 0)]
                      (cond (< ratio 1.5) "<1.5x"
                            (< ratio 2) "1.5-2x"
                            (< ratio 2.5) "2-2.5x"
                            :else ">=2.5x")))
   :symbol (grouped-metric positions #(signal-metric % :symbol))})

(defn breakout-distance-bps [position]
  (let [side (signal-metric position :side)
        price (number-value (signal-metric position :price) 0)
        boundary (if (= side "long")
                   (number-value (signal-metric position :orh) price)
                   (number-value (signal-metric position :orl) price))]
    (if (> price 0)
      (* 10000 (/ (js/Math.abs (- price boundary)) price))
      0)))

(defn opening-width-bps [position]
  (let [price (number-value (signal-metric position :price) 0)
        high (number-value (signal-metric position :orh) price)
        low (number-value (signal-metric position :orl) price)]
    (if (> price 0) (* 10000 (/ (- high low) price)) 0)))

(def entry-variants
  [{:name "volume-2x"
    :pass? #(>= (number-value (signal-metric % :vol-ratio) 0) 2)}
   {:name "volume-2.5x"
    :pass? #(>= (number-value (signal-metric % :vol-ratio) 0) 2.5)}
   {:name "range-25bps" :pass? #(>= (opening-width-bps %) 25)}
   {:name "range-50bps" :pass? #(>= (opening-width-bps %) 50)}
   {:name "breakout-5bps" :pass? #(>= (breakout-distance-bps %) 5)}
   {:name "volume-2x-range-25bps"
    :pass? #(and (>= (number-value (signal-metric % :vol-ratio) 0) 2)
                 (>= (opening-width-bps %) 25))}])

(defn entry-sweep [positions]
  (mapv (fn [{:keys [name pass?]}]
          (let [selected (vec (filter pass? positions))]
            {:name name
             :positions selected
             :summary (summarize-positions selected)}))
        entry-variants))

(defn dataset-index [datasets]
  (into {}
        (map (fn [dataset]
               [[(:symbol dataset) (:day dataset)] dataset])
             datasets)))

(defn cumulative-vwap [bars]
  (:output
   (reduce (fn [{:keys [pv volume output]} bar]
             (let [bar-volume (number-value (:volume bar) 0)
                   typical (/ (+ (:high bar) (:low bar) (:close bar)) 3)
                   next-pv (+ pv (* typical bar-volume))
                   next-volume (+ volume bar-volume)]
               {:pv next-pv
                :volume next-volume
                :output (conj output
                              (assoc bar :vwap
                                     (if (> next-volume 0)
                                       (/ next-pv next-volume)
                                       (:close bar))))}))
           {:pv 0 :volume 0 :output []}
           bars)))

(defn exit-research-result [signal price minute reason target]
  (let [direction (if (= (:side signal) "long") 1 -1)]
    {:symbol (:symbol signal)
     :side (:side signal)
     :signalMinute (:minute signal)
     :entry (:price signal)
     :stop (:stop signal)
     :target target
     :exitPrice price
     :exitMinute minute
     :reason reason
     :r (/ (* direction (- price (:price signal))) (:risk signal))}))

(defn reprice-exit [position dataset target-r time-limit breakeven? vwap-exit?]
  (let [signal (:signal position)
        side (:side signal)
        direction (if (= side "long") 1 -1)
        entry (:price signal)
        initial-risk (:risk signal)
        target (+ entry (* direction target-r initial-risk))
        bars (vec (filter #(> (:minute %) (:minute signal))
                          (cumulative-vwap (vec (:bars dataset)))))
        result (fn [price minute reason]
                 (assoc (exit-research-result signal price minute reason target)
                        :day (position-day position)))]
    (loop [remaining bars
           active-stop (:stop signal)
           locked? false]
      (if-let [bar (first remaining)]
        (let [favorable (if (= side "long") (:high bar) (:low bar))
              adverse (if (= side "long") (:low bar) (:high bar))
              current-r (/ (* direction (- favorable entry)) initial-risk)
              next-locked? (or locked? (and breakeven? (>= current-r 0.5)))
              next-stop (if next-locked? entry active-stop)
              stopped? (if (= side "long")
                         (<= adverse next-stop)
                         (>= adverse next-stop))
              targeted? (if (= side "long")
                          (>= favorable target)
                          (<= favorable target))
              expired? (>= (- (:minute bar) (:minute signal)) time-limit)
              vwap-cross? (and vwap-exit?
                               (if (= side "long")
                                 (< (:close bar) (:vwap bar))
                                 (> (:close bar) (:vwap bar))))]
          (cond
            stopped? (result next-stop (:minute bar) "stop")
            targeted? (result target (:minute bar) "target")
            expired? (result (:close bar) (:minute bar) "time")
            vwap-cross? (result (:close bar) (:minute bar) "vwap")
            :else (recur (next remaining) next-stop next-locked?)))
        (let [final-bar (last bars)]
          (result (if final-bar (:close final-bar) entry)
                  (if final-bar (:minute final-bar) (:minute signal))
                  "close"))))))

(def exit-variants
  [{:name "target-1.5R" :target 1.5 :time 10000}
   {:name "target-2R" :target 2 :time 10000}
   {:name "target-2.5R" :target 2.5 :time 10000}
   {:name "time-15m" :target 20 :time 15}
   {:name "time-30m" :target 20 :time 30}
   {:name "time-60m" :target 20 :time 60}
   {:name "break-even-.5R" :target 2 :time 10000 :breakeven true}
   {:name "vwap-recross" :target 2 :time 10000 :vwap true}])

(defn exit-sweep [positions datasets]
  (let [lookup (dataset-index datasets)]
    (mapv
     (fn [{:keys [name target time breakeven vwap]}]
       (let [results
             (vec
              (keep (fn [position]
                      (when-let [dataset
                                 (get lookup [(signal-metric position :symbol)
                                              (position-day position)])]
                        (reprice-exit position dataset target time breakeven vwap)))
                    positions))]
         {:name name
          :positions results
          :summary (summarize-positions results)}))
     exit-variants)))

(defn daily-volume [dataset]
  (reduce + 0 (map #(number-value (:volume %) 0) (:bars dataset))))

(defn volume-quartiles [positions datasets]
  (let [ranked (vec (sort-by daily-volume datasets))
        total (count ranked)
        lookup
        (into {}
              (map-indexed
               (fn [index dataset]
                 (let [quartile (if (= total 0)
                                  "q1"
                                  (str "q" (inc (min 3
                                                     (int (js/Math.floor
                                                           (/ (* 4 index) total)))))))]
                   [[(:symbol dataset) (:day dataset)] quartile]))
               ranked))
        grouped (group-by #(get lookup
                                [(signal-metric % :symbol) (position-day %)]
                                "missing")
                          positions)]
    (vec (map (fn [[name rows]]
                {:name name :summary (summarize-positions rows)})
              grouped))))

(defn rolling-validation [positions]
  (let [days (vec (sort (distinct (remove nil? (map position-day positions)))))]
    (loop [start 0 output []]
      (if (< (+ start 15) (inc (count days)))
        (let [window (subvec days start (+ start 15))
              train-days (set (take 10 window))
              validation-days (set (drop 10 window))
              train (filter #(contains? train-days (position-day %)) positions)
              validation (filter #(contains? validation-days (position-day %)) positions)]
          (recur (+ start 5)
                 (conj output {:validationStart (first (sort validation-days))
                               :train (summarize-positions train)
                               :validation (summarize-positions validation)})))
        output))))

(defn optimization-research [positions datasets]
  (let [entries (entry-sweep positions)
        exits (exit-sweep positions datasets)]
    {:attribution (loss-attribution positions)
     :entrySweep (mapv #(dissoc % :positions) entries)
     :exitSweep (mapv #(dissoc % :positions) exits)
     :entryWalkForward
     (mapv (fn [{:keys [name positions]}]
             {:name name :windows (rolling-validation positions)})
           entries)
     :exitWalkForward
     (mapv (fn [{:keys [name positions]}]
             {:name name :windows (rolling-validation positions)})
           exits)
     :liquidityQuartiles (volume-quartiles positions datasets)
     :walkForward (rolling-validation positions)}))

(defn dataset-true-range [dataset previous-close]
  (let [bars (regular-bars dataset 960)]
    (when (seq bars)
      (let [high (reduce max (map :high bars))
            low (reduce min (map :low bars))
            close (:close (last bars))]
        {:tr (if previous-close
               (max (- high low)
                    (js/Math.abs (- high previous-close))
                    (js/Math.abs (- low previous-close)))
               (- high low))
         :close close}))))

(defn atr-by-dataset [datasets]
  (let [by-symbol (group-by :symbol datasets)]
    (reduce
     (fn [all [symbol sessions]]
       (:atr
        (reduce
         (fn [{:keys [previous-close ranges atr]} dataset]
           (let [{:keys [tr close]} (dataset-true-range dataset previous-close)
                 ready? (= (count ranges) 14)
                 next-atr (if ready?
                            (assoc atr [symbol (:day dataset)]
                                   (/ (reduce + 0 ranges) 14))
                            atr)]
             {:previous-close close
              :ranges (take-last 14 (conj (vec ranges) tr))
              :atr next-atr}))
         {:previous-close nil :ranges [] :atr all}
         (sort-by :day sessions))))
     {}
     by-symbol)))

(defn paper-plan [dataset close-minute atr atr-fraction]
  (let [base (reference-plan dataset close-minute)]
    (when (and base (finite-number? atr) (> atr 0))
      (let [risk (* atr atr-fraction)
            stop (if (= (:direction base) 1)
                   (- (:entry base) risk)
                   (+ (:entry base) risk))]
        (assoc base :stop stop :risk risk :atr atr :atrFraction atr-fraction)))))

(defn account-sized-position [position commission-per-share]
  (let [risk (:risk position)
        entry (:entry position)
        sizing-multiple (if (and (> risk 0) (> entry 0))
                          (min 1 (/ (* 4 risk) (* 0.01 entry)))
                          0)
        commission-r (if (> risk 0)
                       (/ (* 2 commission-per-share sizing-multiple) risk)
                       0)
        account-r (- (* (:r position) sizing-multiple) commission-r)]
    (assoc position
           :grossR (:r position)
           :sizingMultiple sizing-multiple
           :commissionR commission-r
           :accountR account-r
           :netR account-r)))

(defn daily-account-returns [positions]
  (map (fn [[day rows]]
         {:day day
          :return (* 0.01 (reduce + 0 (map :accountR rows)))})
       (group-by :day positions)))

(defn compounded-portfolio [positions]
  (let [returns (vec (sort-by :day (daily-account-returns positions)))
        values (reduce
                (fn [{:keys [equity peak drawdown]} {:keys [return]}]
                  (let [next-equity (* equity (+ 1 return))
                        next-peak (max peak next-equity)]
                    {:equity next-equity
                     :peak next-peak
                     :drawdown (min drawdown
                                    (if (> next-peak 0)
                                      (/ (- next-equity next-peak) next-peak)
                                      0))}))
                {:equity 25000 :peak 25000 :drawdown 0}
                returns)
        daily (mapv :return returns)
        deviation (standard-deviation daily)
        eligible? (>= (count returns) 20)]
    {:tradingDays (count returns)
     :trades (count positions)
     :statisticallyEligible eligible?
     :finalEquity (:equity values)
     :totalReturnPct (* 100 (- (/ (:equity values) 25000) 1))
     :maximumDrawdownPct (* 100 (:drawdown values))
     :annualizedSharpe (if (and eligible? (> deviation 0))
                         (* (js/Math.sqrt 252) (/ (mean daily) deviation))
                         nil)}))

(defn paper-atr-runs [datasets config]
  (let [atrs (atr-by-dataset datasets)
        scenarios (for [fraction [0.05 0.1 0.2 0.5]
                        target [{:name "10R" :r 10} {:name "EOD" :r 100000}]]
                    {:fraction fraction :target target})]
    (mapv
     (fn [{:keys [fraction target]}]
       (let [positions
             (vec
              (keep
               (fn [dataset]
                 (let [close-minute (if (get-in config [:enabled "early-close"])
                                      (get-in config [:early-close-by-day (:day dataset)] 960)
                                      960)
                       atr (get atrs [(:symbol dataset) (:day dataset)])]
                   (when-let [plan (paper-plan dataset close-minute atr fraction)]
                     (account-sized-position
                      (reference-exit-batch plan (:r target))
                      0.0005))))
               datasets))
             by-symbol (group-by :symbol positions)]
         {:name (str (:name target) "-atr-" (int (* 100 fraction)) "%")
          :targetR (if (= (:name target) "EOD") nil (:r target))
          :atrFraction fraction
          :summary (summarize-positions positions)
          :portfolio (compounded-portfolio positions)
          :instruments
          (vec (map (fn [[symbol rows]]
                      {:symbol symbol
                       :summary (summarize-positions rows)
                       :portfolio (compounded-portfolio rows)})
                    by-symbol))}))
     scenarios)))

(def fixed-index-symbols #{"SP500.US" "XYZ100.US"})

(defn entry-time-ms [position dataset]
  (let [signal (:signal position)
        minute (or (:minute signal) (:signalMinute position))
        bar (first (filter #(= (:minute %) minute) (:bars dataset)))]
    (when-let [time (or (:time signal) (:time bar))]
      (.getTime (js/Date. (str time))))))

(defn snapshot-at [position dataset]
  (let [entry-ms (entry-time-ms position dataset)
        snapshots (sort-by :capturedAt (get dataset :snapshots []))]
    (when (finite-number? entry-ms)
      (last
       (filter (fn [snapshot]
                 (let [captured-ms (.getTime (js/Date. (str (:capturedAt snapshot))))]
                   (and (finite-number? captured-ms)
                        (<= captured-ms entry-ms))))
               snapshots)))))

(defn microstructure-gate [position dataset]
  (if-let [snapshot (snapshot-at position dataset)]
    (let [side (signal-metric position :side)
          oracle (number-value (:oraclePx snapshot) 0)
          mid (number-value (:midPx snapshot) 0)
          premium-bps (if (> oracle 0) (* 10000 (/ (- mid oracle) oracle)) 0)
          age-ms (- (entry-time-ms position dataset)
                    (.getTime (js/Date. (str (:capturedAt snapshot)))))
          fresh? (and (finite-number? age-ms) (>= age-ms 0) (<= age-ms 60000))
          oracle-pass? (and (> oracle 0) (> mid 0)
                            (if (= side "long")
                              (<= premium-bps 25)
                              (>= premium-bps -25)))
          book-pass? (and (<= (number-value (:spreadBps snapshot) 1000000) 5)
                          (>= (number-value (:depthNotional snapshot) 0) 100000)
                          (if (= side "long")
                            (>= (number-value (:microOffsetBps snapshot) 0) 0)
                            (<= (number-value (:microOffsetBps snapshot) 0) 0)))]
      {:ageMs age-ms
       :fresh fresh?
       :oraclePass (and fresh? oracle-pass?)
       :bookPass (and fresh? book-pass?)
       :combinedPass (and fresh? oracle-pass? book-pass?)})
    {:fresh false :oraclePass false :bookPass false :combinedPass false}))

(defn attach-fixed-gate [position dataset]
  (assoc position :microstructure (microstructure-gate position dataset)))

(defn fixed-index-base-positions [positions datasets]
  (let [lookup (dataset-index datasets)]
    (vec
     (keep
      (fn [position]
        (let [symbol (signal-metric position :symbol)]
          (when (contains? fixed-index-symbols symbol)
            (when-let [dataset (get lookup [symbol (position-day position)])]
              (attach-fixed-gate position dataset)))))
      positions))))

(defn fixed-index-five-minute [datasets config]
  (vec
   (keep
    (fn [dataset]
      (when (contains? fixed-index-symbols (:symbol dataset))
        (let [close-minute (get-in config [:early-close-by-day (:day dataset)] 960)]
          (when-let [plan (reference-plan dataset close-minute)]
            (let [entry-bar (first (filter #(= (:minute %) (:minute plan)) (:bars dataset)))
                  result (reference-exit-batch plan 2)
                  position (assoc result
                                  :signal {:symbol (:symbol plan)
                                           :side (:side plan)
                                           :minute (:minute plan)
                                           :time (:time entry-bar)
                                           :price (:entry plan)
                                           :stop (:stop plan)
                                           :risk (:risk plan)})]
              (attach-fixed-gate position dataset))))))
    datasets)))

(defn fixed-index-variant-positions [positions gate-name target cost-bps datasets]
  (let [lookup (dataset-index datasets)
        gate-pass? (case gate-name
                     "ungated" (fn [_] true)
                     "oracle" #(get-in % [:microstructure :oraclePass])
                     "book" #(get-in % [:microstructure :bookPass])
                     "combined" #(get-in % [:microstructure :combinedPass])
                     (fn [_] false))]
    (vec
     (apply-cost
      (keep (fn [position]
              (when (gate-pass? position)
                (if (= target "2R")
                  position
                  (when-let [dataset (get lookup [(signal-metric position :symbol)
                                                  (position-day position)])]
                    (reprice-exit position dataset 100000 10000 false false)))))
            positions)
      cost-bps))))

(defn fixed-index-variants [positions datasets]
  (vec
   (for [gate ["ungated" "oracle" "book" "combined"]
         target ["2R" "EOD"]
         cost-bps [0 2 5 10]]
     (let [selected (fixed-index-variant-positions positions gate target cost-bps datasets)]
       {:name (str gate "-" target "-" cost-bps "bps")
        :gate gate
        :target target
        :costBps cost-bps
        :summary (summarize-positions selected)
        :walkForward (rolling-validation selected)}))))

(defn fixed-index-microstructure [positions datasets config]
  (let [fifteen (fixed-index-base-positions positions datasets)
        five (fixed-index-five-minute datasets config)]
    {:instruments (vec (sort fixed-index-symbols))
     :snapshotRequirementMs 60000
     :fifteenMinute (fixed-index-variants fifteen datasets)
     :fiveMinute (fixed-index-variants five datasets)
     :acceptance {:minimumTradingDays 20
                  :minimumTrades 100
                  :positiveAfterCost true
                  :validationPositive true}
     :livePaperReady false}))

(defn paper-findings [datasets config]
  (let [runs (paper-atr-runs datasets config)
        instrument-runs
        (vec (mapcat (fn [run]
                       (map #(assoc % :run (:name run)) (:instruments run)))
                     runs))
        accepted-runs
        (filter
         (fn [run]
           (and (get-in run [:portfolio :statisticallyEligible])
                (> (get-in run [:summary :averageR]) 0)))
         instrument-runs)]
    {:assumptions {:entry "first 5-minute direction; second 5-minute open"
                   :positionRiskPct 1
                   :maxLeverage 4
                   :commissionPerShare 0.0005
                   :slippageBps 0
                   :fixedInstrumentComparison true
                   :minimumTradingDays 20}
     :atrRuns (mapv #(dissoc % :instruments) runs)
     :singleInstrumentRuns instrument-runs
     :acceptedRuns (vec accepted-runs)}))

(defn dynamic-exit-result [position price minute reason]
  (let [signal (:signal position)
        direction (if (= (:side signal) "long") 1 -1)]
    {:day (position-day position)
     :symbol (:symbol signal)
     :side (:side signal)
     :signalMinute (:minute signal)
     :entry (:price signal)
     :stop (:stop signal)
     :risk (:risk signal)
     :exitPrice price
     :exitMinute minute
     :reason reason
     :r (/ (* direction (- price (:price signal))) (:risk signal))}))

(defn dynamic-vwap-exit [position dataset]
  (let [signal (:signal position)
        side (:side signal)
        bars (vec (filter #(> (:minute %) (:minute signal))
                          (cumulative-vwap (vec (:bars dataset)))))]
    (loop [remaining bars]
      (if-let [bar (first remaining)]
        (let [stopped? (if (= side "long")
                         (<= (:low bar) (:stop signal))
                         (>= (:high bar) (:stop signal)))
              invalid? (if (= side "long")
                         (< (:close bar) (:vwap bar))
                         (> (:close bar) (:vwap bar)))]
          (cond
            stopped? (dynamic-exit-result position (:stop signal) (:minute bar) "stop")
            invalid? (dynamic-exit-result position (:close bar) (:minute bar) "vwap-flip")
            :else (recur (next remaining))))
        (let [final-bar (last bars)]
          (dynamic-exit-result position
                               (if final-bar (:close final-bar) (:price signal))
                               (if final-bar (:minute final-bar) (:minute signal))
                               "close"))))))

(defn ema-series [values period]
  (let [alpha (/ 2 (+ period 1))]
    (:output
     (reduce (fn [{:keys [previous output]} value]
               (let [next-value (if previous
                                  (+ (* value alpha) (* previous (- 1 alpha)))
                                  value)]
                 {:previous next-value :output (conj output next-value)}))
             {:previous nil :output []}
             values))))

(defn macd-histogram [bars]
  (let [closes (mapv :close bars)
        fast (ema-series closes 12)
        slow (ema-series closes 26)
        macd (mapv - fast slow)
        signal (ema-series macd 9)]
    (mapv - macd signal)))

(defn dynamic-macd-exit [position dataset]
  (let [signal (:signal position)
        side (:side signal)
        bars (vec (sort-by :minute (:bars dataset)))
        histograms (vec (macd-histogram bars))
        total (count bars)]
    (loop [index 0 previous nil]
      (if (< index total)
        (let [bar (get bars index)
              histogram (get histograms index 0)
              after-entry? (> (:minute bar) (:minute signal))
              stopped? (and after-entry?
                            (if (= side "long")
                              (<= (:low bar) (:stop signal))
                              (>= (:high bar) (:stop signal))))
              flipped? (and after-entry?
                            (some? previous)
                            (if (= side "long")
                              (and (> previous 0) (<= histogram 0))
                              (and (< previous 0) (>= histogram 0))))]
          (cond
            stopped? (dynamic-exit-result position (:stop signal) (:minute bar) "stop")
            flipped? (dynamic-exit-result position (:close bar) (:minute bar) "macd-flip")
            :else (recur (inc index) histogram)))
        (let [final-bar (last (filter #(> (:minute %) (:minute signal)) bars))]
          (dynamic-exit-result position
                               (if final-bar (:close final-bar) (:price signal))
                               (if final-bar (:minute final-bar) (:minute signal))
                               "close"))))))

(defn dynamic-or-exit [position dataset]
  (let [signal (:signal position)
        side (:side signal)
        bars (vec (filter #(> (:minute %) (:minute signal)) (:bars dataset)))]
    (loop [remaining bars]
      (if-let [bar (first remaining)]
        (let [stopped? (if (= side "long")
                         (<= (:low bar) (:stop signal))
                         (>= (:high bar) (:stop signal)))
              reclaimed? (if (= side "long")
                           (< (:close bar) (:orh signal))
                           (> (:close bar) (:orl signal)))]
          (cond
            stopped? (dynamic-exit-result position (:stop signal) (:minute bar) "stop")
            reclaimed? (dynamic-exit-result position (:close bar) (:minute bar) "or-reclaim")
            :else (recur (next remaining))))
        (let [final-bar (last bars)]
          (dynamic-exit-result position
                               (if final-bar (:close final-bar) (:price signal))
                               (if final-bar (:minute final-bar) (:minute signal))
                               "close"))))))

(defn dynamic-trailing-exit [position dataset]
  (let [signal (:signal position)
        side (:side signal)
        direction (if (= side "long") 1 -1)
        bars (vec (sort-by :minute (:bars dataset)))]
    (loop [remaining (vec (filter #(> (:minute %) (:minute signal)) bars))
           index 0
           active? false
           trailing-stop (:stop signal)]
      (if-let [bar (get remaining index)]
        (let [favorable (if (= side "long") (:high bar) (:low bar))
              adverse (if (= side "long") (:low bar) (:high bar))
              gained-r (/ (* direction (- favorable (:price signal))) (:risk signal))
              newly-active? (or active? (>= gained-r 0.5))
              prior-close (if (> index 0) (:close (get remaining (dec index))) (:price signal))
              candidate-stop (if (= side "long")
                               (max (:price signal) (- prior-close (* 0.5 (:risk signal))))
                               (min (:price signal) (+ prior-close (* 0.5 (:risk signal)))))
              next-stop (if newly-active?
                          (if (= side "long")
                            (max trailing-stop candidate-stop)
                            (min trailing-stop candidate-stop))
                          trailing-stop)
              stopped? (if (= side "long")
                         (<= adverse next-stop)
                         (>= adverse next-stop))]
          (if stopped?
            (dynamic-exit-result position next-stop (:minute bar) "trailing-stop")
            (recur remaining (inc index) newly-active? next-stop)))
        (let [final-bar (last remaining)]
          (dynamic-exit-result position
                               (if final-bar (:close final-bar) (:price signal))
                               (if final-bar (:minute final-bar) (:minute signal))
                               "close"))))))

(defn dynamic-exit-runs [positions datasets]
  (let [lookup (dataset-index datasets)
        run (fn [exit-fn]
              (vec
               (keep (fn [position]
                       (when-let [dataset (get lookup [(signal-metric position :symbol)
                                                       (position-day position)])]
                         (exit-fn position dataset)))
                     positions)))
        vwap-positions (run dynamic-vwap-exit)
        or-positions (run dynamic-or-exit)
        macd-positions (run dynamic-macd-exit)
        trailing-positions (run dynamic-trailing-exit)]
    {"vwap-flip" {:positions vwap-positions
                  :summary (summarize-positions vwap-positions)}
     "or-reclaim" {:positions or-positions
                   :summary (summarize-positions or-positions)}
     "macd-flip" {:positions macd-positions
                  :summary (summarize-positions macd-positions)}
     "trailing-half-r" {:positions trailing-positions
                        :summary (summarize-positions trailing-positions)}}))

(def entry-confirmation-indexes
  #{"SP500.US" "XYZ100.US" "JP225.US" "KR200.US"
    "NIFTY.US" "DXY.US" "H100.US" "IBOV.US"})

(defn entry-bar [position lookup]
  (let [dataset (get lookup [(signal-metric position :symbol)
                             (position-day position)])]
    (when dataset
      (first (filter #(= (:minute %) (signal-metric position :minute))
                     (cumulative-vwap (vec (:bars dataset))))))))

(defn entry-vwap-slope-pass? [position lookup lookback]
  (let [dataset (get lookup [(signal-metric position :symbol)
                             (position-day position)])
        bars (if dataset (vec (cumulative-vwap (vec (:bars dataset)))) [])
        index (first (keep-indexed (fn [i bar]
                                     (when (= (:minute bar) (signal-metric position :minute))
                                       i))
                                   bars))
        prior-index (when index (- index lookback))]
    (if (and (integer? index) (integer? prior-index) (>= prior-index 0))
      (let [now (:vwap (get bars index))
            prior (:vwap (get bars prior-index))]
        (if (= (signal-metric position :side) "long")
          (>= now prior)
          (<= now prior)))
      false)))

(defn entry-candle-strength-pass? [position lookup threshold]
  (when-let [bar (entry-bar position lookup)]
    (let [range (- (:high bar) (:low bar))]
      (and (> range 0)
           (>= (if (= (signal-metric position :side) "long")
                 (/ (- (:close bar) (:low bar)) range)
                 (/ (- (:high bar) (:close bar)) range))
               threshold)))))

(defn entry-feature-pass? [position lookup feature]
  (case feature
    "V" (>= (number-value (signal-metric position :vol-ratio) 0) 2)
    "S" (entry-vwap-slope-pass? position lookup 3)
    "C" (entry-candle-strength-pass? position lookup 0.7)
    true))

(defn cost-summary [positions config]
  (mapv (fn [cost-bps]
          {:costBps cost-bps
           :summary (summarize-positions (apply-cost positions cost-bps))})
        (:cost-bps config)))

(defn confirmation-cohorts [positions]
  {:long (summarize-positions (filter #(= (signal-metric % :side) "long") positions))
   :short (summarize-positions (filter #(= (signal-metric % :side) "short") positions))
   :index (summarize-positions
           (filter #(contains? entry-confirmation-indexes
                               (signal-metric % :symbol))
                   positions))
   :nonIndex (summarize-positions
              (filter #(not (contains? entry-confirmation-indexes
                                       (signal-metric % :symbol)))
                      positions))})

(defn confirmation-variant [name features positions lookup config]
  (let [selected (vec (filter (fn [position]
                                (every? #(entry-feature-pass? position lookup %)
                                        features))
                              positions))]
    {:name name
     :features features
     :gross (summarize-positions selected)
     :cohorts (confirmation-cohorts selected)
     :costs (cost-summary selected config)
     :walkForward (rolling-validation selected)}))

(defn entry-confirmation-research [positions datasets config]
  (let [lookup (dataset-index datasets)
        variants
        [(confirmation-variant "baseline" [] positions lookup config)
         (confirmation-variant "V" ["V"] positions lookup config)
         (confirmation-variant "S" ["S"] positions lookup config)
         (confirmation-variant "C" ["C"] positions lookup config)
         (confirmation-variant "V+S" ["V" "S"] positions lookup config)
         (confirmation-variant "V+C" ["V" "C"] positions lookup config)
         (confirmation-variant "S+C" ["S" "C"] positions lookup config)
         (confirmation-variant "V+S+C" ["V" "S" "C"] positions lookup config)
         (let [shorts (vec (filter #(= (signal-metric % :side) "short") positions))]
           (confirmation-variant "short-only-S+C" ["S" "C"] shorts lookup config))]
        by-name (into {} (map (juxt :name identity) variants))]
    {:variants variants
     :bestGross (first (sort-by #(get-in % [:gross :averageR]) > variants))
     :shortCandidate (get by-name "short-only-S+C")}))

(def index-regime-symbols ["SP500.US" "XYZ100.US"])

(defn index-state-at [bars minute lookback side]
  (let [ordered (vec (cumulative-vwap (vec (sort-by :minute bars))))
        index (first (keep-indexed (fn [i bar]
                                     (when (= (:minute bar) minute) i))
                                   ordered))
        prior (when (integer? index) (- index lookback))]
    (if (and (integer? index) (integer? prior) (>= prior 0))
      (let [bar (get ordered index)
            old (get ordered prior)]
        (if (= side "long")
          (and (>= (:close bar) (:vwap bar))
               (>= (:vwap bar) (:vwap old)))
          (and (<= (:close bar) (:vwap bar))
               (<= (:vwap bar) (:vwap old)))))
      true)))

(defn index-regime-aligned? [index-bars day minute lookback side mode]
  (let [states (mapv (fn [symbol]
                       (index-state-at (get index-bars [day symbol] [])
                                       minute lookback side))
                     index-regime-symbols)]
    (case mode
      "sp500" (get states 0)
      "xyz100" (get states 1)
      "any" (some true? states)
      "both" (every? true? states)
      true)))

(defn index-regime-exit [position dataset index-bars mode persistence activation-r]
  (let [signal (:signal position)
        side (:side signal)
        direction (if (= side "long") 1 -1)
        bars (vec (filter #(> (:minute %) (:minute signal))
                          (sort-by :minute (:bars dataset))))]
    (loop [remaining bars activated? false disagreement 0]
      (if-let [bar (first remaining)]
        (let [stopped? (if (= side "long")
                         (<= (:low bar) (:stop signal))
                         (>= (:high bar) (:stop signal)))
              current-r (/ (* direction (- (:close bar) (:price signal)))
                           (:risk signal))
              next-activated? (or activated? (>= current-r activation-r))
              aligned? (index-regime-aligned? index-bars (:day position)
                                             (:minute bar) 3 side mode)
              next-disagreement (if (and next-activated? (not aligned?))
                                  (inc disagreement)
                                  0)]
          (cond
            stopped?
            (dynamic-exit-result position (:stop signal) (:minute bar) "stop")

            (>= next-disagreement persistence)
            (dynamic-exit-result position (:close bar) (:minute bar) "index-regime-flip")

            :else
            (recur (next remaining) next-activated? next-disagreement)))
        (let [final-bar (last bars)]
          (dynamic-exit-result position
                               (if final-bar (:close final-bar) (:price signal))
                               (if final-bar (:minute final-bar) (:minute signal))
                               "close"))))))

(defn index-regime-exits [positions datasets config]
  (let [lookup (dataset-index datasets)
        index-bars
        (into {}
              (keep (fn [dataset]
                      (when (contains? (set index-regime-symbols) (:symbol dataset))
                        [[(:day dataset) (:symbol dataset)] (:bars dataset)]))
                    datasets))
        variants
        (vec
         (for [mode ["sp500" "xyz100" "any" "both"]
               persistence [1 2 3]
               activation-r [0.25 0.5 0.75]]
           (let [selected
                 (vec
                  (keep (fn [position]
                          (when-let [dataset
                                     (get lookup [(signal-metric position :symbol)
                                                  (position-day position)])]
                            (index-regime-exit position dataset index-bars
                                               mode persistence activation-r)))
                        positions))]
             {:name (str mode "-persistence" persistence
                         "-activate" activation-r "R")
              :mode mode
              :persistence persistence
              :activationR activation-r
              :positions selected
              :gross (summarize-positions selected)
              :costs (cost-summary selected config)
              :walkForward (rolling-validation selected)})))]
    {:symbols index-regime-symbols
     :lookback 3
     :variants variants
     :bestGross (first (sort-by #(get-in % [:gross :averageR]) > variants))}))

(def baseline-risk-floors [0 25 50 75 100])

(defn baseline-entry-risk-bps [position]
  (let [entry (number-value (signal-metric position :price) 0)
        stored-risk (number-value (signal-metric position :risk) -1)
        reconstructed-risk
        (when (pos? entry)
          (js/Math.abs
           (- entry (number-value (signal-metric position :stop) entry))))
        risk (if (pos? stored-risk) stored-risk reconstructed-risk)]
    (if (and (pos? entry) (number? risk) (pos? risk))
      (* 10000 (/ risk entry))
      0)))

(defn baseline-side-pass? [side position]
  (or (= side "all") (= side (signal-metric position :side))))

(defn baseline-market-pass? [market position]
  (let [index? (contains? entry-confirmation-indexes
                          (signal-metric position :symbol))]
    (case market
      "index" index?
      "non-index" (not index?)
      true)))

(defn strict-index-state-at [index-bars day symbol minute side]
  (let [bars (get index-bars [day symbol])]
    (if bars
      (let [ordered (vec (cumulative-vwap (vec (sort-by :minute bars))))
            index (first (keep-indexed
                          (fn [i bar] (when (= (:minute bar) minute) i))
                          ordered))
            prior (when (integer? index) (- index 3))]
        (if (and (integer? index) (integer? prior) (>= prior 0))
          (let [bar (get ordered index)
                old (get ordered prior)]
            (if (= side "long")
              (and (>= (:close bar) (:vwap bar))
                   (>= (:vwap bar) (:vwap old)))
              (and (<= (:close bar) (:vwap bar))
                   (<= (:vwap bar) (:vwap old)))))
          false))
      false)))

(def baseline-gates
  [{:name "" :features [] :regime "none"}
   {:name "-V" :features ["V"] :regime "none"}
   {:name "-S" :features ["S"] :regime "none"}
   {:name "-C" :features ["C"] :regime "none"}
   {:name "-S+C" :features ["S" "C"] :regime "none"}
   {:name "-V+S+C" :features ["V" "S" "C"] :regime "none"}
   {:name "-regime-sp500" :features [] :regime "sp500"}
   {:name "-regime-any" :features [] :regime "any"}
   {:name "-regime-both" :features [] :regime "both"}])

(defn baseline-variant-name [side market risk-floor gate-name]
  (str (if (= side "all") "" (str side "-"))
       (if (= market "all") "" (str market "-"))
       "risk" risk-floor "bps" gate-name))

(defn baseline-prepare-position [position lookup index-bars]
  (let [sp500? (strict-index-state-at
                index-bars (position-day position) "SP500.US"
                (signal-metric position :minute)
                (signal-metric position :side))
        xyz100? (strict-index-state-at
                 index-bars (position-day position) "XYZ100.US"
                 (signal-metric position :minute)
                 (signal-metric position :side))]
    (assoc position :baseline-research
           {"V" (entry-feature-pass? position lookup "V")
            "S" (entry-feature-pass? position lookup "S")
            "C" (entry-feature-pass? position lookup "C")
            "sp500" sp500?
            "xyz100" xyz100?
            "any" (or sp500? xyz100?)
            "both" (and sp500? xyz100?)})))

(defn baseline-gate-pass? [position gate]
  (let [facts (:baseline-research position)
        features-pass?
        (reduce (fn [pass? feature]
                  (and pass? (boolean (get facts feature false))))
                true
                (:features gate))]
    (and features-pass?
         (case (:regime gate)
           "none" true
           "sp500" (boolean (get facts "sp500" false))
           "any" (boolean (get facts "any" false))
           "both" (boolean (get facts "both" false))
           false))))

(defn baseline-select-positions
  [positions side market risk-floor gate]
  (vec
   (reduce
    (fn [selected position]
      (if (and (baseline-side-pass? side position)
               (baseline-market-pass? market position)
               (>= (baseline-entry-risk-bps position) risk-floor)
               (baseline-gate-pass? position gate))
        (conj selected position)
        selected))
    []
    positions)))

(defn baseline-improvement-variant
  [positions config side market risk-floor gate]
  (let [selected (baseline-select-positions
                  positions side market risk-floor gate)
        net-positions (vec (apply-cost selected 2))]
    {:name (baseline-variant-name side market risk-floor (:name gate))
     :side side
     :market market
     :riskFloorBps risk-floor
     :features (:features gate)
     :regime (:regime gate)
     :gross (summarize-positions selected)
     :net (summarize-positions net-positions)
     :costs (cost-summary selected config)
     :walkForward (rolling-validation net-positions)
     :cohorts {:side (grouped-metric net-positions #(signal-metric % :side))
               :symbol (grouped-metric net-positions #(signal-metric % :symbol))
               :day (grouped-metric net-positions position-day)}
     :positions net-positions}))

(defn baseline-improvements [positions datasets config]
  (let [lookup (dataset-index datasets)
        index-bars
        (into {}
              (keep (fn [dataset]
                      (when (contains? (set index-regime-symbols) (:symbol dataset))
                        [[(:day dataset) (:symbol dataset)] (:bars dataset)]))
                    datasets))
        prepared (vec (map #(baseline-prepare-position % lookup index-bars)
                           positions))]
    {:riskFloorBps baseline-risk-floors
     :gates (mapv :name baseline-gates)
     :variants
     (reduce
      (fn [out side]
        (reduce
         (fn [side-out market]
           (reduce
            (fn [market-out risk-floor]
              (reduce
               (fn [risk-out gate]
                 (conj risk-out
                       (baseline-improvement-variant
                        prepared config side market risk-floor gate)))
               market-out
               baseline-gates))
            side-out
            baseline-risk-floors))
         out
         ["all" "index" "non-index"]))
      []
      ["all" "long" "short"])}))

(def baseline-tail-close-minutes [945 950 955 960])

(defn tail-close-result [position dataset close-minute]
  (let [signal (:signal position)
        direction (if (= (:side signal) "long") 1 -1)
        entry (:price signal)
        risk (:risk signal)
        bars (vec (filter #(and (> (:minute %) (:minute signal))
                                (<= (:minute %) close-minute))
                          (sort-by :minute (:bars dataset))))]
    (loop [remaining bars]
      (if-let [bar (first remaining)]
        (let [stop-hit? (if (= direction 1)
                          (<= (:low bar) (:stop signal))
                          (>= (:high bar) (:stop signal)))
              target-hit? (if (= direction 1)
                            (>= (:high bar) (:target signal))
                            (<= (:low bar) (:target signal)))]
          (cond
            stop-hit?
            (assoc position :exitPrice (:stop signal)
                   :exitMinute (:minute bar) :reason "stop" :r -1)

            target-hit?
            (assoc position :exitPrice (:target signal)
                   :exitMinute (:minute bar) :reason "target" :r 2)

            :else (recur (next remaining))))
        (when-let [last-bar (last bars)]
          (let [exit-price (:close last-bar)]
            (assoc position :exitPrice exit-price
                   :exitMinute (:minute last-bar)
                   :reason "early-close"
                   :r (/ (* direction (- exit-price entry)) risk))))))))

(defn baseline-tail-close [positions datasets config]
  (let [lookup (dataset-index datasets)]
    {:closeMinutes baseline-tail-close-minutes
     :variants
     (mapv
      (fn [close-minute]
        (let [selected
              (vec
               (keep (fn [position]
                       (when-let [dataset
                                  (get lookup [(signal-metric position :symbol)
                                               (position-day position)])]
                         (tail-close-result position dataset close-minute)))
                     positions))]
          {:closeMinute close-minute
           :gross (summarize-positions selected)
           :costs (cost-summary selected config)
           :walkForward (rolling-validation (vec (apply-cost selected 2)))
           :positions selected}))
      baseline-tail-close-minutes)}))

(defn enabled? [config module-name]
  (get-in config [:enabled module-name] true))

; Runs only the selected research modules and leaves baseline fields untouched.
(defn research [input]
  (let [config (normalize-config (:options input))
        datasets (vec (get input :datasets []))
        baseline (get input :baseline {})
        positions (vec (get baseline :positions []))
        reference-needed? (or (enabled? config "reference-orb")
                              (enabled? config "parity"))
        reference (when reference-needed? (reference-runs datasets config))
        total-r (number-value (:totalR baseline)
                              (number-value (:total-r baseline) 0))
        result {:baseline {:days (number-value (:days baseline) 0)
                           :signals (number-value (:signals baseline) 0)
                           :totalR total-r}
                :enabled (:enabled config)
                :earlyCloseByDay (:early-close-by-day config)}]
    (cond-> result
      (enabled? config "costs")
      (assoc :costs (cost-sensitivity positions config))

      (enabled? config "reference-orb")
      (assoc :referenceOrb (:runs reference))

      (enabled? config "parity")
      (assoc :parity {:ok (empty? (get-in reference [:parity :mismatches]))
                      :checked (get-in reference [:parity :checked])
                      :mismatches (vec (take 20 (get-in reference [:parity :mismatches])))})

      (enabled? config "statistics")
      (assoc :statistics
             (merge {:baseline (positions-with-statistics positions config)}
                    (when (:runs reference)
                      (into {}
                            (map (fn [[name run]]
                                   [name (positions-with-statistics (:positions run) config)])
                                 (:runs reference))))))

      (enabled? config "optimization")
      (assoc :optimization (optimization-research positions datasets))

      (enabled? config "paper-findings")
      (assoc :paperFindings (paper-findings datasets config))

      (enabled? config "fixed-index-microstructure")
      (assoc :fixedIndexMicrostructure
             (fixed-index-microstructure positions datasets config))

      (enabled? config "dynamic-exits")
      (assoc :dynamicExits (dynamic-exit-runs positions datasets))

      (enabled? config "entry-confirmation")
      (assoc :entryConfirmation (entry-confirmation-research positions datasets config))

      (enabled? config "index-regime-exits")
      (assoc :indexRegimeExits (index-regime-exits positions datasets config))

      (enabled? config "baseline-improvements")
      (assoc :baselineImprovements
             (baseline-improvements positions datasets config))

      (enabled? config "baseline-tail-close")
      (assoc :baselineTailClose (baseline-tail-close positions datasets config))

      (enabled? config "early-close")
      (assoc :earlyClose
             (vec (map (fn [day]
                         {:day day
                          :closeMinute (get (:early-close-by-day config) day)
                          :sessions (count (filter #(= (:day %) day) datasets))})
                       (filter #(contains? (:early-close-by-day config) %)
                               (distinct (map :day datasets)))))))))

(defn normalize-json [text]
  (js/JSON.stringify
   (clj->js (normalize-config
             (js->clj (js/JSON.parse text) :keywordize-keys true)))))

(defn research-json [text]
  (js/JSON.stringify
   (clj->js (research
             (js->clj (js/JSON.parse text) :keywordize-keys true)))))
