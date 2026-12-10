(ns mvu.core)

(defn create-store [initial update-fn effects-fn]
  (let [model (atom initial)
        queue (atom [])
        running (atom false)
        dispatch (fn dispatch [event]
                   (swap! queue conj event)
                   (when-not @running
                     (reset! running true)
                     (try
                       (loop []
                         (when (seq @queue)
                           (let [ev (first @queue)
                                 prev @model
                                 next (do (reset! queue (vec (rest @queue)))
                                          (update-fn prev ev))]
                             (when-not (identical? next prev) (reset! model next))
                             (when effects-fn (effects-fn next prev ev dispatch))
                             (recur))))
                       (finally
                         (reset! running false)
                         (reset! queue [])))))]
    {:model model :dispatch dispatch}))

(defn store-model [store] (:model store))

(defn store-dispatch [store event] ((:dispatch store) event))
