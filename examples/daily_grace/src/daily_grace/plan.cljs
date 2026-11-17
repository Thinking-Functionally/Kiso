(ns daily-grace.plan)

;; One-year plan: a New Testament chapter each morning, Old Testament chapters each evening.
;; The NT (260 chapters) repeats some chapters so every day has a morning reading.

(def plan-days 365)

(defn chapters-of [books testament]
  (vec (mapcat (fn [b] (map (fn [c] [(:book_id b) c]) (range 1 (inc (:chapters b)))))
               (filter (fn [b] (= (:testament b) testament)) books))))

(defn plan-day [start today]
  (let [ms (- (.getTime (js/Date. (str today "T12:00:00")))
              (.getTime (js/Date. (str start "T12:00:00"))))
        n (js/Math.round (/ ms 86400000))]
    (inc (mod (max 0 n) plan-days))))

(defn- slice [chs d]
  (let [n (count chs)
        from (js/Math.floor (/ (* (dec d) n) plan-days))
        to (js/Math.floor (/ (* d n) plan-days))]
    (subvec chs from (max (inc from) to))))

(defn today-plan [books day]
  (when (seq books)
    {:am (slice (chapters-of books "NT") day)
     :pm (slice (chapters-of books "OT") day)}))

(defn done-key [day slot] (str day "|" (name slot)))

(defn done-dates [done] (set (map (fn [k] (subs k 0 10)) done)))
