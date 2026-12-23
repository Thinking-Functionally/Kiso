(ns scalp-watch.main
  (:require [clojure.string :as string]
            [scalp-watch.chart-ui :as chart-ui]
            [scalp-watch.history :as history]
            [scalp-watch.strategy :as strategy]))

(js* "import { Terminal } from '@xterm/xterm';
import { FitAddon } from '@xterm/addon-fit';
import '@xterm/xterm/css/xterm.css';
import './style.css';")

(def default-config
  {:symbols ["NVDA.US" "TSLA.US" "AAPL.US"]
   :open-mins 15
   :vol-factor 1.5
   :stop-mode "range"
   :stop-r 1
   :target-r 2
   :max-signal-age 5
   :every-bar false
   :shadowResearch {"parity" true
                    "costs" true
                    "reference-orb" true
                    "statistics" true
                    "early-close" true
                    "optimization" true
                    "paper-findings" true
                    "fixed-index-microstructure" false
                    "dynamic-exits" false
                    "entry-confirmation" false
                    "index-regime-exits" false}
   :provider "hyperliquid"
   :speed 35})

(def state (atom {:config default-config
                  :selected-chart-symbol nil
                  :started-at (.getTime (js/Date.))
                  :asset-offset 0
                  :sort-key :symbol
                  :event-offset 0
                  :candidate-symbols []
                  :candidate-day nil
                  :candidate-ready 0
                  :or-refresh-day nil
                  :live-index 0
                  :monitor {}
                  :event-seen {:ranges #{} :signals #{} :results #{} :paper #{} :status #{}}
                  :channels []
                  :events []
                  :sent []
                  :datasets []
                  :cursor 15
                  :running false
                  :timer nil
                  :input ""
                  :command-history []
                  :history-index -1
                  :history-draft ""
                  :wizard nil
                  :mode "idle"}))

(def terminal
  (js/Terminal.
   #js {:cursorBlink true
        :fontFamily "SFMono-Regular, Cascadia Code, monospace"
        :fontSize 11.5
        :lineHeight 1.25
        :scrollback 1000
        :theme #js {:background "#090c0a"
                    :foreground "#dce7df"
                    :cursor "#79d5a4"
                    :selectionBackground "#2b5e45"
                    :black "#101512"
                    :red "#f1786d"
                    :green "#62c98f"
                    :yellow "#e2c56e"
                    :blue "#77a9e8"
                    :magenta "#c19be3"
                    :cyan "#6cc8c8"
                    :white "#dce7df"}}))

(def fit-addon (js/FitAddon.))
(def analysis-cache (atom {}))

(def render-buffer (atom nil))

(def ansi-reset "\u001b[0m")
(def ansi-green "\u001b[32m")
(def ansi-red "\u001b[31m")
(def ansi-yellow "\u001b[33m")
(def ansi-cyan "\u001b[36m")
(def ansi-dim "\u001b[2m")
(def ansi-bold "\u001b[1m")

; Strips unsafe control characters before untrusted data is written to xterm.
(defn safe-terminal-text [value]
  (.replace (str value) (js/RegExp. "[\\x00-\\x08\\x0B-\\x1A\\x1C-\\x1F\\x7F-\\x9F]" "g") ""))

; Writes one sanitized string to the terminal without adding a newline.
(defn write! [value]
  (.write terminal (safe-terminal-text value)))

; Concatenates values, sanitizes them, and writes one terminal line.
(defn line! [& values]
  (let [text (safe-terminal-text (apply str values))]
    (if (some? @render-buffer)
      (swap! render-buffer conj text)
      (.writeln terminal text))))

; Pads or clips plain text to a stable dashboard column width.
(defn fixed [value width]
  (let [text (str value)
        clipped (if (> (count text) width) (subs text 0 width) text)]
    (.padEnd clipped width " ")))

; Formats a number with fixed decimal precision and column width.
(defn number-fixed [value digits width]
  (fixed (.toFixed (js/Number. value) digits) width))

; Maps wizard field identifiers to config atom paths.
(defn config-path [id]
  (case id
    :symbols [:symbols]
    :open-mins [:open-mins]
    :vol-factor [:vol-factor]
    :stop-mode [:stop-mode]
    :stop-r [:stop-r]
    :target-r [:target-r]
    :max-signal-age [:max-signal-age]
    :every-bar [:every-bar]
    :provider [:provider]
    nil))

; Loads non-secret local preferences from browser localStorage with safe defaults.
(declare load-ui-history!)

(defn load-config! []
  (try
    (let [saved (js/localStorage.getItem "scalp-watch-config")]
      (when saved
        (let [stored (js->clj (js/JSON.parse saved) :keywordize-keys true)
              merged (merge default-config stored)]
          (swap! state assoc :config
                 (assoc merged :shadowResearch
                        (merge (:shadowResearch default-config)
                               (:shadowResearch stored {})))))))
    (catch :default error
      (js/console.error "config-load-error" error)))
  (load-ui-history!))

; Persists non-secret dashboard preferences to browser localStorage.
(defn save-config! []
  (js/localStorage.setItem "scalp-watch-config"
                           (js/JSON.stringify (clj->js (:config @state)))))

; Parses API JSON and raises a visible error for non-success responses.
(defn save-ui-history! []
  (try
    (js/localStorage.setItem "scalp-watch-events"
                             (js/JSON.stringify (clj->js (:events @state))))
    (js/localStorage.setItem "scalp-watch-commands"
                             (js/JSON.stringify (clj->js (:command-history @state))))
    (catch :default error
      (js/console.error "history-save-error" error))))

(defn load-ui-history! []
  (try
    (let [stored-events (js/localStorage.getItem "scalp-watch-events")
          stored-commands (js/localStorage.getItem "scalp-watch-commands")
          events (if stored-events
                   (js->clj (js/JSON.parse stored-events) :keywordize-keys true)
                   [])
          commands (if stored-commands
                     (js->clj (js/JSON.parse stored-commands))
                     [])]
      (swap! state assoc
             :events (vec (take-last history/event-limit
                                     (filter #(and (map? %) (string? (:text %))) events)))
             :command-history (vec (take-last history/command-limit
                                              (filter string? commands)))))
    (catch :default error
      (js/console.error "history-load-error" error))))

(defn parse-response [response]
  (-> (.text response)
      (.then (fn [body]
               (let [data (if (= body "")
                            {}
                            (js->clj (js/JSON.parse body) :keywordize-keys true))]
                 (if (.-ok response)
                   data
                   (throw (js/Error. (str (get data :error "request-failed"))))))))))

; Executes a browser fetch request and returns parsed Clojure data.
(defn request [path options]
  (-> (js/fetch path (or options #js {}))
      (.then parse-response)))

; Posts Clojure data as JSON to a local/server API.
(defn post-json [path body]
  (request path #js {:method "POST"
                     :headers #js {"content-type" "application/json"}
                     :body (js/JSON.stringify (clj->js body))}))

; Displays an error in the terminal using sanitized error text.
(defn show-error! [error]
  (line! ansi-red "ERROR " ansi-reset (.-message error)))

; Renders the command prompt used by explicit terminal interactions.
(defn with-prompt! []
  (write! (str ansi-cyan "scalp-watch> " ansi-reset)))

; Converts UI preferences into the canonical Kiso strategy option map.
(defn strategy-options [config]
  {:symbol ""
   :market-open 540
   :open-mins (:open-mins config)
   :vol-factor (:vol-factor config)
   :stop-mode (:stop-mode config)
   :stop-r (:stop-r config)
   :target-r (:target-r config)
   :every-bar (:every-bar config)
   :max-signal-age (:max-signal-age config)
   :shadowResearch (:shadowResearch config)})

; Analyzes the currently visible prefix of one dataset for dashboard rendering.
(defn row-analysis [dataset cursor config]
  (let [bars (:bars dataset)
        regular-bars (vec (filter #(< (:minute %) 960) bars))
        cache-key [(:symbol dataset) cursor (count bars) (:time (last regular-bars)) config]]
    (or (get @analysis-cache cache-key)
        (let [visible-bars (vec (take cursor regular-bars))
              symbol (:symbol dataset)
              options (assoc (strategy-options config)
                             :symbol symbol
                             :market-open (if (.endsWith (str symbol) ".US") 570 540))
              analysis (strategy/analyze {:bars visible-bars :options options})]
          (swap! analysis-cache assoc cache-key analysis)
          analysis))))

; Returns the latest simulated position/signaled exit for one symbol.
(defn latest-position [analysis]
  (last (:positions analysis)))

; Returns green/red/dim based on signed market direction.
(defn color-value [value]
  (cond (> value 0) ansi-green (< value 0) ansi-red :else ansi-dim))

; Renders a compact ORL-to-ORH position marker or breakout percentage.
(defn position-bar [price rng]
  (if-not rng
    "forming"
    (let [orh (:orh rng)
          orl (:orl rng)
          pct (if (> price orh)
                (* 100 (/ (- price orh) orh))
                (if (< price orl) (* 100 (/ (- price orl) orl)) 0))
          fraction (if (= orh orl) 0.5 (/ (- price orl) (- orh orl)))
          marker (min 9 (max 0 (js/Math.round (* 9 fraction))))]
      (cond
        (> price orh) (str "▲ " (.toFixed (js/Number. pct) 2) "%")
        (< price orl) (str "▼ " (.toFixed (js/Number. pct) 2) "%")
        :else (str "L" (apply str (repeat marker "─")) "●"
                   (apply str (repeat (- 9 marker) "─")) "H")))))

; Appends a timestamped, typed event while retaining the most recent event window.
(declare event!)

(defn event-once! [key text & {:keys [kind]}]
  (when-not (some #{key} (get-in @state [:event-seen :status]))
    (swap! state update-in [:event-seen :status] (fnil conj []) key)
    (event! text :kind kind)))

(defn event! [text & {:keys [kind]}]
  (let [date (js/Date.)
        clock (str (.padStart (str (.getHours date)) 2 "0") ":"
                   (.padStart (str (.getMinutes date)) 2 "0") ":"
                   (.padStart (str (.getSeconds date)) 2 "0"))]
    (swap! state update :events
           #(history/append-event % {:text (str clock "  " text)
                                     :kind (or kind :dim)}))
    (save-ui-history!)))

; Detects new OR range, breakout and completed trade result events for one row.
(defn track-row-events! [dataset cursor config]
  (let [analysis (row-analysis dataset cursor config)
        rng (:range analysis)
        symbol (:symbol dataset)]
    (when (and rng (not (contains? (get-in @state [:event-seen :ranges]) symbol)))
      (swap! state update-in [:event-seen :ranges] conj symbol)
      (event! (str symbol " opening range set ORH "
                  (.toFixed (js/Number. (:orh rng)) 2) " / ORL "
                  (.toFixed (js/Number. (:orl rng)) 2))))
    (doseq [signal (:signals analysis)]
      (let [key (str symbol "/" (:side signal) "/" (:minute signal))]
        (when (not (contains? (get-in @state [:event-seen :signals]) key))
          (swap! state update-in [:event-seen :signals] conj key)
          (event! (str symbol " "
                      (if (= (:side signal) "long") "long breakout" "short breakdown")
                      " " (.toFixed (js/Number. (:price signal)) 2)
                      " at " (:time signal))
                  :kind (keyword (:side signal))))))
    (doseq [position (:positions analysis)]
      (when (not= (:reason position) "close")
        (let [signal (:signal position)
              key (str symbol "/" (:side signal) "/" (:minute signal) "/" (:reason position))]
          (when (not (contains? (get-in @state [:event-seen :results]) key))
            (swap! state update-in [:event-seen :results] conj key)
            (event! (str symbol " result "
                        (.toFixed (js/Number. (:price signal)) 2) " -> "
                        (.toFixed (js/Number. (:price position)) 2) " "
                        (:reason position) " "
                        (if (>= (:r position) 0) "+" "")
                        (.toFixed (js/Number. (:r position)) 2) "R")
                    :kind (keyword (:side signal)))))))))

; Tracks lifecycle and result events across every visible dataset.
(defn track-events! []
  (let [{:keys [datasets cursor config]} @state]
    (doseq [dataset datasets]
      (track-row-events! dataset cursor config))))

; Maps event type to long-green, short-red, success, error or dim ANSI color.
(defn event-color [kind]
  (case kind
    :long ansi-green
    :short ansi-red
    :success ansi-green
    :error ansi-red
    ansi-dim))

; Returns provider previous close, or falls back to the first available bar.
(defn previous-close [dataset]
  (or (get dataset :prev-close) (get (first (:bars dataset)) :close)))

; Formats the local dashboard wall clock as a display string.
(defn terminal-clock []
  (.toLocaleString (js/Date.) "en-CA"
                   #js {:hour12 false
                        :year "numeric" :month "2-digit" :day "2-digit"
                        :hour "2-digit" :minute "2-digit" :second "2-digit"}))

; Builds one fixed-width dashboard row with price, ORB, VWAP, volume and P&L.
(defn merge-datasets [existing incoming]
  (let [by-symbol (into {} (map (juxt :symbol identity) existing))]
    (-> (merge by-symbol (into {} (map (juxt :symbol identity) incoming)))
        vals
        vec)))

(declare market-clock)

(defn render-row [dataset cursor config]
  (if (empty? (:bars dataset))
    (str (fixed (:symbol dataset) 10)
         ansi-dim (fixed "—" 10) (fixed "—" 10) (fixed "NO DATA" 22)
         (fixed "no candle" 16) (fixed "—" 12) (fixed "—" 8)
         "excluded today" ansi-reset)
    (let [analysis (row-analysis dataset cursor config)
          latest (or (:latest analysis) (last (:bars dataset)))
          rng (:range analysis)
          position (latest-position analysis)
          close (get latest :close 0)
          previous (previous-close dataset)
          change (if (and previous (not= previous 0))
                   (* 100 (/ (- close previous) previous)) 0)
          vwap (get latest :vwap close)
          volume-ratio (let [ma (get latest :vol-ma10 0)]
                         (if (> ma 0) (/ (get latest :volume 0) ma) 0))
          signal (:signal position)
          side (:side signal)
          r (get position :r 0)
          clock (market-clock)
          reason (strategy/position-state position (:day dataset) (:day clock) (:minute clock))
          open? (= reason "open")
          range-text (if rng
                       (str "H " (.toFixed (js/Number. (:orh rng)) 2)
                            "/L " (.toFixed (js/Number. (:orl rng)) 2))
                       "forming")
          position-text (position-bar close rng)
          position-color (if-not rng ansi-yellow
                           (if (> close (:orh rng)) ansi-green
                             (if (< close (:orl rng)) ansi-red ansi-yellow)))
          signal-text (if signal
                        (str (cond
                               open? "● OPEN "
                               (= reason "close") "■ CLOSED EOD "
                               :else "■ CLOSED ")
                             (if (= side "long") "LONG " "SHORT ")
                             (.toFixed (js/Number. (:price signal)) 2) " "
                             (when-not (or open? (= reason "close")) (str reason " "))
                             (if (>= r 0) "+" "")
                             (.toFixed (js/Number. r) 2) "R")
                        "waiting")]
      (str (fixed (:symbol dataset) 10)
           (color-value change) (fixed (.toFixed (js/Number. close) 2) 10) ansi-reset
           (color-value change)
           (fixed (str (if (>= change 0) "+" "")
                       (.toFixed (js/Number. change) 2) "%") 10)
           ansi-reset
           (fixed range-text 22)
           position-color (fixed position-text 16) ansi-reset
           (fixed (str (.toFixed (js/Number. vwap) 2) (if (>= close vwap) " ↑" " ↓")) 12)
           (if (>= volume-ratio (:vol-factor config)) ansi-yellow ansi-dim)
           (fixed (str (.toFixed (js/Number. volume-ratio) 1) "x") 8) ansi-reset
           (if (= side "long") ansi-green (if (= side "short") ansi-red ansi-dim))
           signal-text ansi-reset))))

; Repaints the complete xterm TUI dashboard and event panel.
(defn render-events! []
  (let [element (js/document.getElementById "events-log")
        range-element (js/document.getElementById "events-range")
        events (:events @state)
        text (string/join "\n" (map :text events))
        at-bottom (>= (+ (.-scrollTop element) (.-clientHeight element))
                      (- (.-scrollHeight element) 8))
        previous-top (.-scrollTop element)]
    (when (not= (.-textContent element) text)
      (set! (.-textContent element) text)
      (set! (.-textContent range-element) (str (count events) " / 500 max"))
      (if at-bottom
        (set! (.-scrollTop element) (.-scrollHeight element))
        (set! (.-scrollTop element) previous-top)))))

(declare render-candidate-charts!)

(defn selected-chart-dataset []
  (let [symbol (:selected-chart-symbol @state)]
    (first (filter #(= (:symbol %) symbol) (:datasets @state)))))

(defn render-selected-chart! []
  (when-let [dataset (selected-chart-dataset)]
    (let [regular-bars (vec (filter #(and (>= (:minute %) 570)
                                          (< (:minute %) 960))
                                    (:bars dataset)))
          visible-bars (vec (take (:cursor @state) regular-bars))
          analysis (row-analysis dataset (:cursor @state) (:config @state))
          instrument (get-in dataset [:metadata :instrument])
          label (if instrument
                  (str (:symbol dataset) " · " (:providerSymbol dataset)
                       " · " (:displayName instrument))
                  (:symbol dataset))]
      (chart-ui/render! label visible-bars analysis))))

(defn close-chart! []
  (let [drawer (js/document.getElementById "candidate-chart")]
    (swap! state assoc :selected-chart-symbol nil)
    (.setAttribute drawer "aria-hidden" "true")
    (.remove (.-classList drawer) "open")
    (.replaceChildren (js/document.getElementById "chart-svg")))
  (render-candidate-charts!))

(defn open-chart! [symbol]
  (swap! state assoc :selected-chart-symbol symbol)
  (.add (.-classList (js/document.getElementById "candidate-chart")) "open")
  (render-candidate-charts!)
  (render-selected-chart!))

(defn render-candidate-charts! []
  (let [container (js/document.getElementById "candidate-chart-buttons")
        select (js/document.getElementById "chart-symbol-select")
        selected (:selected-chart-symbol @state)
        datasets (sort-by :symbol (filter #(seq (:bars %)) (:datasets @state)))
        add-option! (fn [symbol]
                      (let [option (js/document.createElement "option")]
                        (set! (.-value option) symbol)
                        (set! (.-textContent option) symbol)
                        (set! (.-selected option) (= symbol selected))
                        (.appendChild select option)))]
    (.replaceChildren container)
    (.replaceChildren select)
    (let [placeholder (js/document.createElement "option")]
      (set! (.-value placeholder) "")
      (set! (.-textContent placeholder) "Select candidate")
      (.appendChild select placeholder))
    (doseq [dataset datasets]
      (let [button (js/document.createElement "button")
            symbol (:symbol dataset)]
        (set! (.-textContent button) symbol)
        (set! (.-className button) (if (= symbol selected) "selected" ""))
        (.addEventListener button "click" (fn [_] (open-chart! symbol)))
        (.appendChild container button)
        (add-option! symbol)))
    (when selected (render-selected-chart!))))

(defn render-board! []
  (reset! render-buffer [])
  (let [{:keys [datasets cursor config mode asset-offset sort-key]} @state
        sort-value (fn [dataset]
                     (let [analysis (row-analysis dataset cursor config)
                           latest (:latest analysis)
                           position (latest-position analysis)
                           previous (previous-close dataset)]
                       (case sort-key
                         :last (get latest :close 0)
                         :change (if (and previous (not= previous 0))
                                   (* 100 (/ (- (get latest :close 0) previous) previous))
                                   0)
                         :volume (let [ma (get latest :vol-ma10 0)]
                                   (if (> ma 0) (/ (get latest :volume 0) ma) 0))
                         :signal (get position :r 0)
                         (:symbol dataset))))
        loaded (filter #(seq (:bars %)) datasets)
        pending (filter #(empty? (:bars %)) datasets)
        sorted-datasets (vec
                          (concat
                           (if (= sort-key :symbol)
                             (sort-by :symbol loaded)
                             (reverse (sort-by sort-value loaded)))
                           (sort-by :symbol pending)))
        max-cursor (apply max 1 (map #(count (:bars %)) datasets))
        progress (min 100 (* 100 (/ cursor max-cursor)))
        asset-limit 8
        asset-start (min (max 0 asset-offset) (max 0 (- (count sorted-datasets) asset-limit)))
        visible-datasets (vec (take asset-limit (drop asset-start sorted-datasets)))]
    (line! ansi-bold ansi-green " ORB OPENING RANGE BREAKOUT MONITOR " ansi-reset
           ansi-bold " " (terminal-clock) " " ansi-reset ansi-yellow mode ansi-reset)
    (line! ansi-dim
           " range " (:open-mins config) "m | volume >= " (:vol-factor config)
           "x | stop " (:stop-mode config) "/" (:stop-r config) "x | target " (:target-r config)
           "R | poll 30s | context 09:00-16:30 NY | sort " (name sort-key) " | " (:provider config)
           " | progress " (.toFixed progress 0) "%" ansi-reset)
    (line!)
    (line! ansi-bold ansi-cyan
           (fixed "SYMBOL" 10) (fixed "LAST" 10) (fixed "CHANGE" 10)
           (fixed "OPEN RANGE" 22) (fixed "POSITION" 16) (fixed "VWAP" 12)
           (fixed "VOL" 8) "SIGNAL / P&L" ansi-reset)
    (line! ansi-dim (apply str (repeat 104 "━")) ansi-reset)
    (doseq [dataset visible-datasets] (line! (render-row dataset cursor config)))
    (line! ansi-dim "ASSETS " (if (seq sorted-datasets) (inc asset-start) 0) "-"
           (min (count sorted-datasets) (+ asset-start asset-limit)) "/" (count sorted-datasets)
           " | ready " (:candidate-ready @state) "/" (count (:candidate-symbols @state)) ansi-reset)
    (line! ansi-dim
           "Wheel or toolbar scrolls assets. Up / Down recalls shell commands; Events scroll independently."
           ansi-reset)
    (let [output (str "\u001b[2J\u001b[3J\u001b[H"
                      (string/join "\r\n" @render-buffer) "\r\n")]
      (reset! render-buffer nil)
      (.write terminal output (fn [] (.scrollToTop terminal))))
    (render-events!)
    (render-candidate-charts!)))

; Deduplicates and sends a newly observed simulated signal to configured channels.
(defn notify-position! [position]
  (let [signal (:signal position)
        key (str (:symbol signal) "/" (:side signal) "/" (:minute signal))]
    (when (and (some? signal)
               (seq (:channels @state))
               (not (some #(= % key) (:sent @state))))
      (swap! state update :sent conj key)
      (let [direction (if (= (:side signal) "long") "LONG" "SHORT")
            prefix (if (= (:mode @state) "[fake data] full session") "[Fake data] " "")
            title (str prefix (:symbol signal) " " direction " " (:price signal))
            message (str "Stop " (:stop signal) " | Target " (:target signal)
                         " | VWAP " (.toFixed (js/Number. (:vwap signal)) 2)
                         " | Volume " (.toFixed (js/Number. (:vol-ratio signal)) 1) "x")]
        (-> (post-json "/api/notify" {:title title :message message :tags [direction]})
            (.catch (fn [error]
                      (line! ansi-red "Notification failed: " (.-message error) ansi-reset))))))))

; Visits all visible positions and requests required notifications.
(defn notify-current-signals! []
  (let [{:keys [datasets cursor config]} @state]
    (doseq [dataset datasets]
      (doseq [position (:positions (row-analysis dataset cursor config))]
        (notify-position! position)))))

; Collects the latest simulated positions for the active replay/live session.
(defn session-positions []
  (let [{:keys [datasets cursor config]} @state]
    (mapcat (fn [dataset]
              (:positions (row-analysis dataset cursor config)))
            datasets)))

; Sends an end-of-session aggregate R/trade summary when channels are configured.
(defn notify-summary! []
  (when (seq (:channels @state))
    (let [positions (session-positions)
          total-r (reduce + 0 (map :r positions))]
      (-> (post-json "/api/notify"
                     {:title "Scalp Watch session summary"
                      :message (str (count positions) " signals, total "
                                    (.toFixed (js/Number. total-r) 2)
                                    "R. Synthetic/research data; costs excluded.")
                      :tags ["checkered_flag"]})
          (.catch (fn [error]
                    (line! ansi-red "Summary failed: " (.-message error) ansi-reset)))))))

; Appends end-of-day close exits so unclosed positions appear in Events.
(defn finish-close-results! []
  (doseq [position (session-positions)]
    (when (= (:reason position) "close")
      (let [signal (:signal position)
            key (str (:symbol signal) "/" (:side signal) "/" (:minute signal) "/close")]
        (when (not (contains? (get-in @state [:event-seen :results]) key))
          (swap! state update-in [:event-seen :results] conj key)
          (event! (str (:symbol signal) " result "
                      (.toFixed (js/Number. (:price signal)) 2) " -> "
                      (.toFixed (js/Number. (:price position)) 2) " close "
                      (if (>= (:r position) 0) "+" "")
                      (.toFixed (js/Number. (:r position)) 2) "R")
                  :kind (keyword (:side signal))))))))

; Finalizes replay state, EOD events, summary and terminal rendering.
(defn finish-replay! []
  (swap! state assoc :running false :timer nil :mode "complete")
  (finish-close-results!)
  (let [positions (vec (session-positions))
        total-r (reduce + 0 (map :r positions))]
    (event! (str "EOD summary " (count positions) " trades / total "
                 (if (>= total-r 0) "+" "")
                 (.toFixed (js/Number. total-r) 2) "R")
            :kind :success))
  (event! "Replay complete; all bars processed")
  (render-board!)
  (notify-summary!))

(declare advance-replay!)

; Schedules the next accelerated demo/fake replay step.
(defn schedule-replay! []
  (let [timer (js/setTimeout advance-replay! (get-in @state [:config :speed] 35))]
    (swap! state assoc :timer timer)))

; Advances one replay cursor, emits events, refreshes the board, and schedules again.
(defn advance-replay! []
  (let [{:keys [datasets cursor running mode]} @state
        max-cursor (apply max 0 (map #(count (:bars %)) datasets))]
    (when running
      (if (< cursor max-cursor)
        (do
          (swap! state update :cursor inc)
          (track-events!)
          (when (not= mode "demo replay") (notify-current-signals!))
          (render-board!)
          (schedule-replay!))
        (finish-replay!)))))

; Cancels the active replay/live timer without destroying dashboard state.
(defn stop-timer! []
  (when-let [timer (:timer @state)]
    (js/clearTimeout timer))
  (swap! state assoc :timer nil))

; Loads deterministic synthetic data and starts notification-free demo replay.
(defn start-demo! []
  (stop-timer!)
  (swap! state assoc :sent [] :monitor {}
         :event-seen {:ranges #{} :signals #{} :results #{}})
  (event! "Generating deterministic synthetic session")
  (-> (request "/api/demo?seed=42" nil)
      (.then (fn [payload]
               (swap! state assoc :datasets (:datasets payload) :cursor 16
                      :running true :mode "demo replay")
               (event! (str "Loaded " (count (:datasets payload)) " symbols"))
               (track-events!)
               (render-board!)
               (schedule-replay!)))
      (.catch (fn [error]
                (event! (str "Demo feed failed: " (.-message error)))
                (show-error! error)))))

; Loads scenario-based fake data and starts full-session replay with fake labels.
(defn start-fake! []
  (stop-timer!)
  (swap! state assoc :sent [] :monitor {}
         :event-seen {:ranges #{} :signals #{} :results #{}})
  (event! "Generating fake scenario session")
  (-> (request "/api/fake?seed=7" nil)
      (.then (fn [payload]
               (swap! state assoc :datasets (:datasets payload) :cursor 16
                      :running true :mode "[fake data] full session")
               (event! (str "Loaded " (count (:datasets payload)) " fake scenarios"))
               (track-events!)
               (render-board!)
               (schedule-replay!)))
      (.catch (fn [error]
                (event! (str "Fake feed failed: " (.-message error)))
                (show-error! error)))))

(declare poll-live!)

; Schedules the next 30-second provider poll while monitoring remains active.
(defn schedule-live-poll! []
  (when (:running @state)
    (let [timer (js/setTimeout poll-live! 30000)]
      (swap! state assoc :timer timer))))

; Returns the active provider market timezone day and minute-of-day.
(defn market-clock []
  (let [symbols (get-in @state [:config :symbols])
        us? (some #(.endsWith (str %) ".US") symbols)
        timezone (if us? "America/New_York" "Asia/Taipei")
        parts (js/Array.from
               (.formatToParts
                (js/Intl.DateTimeFormat.
                 "en-CA"
                 #js {:timeZone timezone
                      :year "numeric" :month "2-digit" :day "2-digit"
                      :hour "2-digit" :minute "2-digit" :hourCycle "h23"})
                (js/Date.)))
        part (fn [type]
               (.-value (first (filter #(= (.-type %) type) parts))))]
    {:day (str (part "year") "-" (part "month") "-" (part "day"))
     :minute (+ (* 60 (js/parseInt (part "hour") 10))
                (js/parseInt (part "minute") 10))}))

; Sends one monitor transition and reports only channels that failed.
(defn open-paper-trade! [item]
  (let [signal (get-in item [:position :signal])]
    (post-json "/api/paper/open"
               {:day (:day (market-clock))
                :portfolio "baseline"
                :symbol (:symbol signal)
                :side (:side signal)
                :signalMinute (:minute signal)
                :entry (:price signal)
                :stop (:stop signal)
                :target (:target signal)
                :quantity 1})
    (let [risk (if (= (:side signal) "long")
                 (- (:price signal) (:orl signal))
                 (- (:orh signal) (:price signal)))
          shadow-risk (* risk 1.25)]
      (post-json "/api/paper/open"
                 {:day (:day (market-clock))
                  :portfolio "shadow"
                  :symbol (:symbol signal)
                  :side (:side signal)
                  :signalMinute (:minute signal)
                  :entry (:price signal)
                  :stop (if (= (:side signal) "long")
                          (- (:price signal) shadow-risk)
                          (+ (:price signal) shadow-risk))
                  :target (if (= (:side signal) "long")
                            (+ (:price signal) (* 2.5 shadow-risk))
                            (- (:price signal) (* 2.5 shadow-risk)))
                  :quantity 1}))))

(defn open-portfolio-trade! [portfolio position stop target]
  (let [signal (:signal position)]
    (post-json "/api/paper/open"
               {:day (:day (market-clock))
                :portfolio portfolio
                :symbol (:symbol signal)
                :side (:side signal)
                :signalMinute (:minute signal)
                :entry (:price signal)
                :stop stop
                :target target
                :quantity 1})))

(defn metadata-value [metadata kebab camel]
  (or (get metadata kebab) (get metadata camel)))

(defn shadow-gate [portfolio signal metadata]
  (let [oracle (metadata-value metadata :oracle-px :oraclePx)
        mid (metadata-value metadata :mid-px :midPx)
        captured (metadata-value metadata :captured-at :capturedAt)
        age (if captured (- (.getTime (js/Date.)) (.getTime (js/Date. captured))) nil)
        oracle-bps (when (and (number? oracle) (> oracle 0) (number? mid))
                     (* 10000 (/ (- mid oracle) oracle)))
        micro-bps (metadata-value metadata :micro-offset-bps :microOffsetBps)
        spread (metadata-value metadata :spread-bps :spreadBps)
        depth (metadata-value metadata :depth-notional :depthNotional)
        fresh? (and (number? age) (<= age 60000))
        oracle-pass? (case (:side signal)
                       "long" (and (number? oracle-bps) (<= oracle-bps 25))
                       "short" (and (number? oracle-bps) (>= oracle-bps -25))
                       false)
        book-pass? (and (number? micro-bps)
                        (number? spread) (<= spread 25)
                        (number? depth) (>= depth 10000)
                        (case (:side signal)
                          "long" (>= micro-bps 0)
                          "short" (<= micro-bps 0)
                          false))
        pass? (case portfolio
                "shadow-oracle" oracle-pass?
                "shadow-book" book-pass?
                "shadow-combined" (and oracle-pass? book-pass?)
                false)
        reason (cond
                 (or (not fresh?) (nil? oracle) (nil? mid)
                     (nil? micro-bps) (nil? spread) (nil? depth)) "missing-data"
                 pass? "pass"
                 :else "gate-rejected")]
    {:portfolio portfolio
     :decision (if pass? "pass" "exclude")
     :reason reason
     :oraclePremiumBps oracle-bps
     :microOffsetBps micro-bps
     :spreadBps spread
     :depthNotional depth
     :snapshotAgeMs age}))

(defn open-shadow-gates! [position dataset]
  (let [signal (:signal position)
        metadata (:metadata dataset)]
    (doseq [portfolio ["shadow-oracle" "shadow-book" "shadow-combined"]]
      (let [gate (shadow-gate portfolio signal metadata)]
        (post-json "/api/gates"
                   {:day (:day (market-clock))
                    :symbol (:symbol signal)
                    :side (:side signal)
                    :signalMinute (:minute signal)
                    :portfolio portfolio
                    :decision (:decision gate)
                    :reason (:reason gate)
                    :oraclePremiumBps (:oraclePremiumBps gate)
                    :microOffsetBps (:microOffsetBps gate)
                    :spreadBps (:spreadBps gate)
                    :depthNotional (:depthNotional gate)
                    :snapshotAgeMs (:snapshotAgeMs gate)})
        (when (= (:decision gate) "pass")
          (open-portfolio-trade! portfolio position (:stop signal) (:target signal)))))))

(defn deliver-monitor-notification [item]
  (-> (post-json "/api/notify" (:payload item))
      (.then (fn [result]
               {:key (:key item)
                :failed (vec (map :channel (filter #(not (:ok %)) (:results result))))}))
      (.catch (fn [_]
                {:key (:key item) :failed (:channels item)}))))

; Applies per-channel delivery results back into the persistent monitor state.
(defn acknowledge! [tick]
  (if (and (seq (:channels @state)) (seq (:notifications tick)))
    (-> (js/Promise.all (clj->js (vec (map deliver-monitor-notification
                                          (:notifications tick)))))
        (.then (fn [deliveries]
                 (let [results (js->clj deliveries :keywordize-keys true)]
                   (doseq [result results]
                     (when (seq (:failed result))
                       (event! (str "Notification failed: " (:key result) " -> "
                                    (string/join ", " (:failed result))))))
                   (post-json "/api/monitor/ack"
                              {:state (:state tick) :results results}))))
        (.then (fn [payload]
                 (swap! state assoc :monitor (:state payload)))))
    (swap! state assoc :monitor (:state tick))))

; Runs Worker monitor transition logic for closed bars and records new signals.
(defn process-monitor-tick! [payload]
  (let [clock (market-clock)
        candidate-ready (= (:candidate-ready @state) (count (:candidate-symbols @state)))
        or-ready (= (:or-refresh-day @state) (:day clock))
        session-active? (and (>= (:minute clock) 570) (< (:minute clock) 960))]
    (cond
      (not candidate-ready)
      (event-once! (str "not-ready/" (:day clock) "/" (:candidate-ready @state))
                   (str "NOT READY: " (:candidate-ready @state) "/"
                        (count (:candidate-symbols @state)) " candidates have today's bars")
                   :kind :error)
      (and (>= (:minute clock) 584) (not or-ready))
      (event-once! (str "or-refresh/" (:day clock))
                   "Synchronizing complete opening ranges across all candidates"
                   :kind :dim)
      (not session-active?)
      (if (< (:minute clock) 570)
        (event-once! (str "pre-open/" (:day clock))
                     "Pre-open: candidates ready; OR starts at 09:30 ET"
                     :kind :dim)
        (event-once! (str "market-closed/" (:day clock))
                     "Market closed; paper trading disabled until next NY session"
                     :kind :dim))
      :else
      (-> (post-json "/api/monitor/tick"
                     {:state (:monitor @state)
                      :day (:day clock)
                      :nowMinute (:minute clock)
                      :datasets (vec (filter #(seq (:bars %)) (:datasets payload)))
                      :channels (:channels @state)
                      :options (strategy-options (:config @state))})
          (.then (fn [result]
                   (acknowledge! result)
                   (doseq [item (:notifications result)]
                     (event! (get-in item [:payload :title])
                             :kind (keyword (get-in item [:position :signal :side]))))
                   (doseq [analysis (:analyses result)]
                     (let [dataset (first (filter #(= (:symbol %) (:symbol analysis))
                                                  (:datasets payload)))]
                       (doseq [position (:positions analysis)]
                         (when (:signal position)
                           (open-paper-trade! {:position position})
                           (open-shadow-gates! position dataset)))))
                   (track-events!)))
          (.catch (fn [error]
                    (event! (str "Monitor tick failed: " (.-message error)))
                    (show-error! error)))))))

; Fetches live/provider data, updates state, runs monitor logic and reschedules.
(defn report-paper-results! [payload]
  (let [paper (:paper payload)
        clock (market-clock)
        day (get (first (:datasets payload)) :day (:day clock))
        session-complete? (or (not= day (:day clock)) (>= (:minute clock) 965))
        started-at (:started-at @state)]
    (doseq [trade (:closed paper)]
      (let [key (str "paper/" (:id trade))
            updated-at (.getTime (js/Date. (:updated_at trade)))]
        (when (and (>= updated-at started-at)
                   (not (contains? (get-in @state [:event-seen :paper]) key)))
          (swap! state update-in [:event-seen :paper] conj key)
          (event! (str "PAPER " (:portfolio trade) " " (:symbol trade) " " (:side trade)
                       " " (.toFixed (js/Number. (:entry trade)) 2)
                       " -> " (.toFixed (js/Number. (:exit_price trade)) 2)
                       " " (:reason trade) " "
                       (if (>= (:r trade) 0) "+" "")
                       (.toFixed (js/Number. (:r trade)) 2) "R")
                  :kind (if (>= (:r trade) 0) :success :error)))))
    (doseq [[portfolio summary] (:summaries paper)]
      (when (and session-complete? (= (:open_trades summary) 0))
        (event-once! (str "paper-summary/" day "/" portfolio)
                     (str "PAPER EOD " (if (keyword? portfolio) (name portfolio) portfolio) " " day ": "
                          (:trades summary) " trades, 0 open, total "
                          (if (>= (:total_r summary) 0) "+" "")
                          (.toFixed (js/Number. (:total_r summary)) 2) "R")
                     :kind :success)))))

(defn refresh-live-candidates! []
  (let [day (:day (market-clock))]
    (when (and (= (get-in @state [:config :provider]) "hyperliquid")
               (or (not= (:candidate-day @state) day)
                   (< (:candidate-ready @state) (count (:candidate-symbols @state)))))
      (-> (request "/api/candidates/live" nil)
          (.then (fn [payload]
                   (let [symbols (vec (:symbols payload))
                         datasets (:datasets payload)]
                     (swap! state assoc
                            :candidate-day (:snapshot-day payload)
                            :candidate-symbols symbols
                            :candidate-ready (get payload :ready (count datasets))
                            :live-index 0
                            :asset-offset 0
                            :datasets datasets
                            :cursor (apply max 0 (map #(count (:bars %)) datasets)))
                     (when (:refreshed payload)
                       (event! (str "Candidate universe snapshot " (:snapshot-day payload)
                                    " refreshed: " (count symbols) " symbols"))))))
          (.catch (fn [error]
                    (event! (str "Candidate renewal failed: " (.-message error)) :kind :error)))))))

(defn poll-live! []
  (refresh-live-candidates!)
  (let [config (:config @state)
        provider (:provider config)
        all-symbols (if (seq (:candidate-symbols @state))
                      (:candidate-symbols @state)
                      (:symbols config))
        live-index (:live-index @state)
        batch-size 8
        batch (vec (take batch-size (drop live-index (cycle all-symbols))))
        clock (market-clock)
        ready? (= (:candidate-ready @state) (count all-symbols))
        session-active? (and (>= (:minute clock) 570) (< (:minute clock) 960))
        all-or-refresh? (and (>= (:minute clock) 584)
                             (< (:minute clock) 960)
                             (not= (:or-refresh-day @state) (:day clock)))
        request-symbols (if all-or-refresh? all-symbols batch)
        session-status (cond
                         (not ready?) "NOT READY"
                         (< (:minute clock) 570) "pre-open"
                         session-active? "market open"
                         :else "market closed")]
    (-> (post-json "/api/market" {:provider provider
                                  :symbols request-symbols
                                  :orRefresh all-or-refresh?})
        (.then (fn [payload]
                 (let [datasets (:datasets payload)
                       next-index (if (seq all-symbols)
                                    (mod (+ live-index batch-size) (count all-symbols))
                                    0)]
                   (swap! state
                          (fn [current]
                            (let [combined (merge-datasets (:datasets current) datasets)]
                              (assoc current
                                     :datasets combined
                                     :or-refresh-day (if all-or-refresh?
                                                       (:day clock)
                                                       (:or-refresh-day current))
                                     :cursor (apply max 0 (map #(count (:bars %)) combined))
                                     :running true
                                     :live-index next-index
                                     :mode (str session-status " / " provider " / batch "
                                                (if (seq all-symbols)
                                                  (str (inc live-index) "-"
                                                       (+ live-index (count batch)) "/"
                                                       (count all-symbols))
                                                  "0")
                                                " / paper-only")))))
                   (when session-active?
                     (event! (str provider (if all-or-refresh? " refreshed OR for " " updated ")
                                  (count datasets) " of "
                                  (count all-symbols) " candidates")))
                   (doseq [failure (:failed-symbols payload)]
                     (event! (str "Fetch failed: " (:symbol failure) " " (:error failure)) :kind :error))
                   (report-paper-results! payload)
                   (process-monitor-tick! payload)
                   (render-board!)
                   (schedule-live-poll!))))
        (.catch (fn [error]
                  (js/console.error "live-poll-error" error)
                  (event-once! (str "fetch-failed/" (:day clock) "/" (.-message error))
                               (str provider " fetch failed: " (.-message error)))
                  (show-error! error)
                  (schedule-live-poll!))))))

; Starts demo/fake replay or live provider polling according to configuration.
(defn start-live! []
  (stop-timer!)
  (let [provider (get-in @state [:config :provider])]
    (cond
      (= provider "demo") (start-demo!)
      (= provider "fake") (start-fake!)
      (= provider "hyperliquid")
      (-> (request "/api/candidates/live" nil)
          (.then (fn [payload]
                   (let [symbols (vec (:symbols payload))
                         placeholders (mapv (fn [symbol] {:symbol symbol :bars []}) symbols)
                         datasets (merge-datasets placeholders (:datasets payload))]
                     (swap! state assoc
                            :candidate-symbols symbols
                            :candidate-day (:snapshot-day payload)
                            :candidate-ready (get payload :ready (count datasets))
                            :live-index 0
                            :datasets datasets
                            :asset-offset 0
                            :cursor (apply max 0 (map #(count (:bars %)) datasets))
                            :running true
                            :sent []
                            :monitor {}
                            :event-seen {:ranges #{} :signals #{} :results #{} :paper #{}})
                     (event! (str "Live candidate universe: " (count symbols)
                                  " symbols; " (count (filter #(seq (:bars %)) datasets))
                                  " restored from cache"))
                     (render-board!)
                     (poll-live!))))
          (.catch show-error!))
      :else
      (do
        (write! (str ansi-yellow "Polling " provider " every 30 seconds..." ansi-reset "\r\n"))
        (swap! state assoc :running true :sent [] :monitor {})
        (poll-live!)))))

; Stops timers, marks the dashboard paused, records an event and repaint state.
(defn pause! []
  (stop-timer!)
  (swap! state assoc :running false :mode "paused")
  (event! "Monitor paused")
  (when (seq (:datasets @state)) (render-board!)))

; Queries public provider/channel capabilities without exposing secrets.
(defn check! []
  (-> (request "/api/config" nil)
      (.then (fn [payload]
               (line!)
               (line! ansi-green "Worker OK" ansi-reset
                      "  runtime providers: " (string/join ", " (:providers payload)))
               (line! "Configured notifications: "
                      (if (seq (:notify-channels payload))
                        (string/join ", " (:notify-channels payload))
                        "none (secrets stay in .dev.vars)"))
               (line! "Yahoo is delayed; Futu OpenD credentials remain in the authenticated bridge.")
               (line! "Email upstream: "
                      (if (get-in payload [:email :available]) "configured" "not configured"))
               (event! "Configuration check complete")))
      (.catch show-error!)))

; Runs the selected Yahoo/Hyperliquid/fake backtest and renders source/cache statistics.
(defn backtest! []
  (let [config (:config @state)
        source (case (:provider config)
                 "yahoo" "yahoo"
                 "hyperliquid" "hyperliquid"
                 "fake")
        days (if (= source "fake") 20 29)]
    (line!)
    (line! ansi-dim
           (case source
             "yahoo" "Downloading recent Yahoo 1-minute history..."
             "hyperliquid" "Downloading xyz market 1-minute candles and liquidity snapshot..."
             "Running 20 independent fake sessions per symbol...")
           ansi-reset)
    (-> (post-json "/api/backtest" {:days days
                                    :source source
                                    :symbols (:symbols config)
                                    :options (strategy-options config)})
        (.then (fn [result]
                 (line!)
                 (line! ansi-bold (str "BACKTEST / " (.toUpperCase source)) ansi-reset)
                 (line! "Source     " (:source result))
                 (line! "Cache      "
                        (if (get-in result [:cache :database])
                          (str (get-in result [:cache :database])
                               (if (get-in result [:cache :refreshed]) " / refreshed" " / reused"))
                          "none"))
                 (line! "Sessions   " (:days result))
                 (line! "Signals    " (:signals result))
                 (line! "Win rate   " (.toFixed (js/Number. (:win-rate result)) 1) "%")
                 (line! "Total R    " (.toFixed (js/Number. (:total-r result)) 2))
                 (line! "Average R  " (.toFixed (js/Number. (:average-r result)) 2))
                 (when-let [shadow (:shadow result)]
                   (line! ansi-bold "SHADOW RESEARCH" ansi-reset)
                   (when-let [parity (:parity shadow)]
                     (line! "Parity     " (if (:ok parity) "PASS" "MISMATCH")
                            " / " (:checked parity) " trades"))
                   (doseq [item (:costs shadow)]
                     (line! "Cost " (.toFixed (js/Number. (:costBps item)) 0) "bp"
                            "  avg R " (.toFixed (js/Number. (get-in item [:summary :averageR])) 3)))
                   (doseq [[name run] (:referenceOrb shadow)]
                     (line! "Reference  " (if (keyword? name) (name) name)
                            " / " (get-in run [:summary :trades]) " trades"
                            " / avg R " (.toFixed (js/Number. (get-in run [:summary :averageR])) 3)))
                   (when-let [statistics (:baseline (:statistics shadow))]
                     (line! "Risk       " "MDD "
                            (.toFixed (js/Number. (:maximumDrawdownR statistics)) 2) "R"
                            " / longest loss " (:longestLossRun statistics))))
                 (line! ansi-dim
                        "Baseline excludes fees, funding, slippage, liquidation and position sizing; shadow only adds research."
                        ansi-reset)
                 (with-prompt!)))
        (.catch show-error!))))

; Sends a synthetic notification connectivity test to configured server channels.
(defn notify-test! []
  (-> (post-json "/api/notify" {:title "Scalp Watch test"
                                 :message "Synthetic connectivity test. No market signal was sent."
                                 :tags ["white_check_mark"]})
      (.then (fn [result]
               (doseq [item (:results result)]
                 (line! (if (:ok item) ansi-green ansi-red)
                        (:channel item) " "
                        (if (:ok item) "OK" (:error item))
                        ansi-reset))
               (with-prompt!)))
      (.catch show-error!)))

(def wizard-fields
  [{:id :symbols :prompt "Symbols, comma separated (NVDA.US, TSLA.US, AAPL.US)"}
   {:id :open-mins :prompt "Opening range minutes (1-60)"}
   {:id :vol-factor :prompt "Volume factor (0.1-20)"}
   {:id :stop-mode :prompt "Stop mode (range|mid)"}
   {:id :stop-r :prompt "Stop multiplier (0.1-20)"}
   {:id :target-r :prompt "Target R (0.1-20)"}
   {:id :max-signal-age :prompt "Maximum signal age in minutes (0-1440)"}
   {:id :every-bar :prompt "Every matching bar? (true|false)"}
   {:id :provider :prompt "Provider (yahoo|hyperliquid|futu|fake|demo)"}])

; Returns the current configuration wizard field, if any.
(defn current-wizard! []
  (get wizard-fields (get (:wizard @state) :index 0)))

; Prompts for the current field or saves configuration at wizard completion.
(defn ask-wizard! []
  (if-let [field (current-wizard!)]
    (write! (str ansi-yellow (:prompt field) ansi-reset " ["
                 (get-in @state (into [:config] (config-path (:id field)))) "]: "))
    (do
      (save-config!)
      (swap! state assoc :wizard nil)
      (line! ansi-green "Configuration saved locally. Notification credentials remain server-side." ansi-reset)
      (with-prompt!))))

; Resets and starts the interactive non-secret settings wizard.
(defn start-wizard! []
  (swap! state assoc :wizard {:index 0})
  (line!)
  (line! ansi-bold "CONFIGURATION WIZARD" ansi-reset)
  (line! ansi-dim "Press Enter to keep the current value." ansi-reset)
  (ask-wizard!))

; Parses and type-converts one wizard answer while preserving blank defaults.
(defn parse-wizard-value [id raw]
  (let [trimmed (string/trim raw)]
    (if (= trimmed "")
      (get-in @state (into [:config] (config-path id)))
      (case id
        :symbols (vec (filter #(not= % "") (map string/trim (string/split trimmed #","))))
        :open-mins (js/parseInt trimmed 10)
        :vol-factor (js/parseFloat trimmed)
        :stop-mode (string/lower-case trimmed)
        :stop-r (js/parseFloat trimmed)
        :target-r (js/parseFloat trimmed)
        :max-signal-age (js/parseInt trimmed 10)
        :every-bar (= (string/lower-case trimmed) "true")
        :provider (string/lower-case trimmed)
        trimmed))))

; Validates one field through the backtest API before advancing and saving it.
(defn wizard-input! [raw]
  (let [field (current-wizard!)
        value (parse-wizard-value (:id field) raw)
        config (assoc-in (:config @state) (config-path (:id field)) value)
        validation (post-json "/api/backtest"
                              {:days 1
                               :symbols ["NVDA.US"]
                               :options (strategy-options config)})]
    (-> validation
        (.then (fn [_]
                 (swap! state assoc
                        :config config
                        :wizard {:index (inc (get-in @state [:wizard :index] 0))})
                 (ask-wizard!)))
        (.catch (fn [error]
                  (line! ansi-red (.-message error) ansi-reset)
                  (ask-wizard!))))))

; Dispatches explicit dashboard commands such as demo, fake, run, config and backtest.
(def shadow-module-keys
  ["parity" "costs" "reference-orb" "statistics" "early-close" "optimization"
   "paper-findings" "fixed-index-microstructure" "dynamic-exits"
   "entry-confirmation" "index-regime-exits"])

(defn report-shadow-config! []
  (line!)
  (line! ansi-bold "SHADOW RESEARCH MODULES" ansi-reset)
  (doseq [module-name shadow-module-keys]
    (line! (fixed module-name 16)
           (if (get-in @state [:config :shadowResearch (keyword module-name)] false)
             (str ansi-green "ON" ansi-reset)
             (str ansi-dim "OFF" ansi-reset))))
  (with-prompt!))

(defn set-shadow-config! [module-name enabled]
  (swap! state assoc-in [:config :shadowResearch (keyword module-name)] enabled)
  (save-config!))

(defn shadow-command! [raw]
  (let [parts (vec (string/split (string/trim raw) #"\s+"))]
    (cond
      (= (count parts) 1) (report-shadow-config!)
      (and (= (count parts) 2) (contains? #{"on" "off"} (get parts 1)))
      (do
        (doseq [module-name shadow-module-keys]
          (set-shadow-config! module-name (= (get parts 1) "on")))
        (report-shadow-config!))
      (and (= (count parts) 3)
           (contains? (set shadow-module-keys) (get parts 1))
           (contains? #{"on" "off"} (get parts 2)))
      (do
        (set-shadow-config! (get parts 1) (= (get parts 2) "on"))
        (report-shadow-config!))
      :else
      (do
        (line! ansi-red "Usage: shadow [list|on|off|MODULE on|MODULE off]" ansi-reset)
        (with-prompt!)))))

(defn command! [raw]
  (let [trimmed (string/trim raw)
        command (first (string/split trimmed #"\s+"))]
    (cond
      (= command "") (with-prompt!)
      (= command "help")
      (do
        (line!)
        (line! "demo | fake | run | pause | check | config | shadow | backtest | notify-test | clear | help")
        (line! ansi-dim
               "No credentials enter this terminal. Put notification secrets in .dev.vars."
               ansi-reset)
        (with-prompt!))
      (= command "demo") (start-demo!)
      (= command "fake") (start-fake!)
      (= command "run") (start-live!)
      (= command "pause") (pause!)
      (= command "stop") (pause!)
      (= command "check") (check!)
      (= command "shadow") (shadow-command! trimmed)
      (= command "config") (start-wizard!)
      (= command "backtest") (backtest!)
      (= command "notify-test") (notify-test!)
      (= command "clear") (do (.clear terminal) (with-prompt!))
      :else (do
              (line! ansi-red "Unknown command: " command ansi-reset)
              (with-prompt!)))))

; Submits current terminal input to either wizard or command handling.
(defn submit-input! []
  (let [raw (:input @state)
        wizard? (:wizard @state)]
    (swap! state assoc :input "" :history-index -1 :history-draft "")
    (write! "\r\n")
    (when-not wizard?
      (swap! state update :command-history
             #(history/record-command % raw history/command-limit))
      (save-ui-history!))
    (if wizard?
      (wizard-input! raw)
      (command! raw))))

; Handles Enter, backspace and printable input with a bounded sanitized buffer.
(defn scroll-assets! [amount]
  (swap! state update :asset-offset
         (fn [offset]
           (max 0 (min (max 0 (- (count (:datasets @state)) 8))
                       (+ offset amount)))))
  (render-board!))

(defn scroll-events! [amount]
  (let [element (js/document.getElementById "events-log")]
    (set! (.-scrollTop element) (+ (.-scrollTop element) (* amount 24)))))

(defn replace-terminal-input! []
  (write! (str "\r\u001b[2K" ansi-cyan "scalp-watch> " ansi-reset (:input @state))))

(defn recall-command! [direction]
  (when (and (nil? (:wizard @state))
             (seq (:command-history @state))
             (not (and (= direction "newer") (= (:history-index @state) -1))))
    (when (= (:history-index @state) -1)
      (swap! state assoc :history-draft (:input @state)))
    (let [{:keys [command index]}
          (history/recall-command (:command-history @state)
                                  (:history-index @state)
                                  direction)]
      (swap! state assoc
             :history-index index
             :input (if (= index -1) (:history-draft @state) command))
      (replace-terminal-input!))))

(defn terminal-data! [data]
  (cond
    (= data "\u001b[A") (recall-command! "older")
    (= data "\u001b[B") (recall-command! "newer")
    (= data "\u001b[5~") (scroll-events! -10)
    (= data "\u001b[6~") (scroll-events! 10)
    (= data "\r") (submit-input!)
    (= data "\u007f")
    (when (seq (:input @state))
      (swap! state update :input #(subs % 0 (dec (count %))))
      (write! "\b \b"))
    (and (not (re-find #"[\x00-\x1F\x7F]" data))
         (< (count (:input @state)) 400))
    (do
      (swap! state update :input str data)
      (write! data))))

; Creates xterm, wires resize/buttons, loads config and auto-starts the demo dashboard.
(defn install-ui! []
  (.open terminal (js/document.getElementById "terminal"))
  (.loadAddon terminal fit-addon)
  (.fit fit-addon)
  (.registerLinkProvider
   terminal
   (js-obj "provideLinks"
        (fn [buffer-line-number callback]
          (let [buffer (.-buffer terminal)
                active (.-active buffer)
                line (.getLine active (dec buffer-line-number))
                text (if line (.translateToString line true) "")
                links
                (vec
                 (keep
                  (fn [dataset]
                    (let [symbol (:symbol dataset)
                          index (.indexOf text symbol)]
                      (when (>= index 0)
                        (js-obj
                         "text" symbol
                         "range" (js-obj
                                  "start" (js-obj "x" (inc index) "y" buffer-line-number)
                                  "end" (js-obj "x" (+ 1 index (count symbol))
                                                "y" buffer-line-number))
                         "decorations" (js-obj "pointerCursor" true "underline" true)
                         "activate" (fn [_ _] (open-chart! symbol))))))
                  (filter #(seq (:bars %)) (:datasets @state))))]
            (callback (if (seq links) (clj->js links) js/undefined))))))
  (.onData terminal terminal-data!)
  (js/window.addEventListener "resize" (fn [_] (.fit fit-addon)))
  (.addEventListener (js/document.getElementById "terminal") "wheel"
                     (fn [event]
                       (.preventDefault event)
                       (scroll-assets! (if (> (.-deltaY event) 0) 1 -1))))
  (let [sort-control (js/document.getElementById "asset-sort")
        chart-control (js/document.getElementById "chart-symbol-select")]
    (.addEventListener sort-control "change"
                       (fn [_]
                         (swap! state assoc :sort-key (keyword (.-value sort-control)) :asset-offset 0)
                         (when (seq (:datasets @state)) (render-board!))))
    (.addEventListener chart-control "change"
                       (fn [_]
                         (let [symbol (.-value chart-control)]
                           (if (= symbol "")
                             (close-chart!)
                             (open-chart! symbol))))))
  (doseq [[id handler]
          [["assets-up" #(scroll-assets! -1)]
           ["assets-down" #(scroll-assets! 1)]
           ["events-up" #(scroll-events! -10)]
           ["events-down" #(scroll-events! 10)]]]
    (.addEventListener (js/document.getElementById id) "click" handler))
  (doseq [button (js/Array.from (js/document.querySelectorAll "[data-command]"))]
    (.addEventListener button "click"
                       (fn [_]
                         (swap! state assoc :input "")
                         (command! (.. button -dataset -command)))))
  (load-config!)
  (-> (request "/api/config" nil)
      (.then (fn [payload]
               (swap! state assoc :channels (:notify-channels payload))
               (set! (.-textContent (js/document.getElementById "connection")) "workerd online")
               (start-live!)))
      (.catch (fn [_]
                (let [element (js/document.getElementById "connection")]
                  (set! (.-textContent element) "worker offline")
                  (.add (.-classList element) "offline"))))))

(install-ui!)

(.addEventListener (js/document.getElementById "chart-close")
                   "click"
                   (fn [_] (close-chart!)))
