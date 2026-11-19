(ns scalp-watch.monitor)

; Resets sent, attempts, pending and summary state when the trading day changes.
(defn day-state [state day]
  (if (= (:day state) day)
    state
    {:day day :sent {} :attempts {} :pending {} :summarized false}))

; Creates the per-day dedupe key from symbol, side and signal-bar minute.
(defn signal-key [signal]
  (str (:symbol signal) "/" (:side signal) "/" (:minute signal)))

; Filters out the currently forming candle and keeps only closed one-minute bars.
(defn completed-bars [bars now-minute]
  (vec (filter (fn [bar] (<= (+ (get bar :minute 0) 1) now-minute)) bars)))

; Reads string or keyword map keys returned through JSON round trips.
(defn state-get [m key default]
  (get m key (get m (keyword key) default)))

; Returns true when a signal is older than the configured maximum notification age.
(defn stale? [signal now-minute max-age]
  (> (- now-minute (get signal :minute 0) 1) max-age))

; Classifies one signal as notify, stale, delivered, or abandoned-by-attempt-limit.
(defn candidate [position state channels now-minute max-age]
  (let [signal (:signal position)
        key (signal-key signal)
        attempts (state-get (:attempts state) key 0)
        sent? (state-get (:sent state) key false)
        pending (state-get (:pending state) key channels)]
    (cond
      sent? nil
      (>= attempts 3) {:key key :abandon true :position position :failed pending}
      (stale? signal now-minute max-age) {:key key :stale true :position position}
      :else {:key key
             :position position
             :channels pending
             :attempt (inc attempts)})))

; Advances monitor state and produces notification candidates for the current poll.
(defn transition [input]
  (let [day (:day input)
        state (day-state (:state input) day)
        analyses (:analyses input)
        channels (vec (:channels input))
        now-minute (:now-minute input)
        max-age (:max-signal-age input)
        candidates (mapcat (fn [analysis]
                             (map #(candidate % state channels now-minute max-age)
                                  (:positions analysis)))
                           analyses)
        actionable (vec (remove nil? candidates))
        ignored (filter #(or (:stale %) (:abandon %)) actionable)
        notifications (vec (filter #(not (or (:stale %) (:abandon %))) actionable))
        sent (reduce (fn [out item] (assoc out (:key item) true))
                     (:sent state)
                     ignored)
        pending (reduce dissoc (:pending state) (map :key ignored))
        attempts (reduce (fn [out item] (assoc out (:key item) (:attempt item)))
                         (:attempts state)
                         notifications)]
    {:state {:day day
             :sent sent
             :attempts attempts
             :pending pending
             :summarized (:summarized state)}
     :notifications notifications
     :ignored-stale (count (filter :stale actionable))
     :ignored-abandoned (count (filter :abandon actionable))}))

; Marks successful deliveries sent and stores only failed channels for retry.
(defn apply-results [input]
  (let [state (:state input)
        results (:results input)]
    (reduce (fn [out result]
              (let [key (:key result)
                    failed (vec (:failed result))]
                (if (empty? failed)
                  (-> out
                      (assoc-in [:sent key] true)
                      (update :pending dissoc key))
                  (assoc-in out [:pending key] failed))))
            state
            results)))

; Aggregates session positions and exit-reason/R/P&L statistics.
(defn close-summary [analyses]
  (let [positions (vec (mapcat :positions analyses))
        total-r (reduce + 0 (map :r positions))
        total-pct (reduce + 0 (map :pct positions))]
    {:signals (count positions)
     :wins (count (filter #(> (:r %) 0) positions))
     :stops (count (filter #(= (:reason %) "stop") positions))
     :targets (count (filter #(= (:reason %) "target") positions))
     :closed (count (filter #(= (:reason %) "close") positions))
     :total-r total-r
     :average-r (if (empty? positions) 0 (/ total-r (count positions)))
     :average-pct (if (empty? positions) 0 (/ total-pct (count positions)))
     :positions positions}))

; JSON boundary wrapper for monitor transition state.
(defn transition-json [text]
  (js/JSON.stringify
   (clj->js (transition
             (js->clj (js/JSON.parse text) :keywordize-keys true)))))

; JSON boundary wrapper for delivery acknowledgement/retry state.
(defn apply-results-json [text]
  (js/JSON.stringify
   (clj->js (apply-results
             (js->clj (js/JSON.parse text) :keywordize-keys true)))))

; JSON boundary wrapper for closed-bar filtering.
(defn completed-bars-json [text]
  (js/JSON.stringify
   (clj->js (completed-bars
             (get (js->clj (js/JSON.parse text) :keywordize-keys true) :bars [])
             (get (js->clj (js/JSON.parse text) :keywordize-keys true) :now-minute 0)))))

; JSON boundary wrapper for closing-summary generation.
(defn summary-json [text]
  (js/JSON.stringify
   (clj->js (close-summary
             (js->clj (js/JSON.parse text) :keywordize-keys true)))))

; Classifies waiting-open, pre-open, market, no-data, or closed lifecycle phase.
(defn market-phase [input]
  (let [now-minute (:now-minute input)
        open-minute (:market-open input)
        close-minute (:market-close input)
        got (:got input)]
    (cond
      (:weekend input) "closed"
      (>= now-minute (+ close-minute 5)) "closed"
      (< now-minute (- open-minute 1)) "waiting-open"
      (< now-minute open-minute) "pre-open"
      (and (not got) (>= now-minute (+ open-minute 30))) "no-data"
      :else "market")))

; JSON boundary wrapper for market lifecycle classification.
(defn market-phase-json [text]
  (let [input (js->clj (js/JSON.parse text) :keywordize-keys true)]
    (js/JSON.stringify (clj->js {:phase (market-phase input)}))))
