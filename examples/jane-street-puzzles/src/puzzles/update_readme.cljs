(ns puzzles.update-readme)

(def table-start "<!-- TABLE_START -->")
(def table-end "<!-- TABLE_END -->")

(defn- join-text [separator values]
  (apply str (interpose separator values)))

(defn- entry-field [entry key]
  (get entry key (get entry (name key))))

(defn- month-key [month]
  (str (when (< month 10) "0") month))

(defn- entry-cell [entry]
  (cond
    (nil? entry) ""
    (= (entry-field entry :kind) "empty-placeholder") "empty"
    (and (= (entry-field entry :coverage) "module-present") (entry-field entry :module))
    (str "[cljs](" (entry-field entry :module) ")")
    :else "pending"))

(defn- year-row [year entries]
  (str "| " year " | "
       (join-text " | "
                  (map (fn [month]
                         (entry-cell (get entries (str year "-" (month-key month)))))
                       (range 1 13)))
       " |"))

(defn generate-table [entries]
  (let [puzzles (filter #(not= (entry-field % :kind) "tool") entries)
        monthly (into {} (map (fn [entry] [(subs (entry-field entry :id) 0 7) entry]) puzzles))
        years (sort (distinct (map #(subs (entry-field % :id) 0 4) puzzles)))
        header (str "|      | "
                    (join-text " | " (map #(str (when (< % 10) " ") %) (range 1 13)))
                    " |")
        separator (str "|------" (apply str (repeat 12 "|----")) "|")]
    (str header "\n" separator "\n"
         (join-text "\n" (map #(year-row % monthly) years)) "\n")))

(defn update-table [content entries]
  (let [start (.indexOf content table-start)
        end (.indexOf content table-end)]
    (when (or (< start 0) (< end 0) (>= start end)
              (not= start (.lastIndexOf content table-start))
              (not= end (.lastIndexOf content table-end)))
      (throw (js/Error. "README table markers must occur exactly once and in order.")))
    (str (subs content 0 (+ start (count table-start)))
         "\n" (generate-table entries) "\n"
         (subs content end))))
