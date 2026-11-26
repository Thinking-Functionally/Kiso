(ns scalp-watch.strategy)

; Rejects invalid numeric fields before ORB calculations consume OHLCV input.
(defn finite-number? [n]
  (and (number? n) (= n n) (not (= n js/Infinity)) (not (= n (- 0 js/Infinity)))))

; Computes the arithmetic mean used for rolling-volume indicators.
(defn mean [numbers]
  (let [n (count numbers)]
    (if (= n 0) 0 (/ (reduce + 0 numbers) n))))

; Reads a numeric bar field with an explicit zero fallback.
(defn bar-number [bar field]
  (get bar field 0))

; Adds cumulative VWAP and the rolling ten-bar volume average without mutating input.
(defn enrich-bars [bars]
  (loop [remaining bars
         cumulative-pv 0
         cumulative-volume 0
         recent []
         output []]
    (if-let [bar (first remaining)]
      (let [high (bar-number bar :high)
            low (bar-number bar :low)
            close (bar-number bar :close)
            volume (bar-number bar :volume)
            typical (/ (+ high low close) 3)
            next-pv (+ cumulative-pv (* typical volume))
            next-volume (+ cumulative-volume volume)
            next-recent (vec (take-last 10 (conj recent volume)))]
        (recur (next remaining)
               next-pv
               next-volume
               next-recent
               (conj output
                     (assoc bar
                            :vwap (if (> next-volume 0) (/ next-pv next-volume) close)
                            :vol-ma10 (mean next-recent)))))
      output)))

; Returns ORH/ORL only after the configured opening window is fully complete.
(defn opening-range [bars options]
  (let [open-minute (get options :market-open 540)
        open-mins (get options :open-mins 15)
        window-end (+ open-minute open-mins)
        last-minute (if (empty? bars) 0 (get (last bars) :minute 0))
        window (filter (fn [bar]
                         (let [minute (get bar :minute 0)]
                           (and (>= minute open-minute) (< minute window-end))))
                       bars)]
    (when (and (seq window) (>= (+ last-minute 1) window-end))
      {:orh (reduce max (map #(get % :high 0) window))
       :orl (reduce min (map #(get % :low 0) window))
       :window-end window-end})))

; Checks finite OHLCV, bar ordering, and non-negative volume.
(defn valid-bar? [bar]
  (let [high (get bar :high)
        low (get bar :low)
        close (get bar :close)
        volume (get bar :volume)]
    (and (finite-number? high)
         (finite-number? low)
         (finite-number? close)
         (finite-number? volume)
         (>= high low)
         (<= low close high)
         (>= volume 0))))

; Applies price/VWAP/volume-confirmation rules and returns long, short, or nil.
(defn signal-side [bar rng options]
  (let [price (get bar :close 0)
        vwap (get bar :vwap price)
        vol-ma (get bar :vol-ma10 0)
        volume (get bar :volume 0)
        factor (get options :vol-factor 1.5)]
    (when (and (> vol-ma 0) (>= volume (* vol-ma factor)))
      (cond
        (and (> price (:orh rng)) (>= price vwap)) "long"
        (and (< price (:orl rng)) (<= price vwap)) "short"
        :else nil))))

; Builds entry, stop, target, risk, ORB, VWAP and volume-ratio signal data.
(defn make-signal [bar rng side options]
  (let [price (get bar :close 0)
        midpoint (/ (+ (:orh rng) (:orl rng)) 2)
        reference-stop (if (= (get options :stop-mode "range") "mid")
                         midpoint
                         (if (= side "long") (:orl rng) (:orh rng)))
        stop-r (get options :stop-r 1)
        reference-risk (js/Math.abs (- price reference-stop))
        risk (* reference-risk stop-r)
        stop (if (= side "long") (- price risk) (+ price risk))]
    (when (> risk 0)
      {:symbol (get options :symbol "")
       :side side
       :time (get bar :time "")
       :minute (get bar :minute 0)
       :price price
       :orh (:orh rng)
       :orl (:orl rng)
       :vwap (get bar :vwap price)
       :vol-ratio (/ (get bar :volume 0) (get bar :vol-ma10 1))
       :stop stop
       :target (if (= side "long")
                 (+ price (* (get options :target-r 2) risk))
                 (- price (* (get options :target-r 2) risk)))
       :risk risk})))

; Calculates direction-adjusted R and percentage return for a simulated exit.
(defn exit-result [signal bar reason]
  (let [direction (if (= (:side signal) "long") 1 -1)
        price (get bar :price (:price signal))]
    {:time (get bar :time (:time signal))
     :price price
     :reason reason
     :r (/ (* (- price (:price signal)) direction) (:risk signal))
     :pct (* (/ (* (- price (:price signal)) direction) (:price signal)) 100)}))

(defn position-state [position dataset-day market-day market-minute]
  (let [reason (get position :reason "open")]
    (if (and (= reason "close")
             (= dataset-day market-day)
             (< market-minute 960))
      "open"
      reason)))

(defn position-state-json [text]
  (let [input (js->clj (js/JSON.parse text) :keywordize-keys true)]
    (js/JSON.stringify
     (position-state (:position input)
                     (:dataset-day input)
                     (:market-day input)
                     (:market-minute input)))))

; Scans bars after entry, checking stop before target and closing at the last bar.
(defn simulate-exit [bars signal]
  (loop [remaining (filter (fn [bar] (> (get bar :minute 0) (:minute signal))) bars)]
    (if-let [bar (first remaining)]
      (let [high (get bar :high 0)
            low (get bar :low 0)
            long? (= (:side signal) "long")
            stopped? (if long? (<= low (:stop signal)) (>= high (:stop signal)))
            targeted? (if long? (>= high (:target signal)) (<= low (:target signal)))]
        (if stopped?
          (exit-result signal {:time (:time bar) :price (:stop signal)} "stop")
          (if targeted?
            (exit-result signal {:time (:time bar) :price (:target signal)} "target")
            (recur (next remaining)))))
      (let [final-bar (last bars)]
        (exit-result signal
                     (if final-bar
                       {:time (:time final-bar) :price (:close final-bar)}
                       {:time (:time signal) :price (:price signal)})
                     "close")))))

; Scans one complete session and enforces first-per-direction or every-bar behavior.
(defn scan [bars options]
  (if (and (every? valid-bar? bars) (seq bars))
    (let [enriched (enrich-bars bars)
          rng (opening-range enriched options)]
      (if rng
        (loop [remaining (filter #(>= (:minute %) (:window-end rng)) enriched)
               seen {}
               output []]
          (if-let [bar (first remaining)]
            (let [side (signal-side bar rng options)
                  duplicate? (and side (get seen side) (not (get options :every-bar false)))]
              (if (and side (not duplicate?))
                (let [signal (make-signal bar rng side options)]
                  (recur (next remaining)
                         (assoc seen side true)
                         (if signal (conj output signal) output)))
                (recur (next remaining) seen output)))
            {:range rng :bars enriched :signals output}))
        {:range nil :bars enriched :signals []}))
    {:range nil :bars [] :signals [] :error "invalid-bar-data"}))

; Runs ORB scan plus exit simulation for one symbol/session and returns a stable result shape.
(defn analyze [input]
  (let [raw-bars (vec (get input :bars []))
        raw-options (get input :options {})
        symbol (get raw-options :symbol (get input :symbol ""))
        us? (.endsWith (str symbol) ".US")
        market-open (if us? 570 540)
        market-close (if us? 960 810)
        options (merge {:market-open market-open :open-mins 15 :vol-factor 1.5 :stop-mode "range" :stop-r 1 :target-r 2 :every-bar false}
                       raw-options)
        bars (vec (filter (fn [bar]
                            (let [minute (get bar :minute 0)]
                              (and (>= minute market-open)
                                   (< minute market-close))))
                          raw-bars))
        result (scan bars options)]
    (if (:error result)
      {:ok false :error (:error result)}
      (let [signals (:signals result)
            exits (map (fn [signal] (assoc (simulate-exit (:bars result) signal) :signal signal)) signals)
            latest (last (:bars result))]
        {:ok true
         :symbol symbol
         :range (:range result)
         :latest latest
         :signals signals
         :positions (vec exits)}))))

; Aggregates equal-strategy session analyses into win rate, R and exit statistics.
(defn backtest [input]
  (let [days (get input :days [])
        options (get input :options {})
        results (map (fn [day]
                       (analyze {:bars (get day :bars [])
                                 :options (assoc options :symbol (get day :symbol ""))}))
                     days)
        positions (vec (mapcat :positions results))
        wins (filter #(> (:r %) 0) positions)
        total-r (reduce + 0 (map :r positions))
        average-pct (if (empty? positions) 0
                        (/ (reduce + 0 (map :pct positions)) (count positions)))]
    {:ok true
     :days (count days)
     :signals (count positions)
     :wins (count wins)
     :win-rate (if (empty? positions) 0 (* 100 (/ (count wins) (count positions))))
     :total-r total-r
     :average-r (if (empty? positions) 0 (/ total-r (count positions)))
     :average-pct average-pct
     :targets (count (filter #(= (:reason %) "target") positions))
     :stops (count (filter #(= (:reason %) "stop") positions))
     :closes (count (filter #(= (:reason %) "close") positions))
     :positions positions}))

; Parses and validates ORB options crossing a JSON host boundary.
(defn validate-options-json [text]
  (let [options (js->clj (js/JSON.parse text) :keywordize-keys true)
        open-mins (get options :open-mins 15)
        factor (get options :vol-factor 1.5)
        stop-r (get options :stop-r 1)
        target-r (get options :target-r 2)]
    {:ok (and (integer? open-mins) (>= open-mins 1) (<= open-mins 60)
              (finite-number? factor) (>= factor 0.1) (<= factor 20)
              (finite-number? stop-r) (>= stop-r 0.1) (<= stop-r 20)
              (finite-number? target-r) (>= target-r 0.1) (<= target-r 20))}))

; JSON wrapper for one-session ORB analysis.
(defn analyze-json [text]
  (js/JSON.stringify
   (clj->js (analyze (js->clj (js/JSON.parse text) :keywordize-keys true)))))

; JSON wrapper for multi-session backtest analysis.
(defn backtest-json [text]
  (js/JSON.stringify
   (clj->js (backtest (js->clj (js/JSON.parse text) :keywordize-keys true)))))
