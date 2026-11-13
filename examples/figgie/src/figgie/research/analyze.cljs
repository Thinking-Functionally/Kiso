(ns figgie.research.analyze
  (:require [figgie.research.stats :as stats :refer [each]]
            [figgie.research.forecast :as forecast :refer [block-bootstrap block-key-groups]]))

(def COSTS_BPS (js/Array. 0 1 3 9))
(def MARGINS (js/Array. 0 0.05 0.1))

(defn parse-ledger
  "Rows of a ledger CSV: {t end y actual} plus {p mu} for each variant."
  [text]
  (let [lines (.split (.trim text) "\n")
        cols (.split (aget lines 0) ",")
        rows (js/Array.)]
    (loop [li 1]
      (when (< li (.-length lines))
        (let [v (.map (.split (aget lines li) ",") (fn [x] (js/Number x)))
              r (js-obj "t" (aget v 0) "end" (aget v 1) "y" (aget v 2) "actual" (aget v 3))]
          (each (.-length forecast/VARIANTS)
                (fn [i]
                  (let [o (+ 4 (* i 4))]
                    (aset r (aget forecast/VARIANTS i)
                          (js-obj "p" (js/Array. (aget v o) (aget v (+ o 1)) (aget v (+ o 2)))
                                  "mu" (aget v (+ o 3)))))))
          (.push rows r))
        (recur (inc li))))
    (if (= (.-length cols) 20) rows (js/Array.))))

(defn- dir-hit [r v]
  (let [p (.-p (aget r v))]
    (if (= (> (aget p 2) (aget p 0)) (= (.-actual r) 2)) 1 0)))

(defn- blocks-of
  "Positions within idxs grouped by calendar block of the rows they point at."
  [rows idxs minutes]
  (block-key-groups (.map idxs (fn [i] (.-t (aget rows i)))) minutes))

(defn- non-flat-indexes [rows]
  (let [out (js/Array.)]
    (each (.-length rows)
          (fn [i] (when (not= (.-actual (aget rows i)) 1) (.push out i))))
    out))

(defn direction-difference
  "Block-bootstrap difference in up/down hit rate between variants a and b."
  [rows minutes a b]
  (let [idxs (non-flat-indexes rows)
        a (or a "combined")
        b (or b "price")]
    (if (= 0 (.-length idxs))
      nil
      (block-bootstrap (.map idxs (fn [i] (- (dir-hit (aget rows i) a) (dir-hit (aget rows i) b))))
                       (blocks-of rows idxs minutes)
                       nil nil))))

(defn monthly-direction [rows]
  (let [months (js/Map.)
        names (js/Array. "price" "lob" "combined")]
    (each (.-length rows)
          (fn [i]
            (let [r (aget rows i)]
              (when (not= (.-actual r) 1)
                (let [key (.slice (.toISOString (js/Date. (.-t r))) 0 7)
                      m (or (.get months key) (js-obj "n" 0 "price" 0 "lob" 0 "combined" 0))]
                  (aset m "n" (inc (.-n m)))
                  (each 3 (fn [k]
                            (let [v (aget names k)]
                              (aset m v (+ (aget m v) (dir-hit r v))))))
                  (.set months key m))))))
    (.map (js/Array.from (.entries months))
          (fn [e]
            (let [m (aget e 1)]
              (js-obj "month" (aget e 0) "n" (.-n m)
                      "price" (/ (.-price m) (.-n m))
                      "lob" (/ (.-lob m) (.-n m))
                      "combined" (/ (.-combined m) (.-n m))))))))

(defn reliability [rows variant bins]
  (let [variant (or variant "combined")
        bins (or bins 10)
        out (js/Array.from (js-obj "length" bins) (fn [_ _i] (js-obj "n" 0 "p" 0 "hit" 0)))]
    (each (.-length rows)
          (fn [i]
            (let [r (aget rows i)]
              (each 3 (fn [c]
                        (let [p (aget (.-p (aget r variant)) c)
                              b (aget out (js/Math.min (dec bins) (js/Math.floor (* p bins))))]
                          (aset b "n" (inc (.-n b)))
                          (aset b "p" (+ (.-p b) p))
                          (aset b "hit" (+ (.-hit b) (if (= (.-actual r) c) 1 0)))))))))
    (.map out (fn [b i]
                (js-obj "bin" i "n" (.-n b)
                        "predicted" (if (not= 0 (.-n b)) (/ (.-p b) (.-n b)) nil)
                        "observed" (if (not= 0 (.-n b)) (/ (.-hit b) (.-n b)) nil))))))

(defn trades
  "Greedy non-overlapping trades: enter when the signal fires and the previous trade has closed."
  [rows variant margin]
  (let [out (js/Array.)]
    (loop [i 0 free (- js/Infinity)]
      (when (< i (.-length rows))
        (let [r (aget rows i)
              p (.-p (aget r variant))
              edge (- (aget p 2) (aget p 0))]
          (if (or (< (.-t r) free) (<= (js/Math.abs edge) margin))
            (recur (inc i) free)
            (do (.push out (js-obj "t" (.-t r) "gross" (* (js/Math.sign edge) (.-y r))))
                (recur (inc i) (.-end r)))))))
    out))

(defn backtest [rows minutes variant margin costs]
  (let [list (trades rows variant margin)
        costs (or costs COSTS_BPS)]
    (if (< (.-length list) 30)
      (js-obj "variant" variant "margin" margin "trades" (.-length list) "insufficient" true)
      (let [blocks (block-key-groups (.map list (fn [t] (.-t t))) minutes)
            gross (.map list (fn [t] (.-gross t)))
            by-cost (js-obj)]
        (each (.-length costs)
              (fn [i]
                (let [c (aget costs i)]
                  (aset by-cost c (block-bootstrap (.map gross (fn [g] (- g c))) blocks nil nil)))))
        (js-obj "variant" variant "margin" margin "trades" (.-length list)
                "grossBps" (block-bootstrap gross blocks nil nil)
                "netByRoundTripCostBps" by-cost
                "hitRate" (/ (.-length (.filter gross (fn [g] (> g 0)))) (.-length gross)))))))

(defn analyze-horizon
  "Analysis of one horizon from its ledger CSV text."
  [label minutes text]
  (let [rows (parse-ledger text)]
    (js-obj "label" label "minutes" minutes "n" (.-length rows)
            "combinedMinusPriceDirection" (direction-difference rows minutes "combined" "price")
            "lobMinusPriorDirection" (direction-difference rows minutes "lob" "prior")
            "monthlyDirection" (monthly-direction rows)
            "reliabilityCombined" (reliability rows "combined" 10)
            "backtest" (.flatMap (js/Array. "price" "combined")
                                 (fn [v] (.map MARGINS (fn [m] (backtest rows minutes v m COSTS_BPS))))))))

(defn analysis-document [horizons]
  (js-obj "formatVersion" 1
          "generatedAt" (.toISOString (js/Date.))
          "assumptions" (js-obj "costsBps" COSTS_BPS
                                "margins" MARGINS
                                "note" "Round-trip cost scenarios are assumptions, not measured fees. Trades enter at as-of mid, no latency, no queue/fill model, no funding; margins are a fixed grid, not tuned on the holdout.")
          "horizons" horizons))
