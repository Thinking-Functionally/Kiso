(ns figgie.research.book
  (:require [figgie.research.stats :as stats :refer [MINUTE each]]))

(def HORIZONS
  (js/Array. (js/Array. "5m" 5) (js/Array. "10m" 10) (js/Array. "15m" 15) (js/Array. "30m" 30)
             (js/Array. "1h" 60) (js/Array. "4h" 240) (js/Array. "24h" 1440) (js/Array. "7d" 10080)))

(def BOOK_FEATURES
  (js/Array. "imbalance1" "imbalance5" "imbalance20" "micropriceBps"
             "spreadBps" "logDepthBTC" "orderCountImbalance20" "visibleWidthBps"))

(defn- fail [message] (throw (js/Error. message)))

(defn- level
  "Validated {px sz n} for one price level; previous is the level above it, or nil."
  [x i previous bid-side?]
  (let [px (js/Number (.-px x))
        sz (js/Number (.-sz x))]
    (when (or (not (> px 0)) (not (> sz 0)) (not (js/Number.isFinite px))
              (not (js/Number.isFinite sz)) (not (js/Number.isInteger (.-n x))) (<= (.-n x) 0))
      (fail "Invalid price, size, or order count"))
    (when (and (> i 0)
               (if bid-side?
                 (<= (js/Number (.-px previous)) px)
                 (>= (js/Number (.-px previous)) px)))
      (fail "Book levels must be strictly price sorted"))
    (js-obj "px" px "sz" sz "n" (.-n x))))

(defn- side [levels bid-side?]
  (let [out (js/Array.)]
    (each (.-length levels)
          (fn [i]
            (.push out (level (aget levels i) i (when (> i 0) (aget levels (dec i))) bid-side?))))
    out))

(defn- total
  "Sum of field k over the first n levels, in book order."
  [levels n k]
  (loop [i 0 s 0]
    (if (< i n)
      (recur (inc i) (+ s (aget (aget levels i) k)))
      s)))

(defn- imbalance [b a n]
  (let [bid (total b n "sz")
        ask (total a n "sz")]
    (/ (- bid ask) (+ bid ask))))

(defn book-point
  "Eight order-book features at one exchange timestamp. row is {raw {channel data}}."
  [row]
  (let [raw (.-raw row)
        d (when raw (.-data raw))]
    (when (or (nil? raw) (not= (.-channel raw) "l2Book") (nil? d) (not= (.-coin d) "BTC")
              (not (js/Number.isSafeInteger (.-time d))) (not (js/Array.isArray (.-levels d)))
              (not= (.-length (.-levels d)) 2)
              (.some (.-levels d) (fn [s] (not= (.-length s) 20))))
      (fail "Expected BTC l2Book, integer exchange time, and two 20-level sides"))
    (let [b (side (aget (.-levels d) 0) true)
          a (side (aget (.-levels d) 1) false)
          b0 (aget b 0)
          a0 (aget a 0)
          mid (/ (+ (.-px b0) (.-px a0)) 2)]
      (when (>= (.-px b0) (.-px a0))
        (fail "Locked or crossed book"))
      (let [bid-size (total b 20 "sz")
            ask-size (total a 20 "sz")
            bid-n (total b 20 "n")
            ask-n (total a 20 "n")
            micro (/ (+ (* (.-px a0) (.-sz b0)) (* (.-px b0) (.-sz a0)))
                     (+ (.-sz b0) (.-sz a0)))
            width (- (.-px (aget a 19)) (.-px (aget b 19)))]
        (js-obj
         "t" (.-time d)
         "mid" mid
         "book" (js/Array.
                 (imbalance b a 1)
                 (imbalance b a 5)
                 (imbalance b a 20)
                 (* (- (/ micro mid) 1) 1e4)
                 (* (/ (- (.-px a0) (.-px b0)) mid) 1e4)
                 (js/Math.log1p (+ bid-size ask-size))
                 (/ (- bid-n ask-n) (+ bid-n ask-n))
                 (* (/ width mid) 1e4)))))))

(defn close-minutes
  "Moves each sample to the close of its exchange-time minute and drops the trailing incomplete minute.
  Idempotent: the original timestamp is kept in observedAt."
  [data]
  (let [end (js/Date.parse (.-end (.-dataset data)))
        src (.-points data)
        points (js/Array.)]
    (each (.-length src)
          (fn [i]
            (let [p (aget src i)
                  observed (if (nil? (.-observedAt p)) (.-t p) (.-observedAt p))
                  q (js/Object.assign (js-obj) p)
                  closed (* (inc (js/Math.floor (/ observed MINUTE))) MINUTE)]
              (aset q "observedAt" observed)
              (aset q "t" closed)
              (when (<= closed end)
                (.push points q)))))
    (when (= 0 (.-length points))
      (fail "No completed minute samples"))
    (let [max-gap (loop [i 1 gap 0]
                    (if (< i (.-length points))
                      (recur (inc i) (js/Math.max gap (- (.-t (aget points i)) (.-t (aget points (dec i))))))
                      gap))]
      (js/Object.assign
       (js-obj) data
       (js-obj "points" points
               "dataset" (js/Object.assign
                          (js-obj) (.-dataset data)
                          (js-obj "minuteRows" (.-length points)
                                  "sampleMaxGapMs" max-gap
                                  "sampling" "Last snapshot in each completed exchange-time UTC minute; decision at minute close; trailing incomplete minute excluded")))))))

(def TIME_PATTERN (js/RegExp. "\"time\"\\s*:\\s*(\\d{13})(?=\\s*[,}])"))

(defn- bump [o k] (aset o k (inc (aget o k))))

(defn- finish-minute [st]
  (let [pending (.-pending st)]
    (when pending
      (let [p (if (.-point pending)
                (.-point pending)
                (do (bump st "auditedBooks")
                    (book-point (js/JSON.parse (.-line pending)))))
            points (.-points st)]
        (when (> (.-length points) 0)
          (aset st "sampleMaxGapMs"
                (js/Math.max (.-sampleMaxGapMs st) (- (.-t p) (.-t (aget points (dec (.-length points))))))))
        (.push points p)
        (aset st "pending" nil)))))

(defn- accept-time
  "Updates ordering statistics for exchange time t; false when the record must be dropped."
  [st t]
  (let [previous (.-previousTime st)]
    (cond
      (and (not (nil? previous)) (< t previous))
      (do (bump st "lateSnapshots")
          (bump st "fileLate")
          (aset st "maxLateMs" (js/Math.max (.-maxLateMs st) (- previous t)))
          false)
      :else
      (do (when (nil? (.-firstTime st)) (aset st "firstTime" t))
          (aset st "lastTime" t)
          (when (not (nil? previous))
            (aset st "maxGapMs" (js/Math.max (.-maxGapMs st) (- t previous))))
          (if (= t previous)
            (do (bump st "duplicates") false)
            (do (aset st "previousTime" t) true))))))

(defn- consume [st audit-all line]
  (when (not= "" (.trim line))
    (bump st "rows")
    (bump st "snapshots")
    (let [m (.exec TIME_PATTERN line)]
      (when (nil? m)
        (fail (str (.-fileName st) ":" (.-rows st) ": missing exchange timestamp")))
      (let [t (js/Number (aget m 1))
            point (when audit-all (book-point (js/JSON.parse line)))]
        (when point (bump st "auditedBooks"))
        (when (accept-time st t)
          (let [pending (.-pending st)]
            (when (and pending (not= (js/Math.floor (/ (.-t pending) MINUTE)) (js/Math.floor (/ t MINUTE))))
              (finish-minute st)))
          (aset st "pending" (js-obj "t" t "line" line "point" point)))))))

(defn make-scanner
  "Stateful scanner over exchange-time ordered JSONL lines. The Node shell streams
  files and hashes; this keeps minute-end snapshots and the dataset audit counters."
  [audit-all]
  (let [st (js-obj "points" (js/Array.) "snapshots" 0 "auditedBooks" 0 "duplicates" 0
                   "lateSnapshots" 0 "maxLateMs" 0 "previousTime" nil "pending" nil
                   "firstTime" nil "lastTime" nil "maxGapMs" 0 "sampleMaxGapMs" 0
                   "rows" 0 "fileLate" 0 "fileName" "")]
    (js-obj
     "beginFile" (fn [name]
                   (aset st "fileName" name)
                   (aset st "rows" 0)
                   (aset st "fileLate" 0))
     "consume" (fn [line] (consume st audit-all line))
     "fileStats" (fn [] (js-obj "snapshots" (.-rows st) "lateSnapshots" (.-fileLate st)
                                "totalSnapshots" (.-snapshots st)))
     "finish" (fn [files]
                (finish-minute st)
                (when (= 0 (.-length (.-points st)))
                  (fail "No usable minute samples"))
                (close-minutes
                 (js-obj
                  "dataset" (js-obj
                             "start" (.toISOString (js/Date. (.-firstTime st)))
                             "end" (.toISOString (js/Date. (.-lastTime st)))
                             "snapshots" (.-snapshots st)
                             "minuteRows" (.-length (.-points st))
                             "auditedBooks" (.-auditedBooks st)
                             "duplicates" (.-duplicates st)
                             "lateSnapshots" (.-lateSnapshots st)
                             "maxLateMs" (.-maxLateMs st)
                             "maxGapMs" (.-maxGapMs st)
                             "sampleMaxGapMs" (.-sampleMaxGapMs st)
                             "files" files
                             "validation" (if audit-all
                                            "Every JSON record and book validated"
                                            "Every exchange timestamp checked; only minute-end books JSON-parsed and validated")
                             "sampling" "Last snapshot in each completed exchange-time UTC minute; decision time is the minute close, not the retrospectively selected last-event time"
                             "latePolicy" "Discard arrivals older than the exchange-time high-water mark, count explicitly; never reorder later arrivals into the past")
                  "points" (.-points st)))))))
