(ns puzzles.batch
  (:require [clojure.core.async :as a :refer [go-loop chan <! >!]]))

(defn- promise-channel
  [promise]
  (let [out (chan 1)]
    (.then promise
           (fn [value]
             (a/put! out value)
             (a/close! out))
           (fn [error]
             (a/put! out {:status "error" :error (str error)})
             (a/close! out)))
    out))

(defn schedule
  [entries concurrency run-one on-start on-result]
  (when-not (and (integer? concurrency) (pos? concurrency))
    (throw (js/Error. "Concurrency must be a positive integer.")))
  (js/Promise.
   (fn [resolve]
     (let [indexed (mapv (fn [index entry] {:batch-index index :entry entry})
                         (range (count entries)) entries)
           jobs (chan (count indexed))
           results (chan (count indexed))
           worker-count (min concurrency (count indexed))]
       (doseq [job indexed] (a/put! jobs job))
       (a/close! jobs)
       (doseq [_ (range worker-count)]
         (go-loop []
           (if-let [job (<! jobs)]
             (do
               (on-start (:entry job))
               (let [result (<! (promise-channel (run-one (:entry job))))
                     completed {:batch-index (:batch-index job) :result result}]
                 (>! results completed)
                 (on-result result)
                 (recur)))
             nil)))
       (go-loop [remaining (count indexed) completed []]
         (if (zero? remaining)
           (resolve (mapv :result (sort-by :batch-index completed)))
           (let [value (<! results)]
             (recur (dec remaining) (conj completed value)))))))))
