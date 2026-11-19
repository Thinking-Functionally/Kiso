(ns scalp-watch.data)

;; Canonical market-data domain used by Kiso strategy/UI code.
;; Exchange adapters may map provider-specific symbols and fields, but callers
;; should only see this stable shape. Live I/O remains in the Node adapter because
;; it needs curl/HTTPS, SQLite, credentials and provider rate-limit handling.
(def provider-catalog
  {:yahoo {:kind "history" :timezone "America/New_York" :market-open 570 :market-close 960 :auth false}
   :hyperliquid {:kind "perpetual" :timezone "America/New_York" :market-open 570 :market-close 960
                  :pre-minutes 30 :post-minutes 30 :auth false}
   :futu {:kind "broker" :timezone "Asia/Taipei" :market-open 540 :market-close 810 :auth true}
   :ib {:kind "broker" :timezone "America/New_York" :market-open 570 :market-close 960 :auth true}})

; Validates numeric provider fields and rejects NaN-like values before canonicalization.
(defn finite-number? [value]
  (and (number? value) (= value value)))

; Identifies canonical US symbols that require a New York market session.
(defn us-symbol? [symbol]
  (.endsWith (str symbol) ".US"))

; Normalizes Taiwan and US user input into `.TW`/`.TWO`/`.US` canonical symbols.
(defn normalize-symbol [value]
  (let [raw (.toUpperCase (.trim (str value)))]
    (cond
      (re-matches #"\d{4,6}" raw) (str raw ".TW")
      (re-matches #"\d{4,6}\.(TW|TWO)" raw) raw
      (re-matches #"[A-Z][A-Z0-9.-]{0,11}\.US" raw) raw
      (re-matches #"[A-Z][A-Z0-9.-]{0,11}" raw) (str raw ".US")
      :else "")))

; Maps a canonical symbol to a provider-native identifier such as `US.AAPL` or `xyz:AAPL`.
(defn provider-symbol [provider symbol]
  (case provider
    :hyperliquid (str "xyz:" (subs (normalize-symbol symbol) 0 (- (count (normalize-symbol symbol)) 3)))
    :futu (if (us-symbol? symbol)
            (str "US." (subs symbol 0 (- (count symbol) 3)))
            (str "TW." (first (.split symbol "\\."))))
    :yahoo (if (us-symbol? symbol) (subs symbol 0 (- (count symbol) 3)) symbol)
    symbol))

; Returns the provider-independent timezone and market-open/close minutes for a symbol.
(defn session [symbol]
  {:timezone (if (us-symbol? symbol) "America/New_York" "Asia/Taipei")
   :market-open (if (us-symbol? symbol) 570 540)
   :market-close (if (us-symbol? symbol) 960 810)})

; Converts a venue row into the stable OHLCV plus optional liquidity-field contract.
(defn canonical-bar [bar]
  {:time (:time bar)
   :minute (:minute bar)
   :open (:open bar)
   :high (:high bar)
   :low (:low bar)
   :close (:close bar)
   :volume (:volume bar)
   :trade-count (get bar :trade-count)
   :notional (get bar :notional)
   :spread (get bar :spread)
   :depth-qty (get bar :depth-qty)})

; Groups canonical bars with provider, display symbol, provider symbol and session metadata.
(defn canonical-dataset [input]
  {:provider (:provider input)
   :symbol (normalize-symbol (:symbol input))
   :provider-symbol (or (:provider-symbol input)
                        (provider-symbol (keyword (:provider input)) (:symbol input)))
   :day (:day input)
   :bars (vec (map canonical-bar (:bars input)))
   :metadata (get input :metadata {})})

; Selects point-in-time mark, funding, open-interest and book fields for storage.
(defn canonical-snapshot [input]
  (select-keys input
               [:symbol :source :captured-at :mark-px :oracle-px :mid-px
                :funding :open-interest :day-notional-volume :spread
                :spread-bps :depth-qty :depth-notional :book]))

; JSON boundary wrapper for browser/host symbol normalization.
(defn normalize-symbol-json [text]
  (host/json-stringify {:symbol (normalize-symbol text)}))

; JSON boundary wrapper that returns symbol, provider identifier and market session.
(defn provider-symbol-json [text]
  (let [input (host/json-parse text)]
    (host/json-stringify
     {:symbol (normalize-symbol (:symbol input))
      :provider-symbol (provider-symbol (keyword (:provider input)) (:symbol input))
      :session (session (:symbol input))})))
