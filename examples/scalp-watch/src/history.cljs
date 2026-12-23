(ns scalp-watch.history)

(def event-limit 500)
(def command-limit 100)

(defn append-event [events event]
  (vec (take-last event-limit (conj (vec events) event))))

(defn record-command [commands raw limit]
  (let [command (.trim (str raw))
        existing (vec commands)
        next (if (or (= command "") (= command (last existing)))
               existing
               (conj existing command))]
    (vec (take-last (or limit command-limit) next))))

(defn recall-command [commands index direction]
  (let [items (vec commands)
        next-index (cond
                     (empty? items) -1
                     (= direction "older")
                     (if (= index -1) (dec (count items)) (max 0 (dec index)))
                     (= direction "newer")
                     (min (count items) (inc index))
                     :else index)
        recalled-index (if (>= next-index (count items)) -1 next-index)]
    {:command (if (= recalled-index -1) "" (get items recalled-index ""))
     :index recalled-index}))

(defn append-event-json [events-json event-json]
  (js/JSON.stringify
   (clj->js
    (append-event (js->clj (js/JSON.parse events-json) :keywordize-keys true)
                  (js->clj (js/JSON.parse event-json) :keywordize-keys true)))))

(defn record-command-json [commands-json raw limit]
  (js/JSON.stringify
   (clj->js
    (record-command (js->clj (js/JSON.parse commands-json)) raw limit))))

(defn recall-command-json [commands-json index direction]
  (js/JSON.stringify
   (clj->js
    (recall-command (js->clj (js/JSON.parse commands-json)) index direction))))
