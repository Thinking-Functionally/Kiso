(ns puzzles.y2020m08
  (:require [puzzles.mixed-helpers :as h]))

(def info {:id "2020-08-study-and-ponder" :category :wordplay :description "Study and Ponder: frozen ticker substring search"})

(defn missing-tickers [text tickers]
  (vec (filter (fn [ticker] (= -1 (.indexOf text ticker))) tickers)))

(defn solve []
  (.then (js/Promise.all (into-array [(h/inputs) (h/reference "2020/tickers.txt")]))
         (fn [values]
           (let [data (aget values 0) tickers (h/lines (aget values 1))
                 missing (missing-tickers (get data "studyText") tickers)]
             {:status :solved :answer missing :ticker-count (count tickers)
              :method "Literal substring search, including source continuation spaces; frozen ticker universe differs from August 2020."}))))
