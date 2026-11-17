(ns daily-grace.db)

;; Thin promise-returning wrappers over window.dgNative (src/native/bridge.js).
;; Rows come back as plain JS objects; they are converted to Clojure maps here.

(defn- native [] js/dgNative)

(defn init! [] (.init (native)))

(defn- param-array [params] (to-array (or params [])))

(defn- row->map [r keys*]
  (reduce (fn [m k] (assoc m k (aget r (name k)))) {} keys*))

(defn- rows->maps [rows keys*]
  (vec (map (fn [r] (row->map r keys*)) rows)))

(def book-keys [:book_id :osis :name_en :name_zh :testament :chapters])
(def verse-keys [:verse :text])
(def entry-keys [:id :entry_date :ref_label :translation :book_id :chapter
                 :verse_start :verse_end :scripture :observation :application
                 :prayer :created_at :updated_at :template])

(defn load-books []
  (.then (.bibleQuery (native)
                      "SELECT book_id, osis, name_en, name_zh, testament, chapters FROM books ORDER BY book_id"
                      (param-array []))
         (fn [rows] (rows->maps rows book-keys))))

(defn search-bible [translation q]
  (.then (.bibleQuery (native)
                      "SELECT book_id, chapter, verse, text FROM verses WHERE translation = ? AND text LIKE ? ORDER BY book_id, chapter, verse LIMIT 100"
                      (param-array [translation (str "%" q "%")]))
         (fn [rows] (rows->maps rows [:book_id :chapter :verse :text]))))

(defn load-texts
  "Verse texts of a translation; book 0 means the whole Bible."
  [translation book]
  (.then (.bibleQuery (native)
                      (if (= book 0)
                        "SELECT text FROM verses WHERE translation = ?"
                        "SELECT text FROM verses WHERE translation = ? AND book_id = ?")
                      (param-array (if (= book 0) [translation] [translation book])))
         (fn [rows] (vec (map (fn [r] (aget r "text")) rows)))))

(defn load-chapter [translation book chapter]
  (.then (.bibleQuery (native)
                      "SELECT verse, text FROM verses WHERE translation = ? AND book_id = ? AND chapter = ? ORDER BY verse"
                      (param-array [translation book chapter]))
         (fn [rows] (rows->maps rows verse-keys))))

(defn load-entries []
  (.then (.userQuery (native)
                     "SELECT * FROM journal_entries ORDER BY entry_date DESC, id DESC"
                     (param-array []))
         (fn [rows] (rows->maps rows entry-keys))))

(defn insert-entry! [e now]
  (.then (.userRun (native)
                   "INSERT INTO journal_entries (entry_date, ref_label, translation, book_id, chapter, verse_start, verse_end, scripture, observation, application, prayer, created_at, updated_at, template) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"
                   (param-array [(:entry_date e) (:ref_label e) (:translation e) (:book_id e)
                                 (:chapter e) (:verse_start e) (:verse_end e) (:scripture e)
                                 (:observation e) (:application e) (:prayer e) now now
                                 (or (:template e) "soap")]))
         (fn [res] (.-lastId res))))

(defn update-entry! [e now]
  (.userRun (native)
            "UPDATE journal_entries SET scripture = ?, observation = ?, application = ?, prayer = ?, ref_label = ?, updated_at = ? WHERE id = ?"
            (param-array [(:scripture e) (:observation e) (:application e) (:prayer e)
                          (:ref_label e) now (:id e)])))

(defn delete-entry! [id]
  (.userRun (native) "DELETE FROM journal_entries WHERE id = ?" (param-array [id])))

(defn load-plan-done []
  (.then (.userQuery (native) "SELECT day, slot FROM plan_done" (param-array []))
         (fn [rows] (vec (map (fn [r] (str (aget r "day") "|" (aget r "slot"))) rows)))))

(defn set-plan-done! [day slot on?]
  (.userRun (native)
            (if on?
              "INSERT OR IGNORE INTO plan_done (day, slot) VALUES (?, ?)"
              "DELETE FROM plan_done WHERE day = ? AND slot = ?")
            (param-array [day slot])))

(defn set-system-bars! [dark?]
  (.setSystemBars (native) dark?))

(defn set-reminder! [on? hour minute title body]
  (.setReminder (native) on? hour minute title body))

(def card-keys [:id :ref_label :text :due :interval :ease])

(defn load-cards []
  (.then (.userQuery (native) "SELECT * FROM memo_cards ORDER BY due, id" (param-array []))
         (fn [rows] (rows->maps rows card-keys))))

(defn insert-card! [c]
  (.userRun (native)
            "INSERT INTO memo_cards (ref_label, text, due, interval, ease) VALUES (?, ?, ?, 0, 2.5)"
            (param-array [(:ref_label c) (:text c) (:due c)])))

(defn update-card! [c]
  (.userRun (native)
            "UPDATE memo_cards SET due = ?, interval = ?, ease = ? WHERE id = ?"
            (param-array [(:due c) (:interval c) (:ease c) (:id c)])))

(defn delete-card! [id]
  (.userRun (native) "DELETE FROM memo_cards WHERE id = ?" (param-array [id])))
