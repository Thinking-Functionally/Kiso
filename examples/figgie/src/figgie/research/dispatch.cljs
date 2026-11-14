(ns figgie.research.dispatch
  "Work dispatch with core.async. The computation runs in worker threads (real parallelism);
  channels only decide which horizon each lane takes next and collect the results in order."
  (:require [clojure.core.async :as a :refer [go go-loop chan <! >!]]))

(defn- await-spawn
  "Runs (spawn label minutes) and puts [:ok result] or [:error err] on a fresh channel."
  [spawn label minutes]
  (let [done (chan 1)]
    (.then (spawn label minutes)
           (fn [result] (a/put! done (js/Array. "ok" result)))
           (fn [err] (a/put! done (js/Array. "error" err))))
    done))

(defn run-horizons
  "horizons: JS array of [label minutes]; spawn: (label minutes) -> Promise of result;
  on-result: (index result) called as each finishes. Returns a Promise of the results array
  in horizon order; rejects with the first failure."
  [horizons jobs spawn on-result]
  (js/Promise.
   (fn [resolve reject]
     (let [n (.-length horizons)
           tasks (chan n)
           results (chan n)
           out (js/Array. n)]
       (go (loop [i 0]
             (when (< i n)
               (>! tasks i)
               (recur (inc i))))
           (a/close! tasks))
       (dotimes [_ (min jobs n)]
         (go-loop []
           (let [i (<! tasks)]
             (when-not (nil? i)
               (let [h (aget horizons i)
                     r (<! (await-spawn spawn (aget h 0) (aget h 1)))]
                 (>! results (js/Array. i r))
                 (recur))))))
       (go (loop [k 0]
             (if (< k n)
               (let [m (<! results)
                     r (aget m 1)]
                 (if (= "ok" (aget r 0))
                   (do (aset out (aget m 0) (aget r 1))
                       (on-result (aget m 0) (aget r 1))
                       (recur (inc k)))
                   (reject (aget r 1))))
               (resolve out))))))))
