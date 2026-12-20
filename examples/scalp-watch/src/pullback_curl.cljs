(ns scalp-watch.pullback-curl)

(def defaults
  {:impulseBars 5
   :baseBars 3
   :impulsePct 0.5
   :pullbackPct 0.1
   :volumeMultiple 1.5
   :volumeLookback 10
   :candleStrength 0.7})

(defn mean [values]
  (if (empty? values)
    0
    (/ (reduce + 0 values) (count values))))

(defn number-value [value fallback]
  (if (and (number? value)
           (= value value)
           (not (= value js/Infinity))
           (not (= value (- 0 js/Infinity))))
    value
    fallback))

(defn config [options]
  (merge defaults
         {:impulseBars (max 2 (int (number-value (:impulseBars options) 5)))
          :baseBars (max 2 (int (number-value (:baseBars options) 3)))
          :impulsePct (max 0 (number-value (:impulsePct options) 0.5))
          :pullbackPct (max 0 (number-value (:pullbackPct options) 0.1))
          :volumeMultiple (max 0 (number-value (:volumeMultiple options) 1.5))
          :volumeLookback (max 1 (int (number-value (:volumeLookback options) 10)))
          :candleStrength (max 0 (min 1 (number-value (:candleStrength options) 0.7)))}))

(defn cumulative-vwap [bars end-index]
  (loop [index 0 notional 0 volume 0]
    (if (> index end-index)
      (when (pos? volume) (/ notional volume))
      (let [bar (get bars index)
            typical (/ (+ (:high bar) (:low bar) (:close bar)) 3)]
        (recur (inc index)
               (+ notional (* typical (:volume bar)))
               (+ volume (:volume bar)))))))

(defn close-strength [bar direction]
  (let [range (- (:high bar) (:low bar))]
    (if (<= range 0)
      0
      (if (= direction 1)
        (/ (- (:close bar) (:low bar)) range)
        (/ (- (:high bar) (:close bar)) range)))))

(defn monotonic-base? [bars direction]
  (loop [remaining bars]
    (if (< (count remaining) 2)
      true
      (let [previous (first remaining)
            current (second remaining)
            pass? (if (= direction 1)
                    (>= (:low current) (:low previous))
                    (<= (:high current) (:high previous)))]
        (if pass? (recur (rest remaining)) false)))))

(defn monotonic-lows? [bars direction]
  (monotonic-base? bars direction))

(defn min-metric [bars metric]
  (reduce min (map metric bars)))

(defn max-metric [bars metric]
  (reduce max (map metric bars)))

(defn pullback-pass? [base impulse-high impulse-low direction pullback-pct]
  (if (= direction 1)
    (<= (min-metric base :low)
        (* impulse-high (- 1 (/ pullback-pct 100))))
    (>= (max-metric base :high)
        (* impulse-low (+ 1 (/ pullback-pct 100))))))

(defn detect-signal [bars index options]
  (let [options (config options)
        bars (vec bars)
        required (max (+ (:impulseBars options) (:baseBars options))
                      (:volumeLookback options))]
    (when (and (integer? index)
               (>= index required)
               (< index (count bars)))
      (let [trigger (get bars index)
            base-end (dec index)
            base-start (- base-end (dec (:baseBars options)))
            impulse-end (dec base-start)
            impulse-start (- impulse-end (dec (:impulseBars options)))
            impulse (subvec bars impulse-start (inc impulse-end))
            base (subvec bars base-start (inc base-end))
            volume-bars (subvec bars (- index (:volumeLookback options)) index)
            impulse-open (:open (first impulse))
            impulse-close (:close (last impulse))
            delta (- impulse-close impulse-open)
            direction (if (= delta 0) 0 (if (> delta 0) 1 -1))
            impulse-move-pct (* 100 (js/Math.abs (/ delta impulse-open)))
            impulse-high (max-metric impulse :high)
            impulse-low (min-metric impulse :low)
            local-break? (if (= direction 1)
                           (> (:close trigger) (max-metric base :high))
                           (< (:close trigger) (min-metric base :low)))
            average-volume (mean (map :volume volume-bars))
            vwap (cumulative-vwap bars index)
            prior-vwap (cumulative-vwap bars (dec index))
            vwap-aligned? (if (= direction 1)
                            (and (>= (:close trigger) vwap)
                                 (>= vwap prior-vwap))
                            (and (<= (:close trigger) vwap)
                                 (<= vwap prior-vwap)))
            stop (if (= direction 1)
                   (min-metric base :low)
                   (max-metric base :high))]
        (when (and (not= direction 0)
                   (>= impulse-move-pct (:impulsePct options))
                   (monotonic-lows? base direction)
                   (pullback-pass? base impulse-high impulse-low direction
                                   (:pullbackPct options))
                   local-break?
                   (>= (close-strength trigger direction)
                       (:candleStrength options))
                   (pos? average-volume)
                   (>= (:volume trigger)
                       (* average-volume (:volumeMultiple options)))
                   vwap-aligned?)
          {:side (if (= direction 1) "long" "short")
           :direction direction
           :signalMinute (:minute trigger)
           :entryMinute (inc (:minute trigger))
           :entryIndex (inc index)
           :stop stop
           :triggerClose (:close trigger)
           :vwap vwap
           :impulseMovePct impulse-move-pct
           :baseHigh (max-metric base :high)
           :baseLow (min-metric base :low)
           :volumeMultiple (/ (:volume trigger) average-volume)
           :closeStrength (close-strength trigger direction)})))))

(defn simulate-trade [bars signal options]
  (let [bars (vec bars)
        target-r (number-value (:targetR options) 1)
        max-bars (max 1 (int (number-value (:maxBars options) 5)))
        cost-bps (max 0 (number-value (:costBps options) 0))
        entry-bar (get bars (:entryIndex signal))]
    (when entry-bar
      (let [entry (:open entry-bar)
            direction (:direction signal)
            risk (* direction (- entry (:stop signal)))]
        (when (pos? risk)
          (let [target (+ entry (* direction risk target-r))
                end-index (min (dec (count bars))
                               (+ (:entryIndex signal) (dec max-bars)))
                result
                (loop [index (:entryIndex signal)]
                  (when (<= index end-index)
                    (let [bar (get bars index)
                          stop-hit? (if (= direction 1)
                                      (<= (:low bar) (:stop signal))
                                      (>= (:high bar) (:stop signal)))
                          target-hit? (if (= direction 1)
                                        (>= (:high bar) target)
                                        (<= (:low bar) target))]
                      (cond
                        stop-hit?
                        {:exitBar bar :exitPrice (:stop signal) :reason "stop"
                         :grossR -1}

                        target-hit?
                        {:exitBar bar :exitPrice target :reason "target"
                         :grossR target-r}

                        :else
                        (recur (inc index))))))
                final-result
                (if result
                  result
                  (let [exit-bar (get bars end-index)
                        exit-price (:close exit-bar)]
                    {:exitBar exit-bar
                     :exitPrice exit-price
                     :reason (if (< end-index (dec (count bars))) "timeout" "eod")
                     :grossR (/ (* direction (- exit-price entry)) risk)}))
                cost-r (/ (* 2 entry (/ cost-bps 10000)) risk)]
            {:symbol (:symbol signal)
             :day (:day signal)
             :side (:side signal)
             :signalMinute (:signalMinute signal)
             :entryMinute (:minute entry-bar)
             :exitMinute (:minute (:exitBar final-result))
             :entry entry
             :stop (:stop signal)
             :target target
             :risk risk
             :exitPrice (:exitPrice final-result)
             :reason (:reason final-result)
             :grossR (:grossR final-result)
             :costR cost-r
             :netR (- (:grossR final-result) cost-r)}))))))

(defn regular-bars [dataset]
  (vec (sort-by :minute
                 (filter #(and (integer? (:minute %))
                               (>= (:minute %) 570)
                               (< (:minute %) 960))
                         (:bars dataset)))))

(defn signal-list [dataset strategy-options]
  (let [bars (regular-bars dataset)]
    {:bars bars
     :signals
     (vec
      (keep-indexed
       (fn [index _]
         (when-let [signal (detect-signal bars index strategy-options)]
           (assoc signal :symbol (:symbol dataset) :day (:day dataset))))
       bars))}))

(defn sequential-positions [session options]
  (:positions
   (reduce
    (fn [{:keys [next-minute positions]} signal]
      (if (< (:entryMinute signal) next-minute)
        {:next-minute next-minute :positions positions}
        (if-let [trade (simulate-trade (:bars session) signal options)]
          {:next-minute (inc (:exitMinute trade))
           :positions (conj positions trade)}
          {:next-minute next-minute :positions positions})))
    {:next-minute 0 :positions []}
    (:signals session))))

(defn metric-values [positions metric]
  (vec (map #(number-value (get % metric) 0) positions)))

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
               {:current next-current :longest (max longest next-current)}))
           {:current 0 :longest 0}
           values)))

(defn summarize-positions [positions metric]
  (let [values (metric-values positions metric)
        wins (vec (filter pos? values))
        losses (vec (filter #(<= % 0) values))
        count-value (count values)
        average-win (mean wins)
        average-loss (if (empty? losses) 0 (js/Math.abs (mean losses)))
        average-r (mean values)]
    {:trades count-value
     :wins (count wins)
     :winRate (if (pos? count-value) (* 100 (/ (count wins) count-value)) 0)
     :totalR (reduce + 0 values)
     :averageR average-r
     :averageWinR average-win
     :averageLossR average-loss
     :payoffRatio (if (pos? average-loss) (/ average-win average-loss) 0)
     :breakEvenWinRate
     (if (pos? (+ average-win average-loss))
       (* 100 (/ average-loss (+ average-win average-loss)))
       0)
     :maximumDrawdownR (maximum-drawdown values)
     :longestLossRun (longest-loss-run values)}))

(defn summarize-period [positions]
  (assoc (summarize-positions positions :netR)
         :days (count (distinct (map :day positions)))))

(defn walk-forward [positions]
  (let [days (vec (sort (distinct (map :day positions))))]
    (if (< (count days) 2)
      {:train (summarize-period positions)
       :validation (summarize-period [])}
      (let [train-count (int (js/Math.ceil (* (count days) 0.6)))
            split-day (get days (dec train-count))]
        {:train (summarize-period (filter #(<= (:day %) split-day) positions))
         :validation (summarize-period (filter #(> (:day %) split-day) positions))}))))

(def index-symbols
  #{"SP500.US" "XYZ100.US" "JP225.US" "KR200.US"
    "NIFTY.US" "DXY.US" "H100.US" "IBOV.US"})

(defn grouped-summary [positions group-key]
  (into {}
        (map (fn [[name rows]]
               [name (summarize-positions (vec rows) :netR)])
             (group-by group-key positions))))

(defn ranked-summary [positions group-key]
  (->> (group-by group-key positions)
       (map (fn [[name rows]]
              {:name name :summary (summarize-positions (vec rows) :netR)}))
       (sort-by #(get-in % [:summary :averageR]) >)
       (take 10)
       vec))

(defn variant-result [sessions target-r max-bars cost-bps strategy-options]
  (let [positions
        (vec
         (mapcat #(sequential-positions
                   %
                   {:targetR target-r :maxBars max-bars :costBps cost-bps})
                 sessions))]
    {:name (str "target" target-r "R-hold" max-bars "m-cost" cost-bps "bps")
     :targetR target-r
     :maxBars max-bars
     :costBps cost-bps
     :strategy strategy-options
     :gross (summarize-positions positions :grossR)
     :net (summarize-positions positions :netR)
     :bySide (grouped-summary positions :side)
     :byMarket
     {:index (summarize-positions
              (vec (filter #(contains? index-symbols (:symbol %)) positions)) :netR)
      :nonIndex (summarize-positions
                 (vec (filter #(not (contains? index-symbols (:symbol %))) positions)) :netR)}
     :walkForward (walk-forward positions)
     :topSymbols (ranked-summary positions :symbol)
     :topDays (ranked-summary positions :day)
     :positions positions}))

(defn backtest [input]
  (let [options (:options input)
        strategy-options (config (:strategy options))
        target-rs (vec (get options :targetRs [0.5 1 1.5]))
        max-bars-list (vec (get options :maxBars [3 5 10]))
        cost-bps-list (vec (get options :costBps [0 2 5 10]))
        datasets (vec (get input :datasets []))
        sessions (mapv #(signal-list % strategy-options) datasets)]
    {:sessions (count datasets)
     :signals (reduce + 0 (map #(count (:signals %)) sessions))
     :period {:firstDay (first (sort (distinct (map :day datasets))))
              :lastDay (last (sort (distinct (map :day datasets))))}
     :config strategy-options
     :variants
     (vec (for [target-r target-rs
                max-bars max-bars-list
                cost-bps cost-bps-list]
            (variant-result sessions target-r max-bars cost-bps strategy-options)))}))

(defn detect-json [text]
  (let [input (js->clj (js/JSON.parse text) :keywordize-keys true)]
    (js/JSON.stringify
     (clj->js (detect-signal (:bars input) (:index input) (:options input))))))

(defn simulate-json [text]
  (let [input (js->clj (js/JSON.parse text) :keywordize-keys true)]
    (js/JSON.stringify
     (clj->js (simulate-trade (:bars input) (:signal input) (:options input))))))

(defn backtest-json [text]
  (js/JSON.stringify
   (clj->js (backtest
             (js->clj (js/JSON.parse text) :keywordize-keys true)))))
