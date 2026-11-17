(ns daily-grace.i18n
  (:require [daily-grace.i18n-zh :as zh]))

;; Built-in: English, Traditional and Simplified Chinese. More languages are downloaded as
;; JSON packs ({"code", "name", "strings"}), kept in localStorage, and fall back to English.

(def en
  {:app-name "Daily Grace"
   :tab-read "Read"
   :tab-journal "Journal"
   :tab-settings "Settings"
   :tpl-quick "5-minute devotion"
   :tpl-quick-desc "A verse, one-line reflection, action and prayer"
   :quick-reflect "Reflection"
   :quick-reflect-hint "What stood out, in one sentence?"
   :quick-act "Today I will"
   :quick-act-hint "One small step to live it out"
   :quick-prayer "Prayer"
   :quick-prayer-hint "One line to God"
   :quick-start "Start 5-minute devotion"
   :plan-today "Today's reading"
   :plan-day-fmt "Day {0} / {1}"
   :plan-am "Morning \u00B7 New Testament"
   :plan-pm "Evening \u00B7 Old Testament"
   :export "Export journal"
   :export-btn "Share as Markdown"
   :plan-done-count "Reading plan days completed"
   :memorize "Memorize"
   :memo-due-fmt "{0} due / {1}"
   :memo-review "Review verses"
   :memo-show "Show verse"
   :memo-hint "Recall the verse, then reveal it."
   :memo-again "Again"
   :memo-good "Good"
   :memo-easy "Easy"
   :memo-delete "Remove"
   :memo-done "All reviewed for today"
   :memo-left "left"
   :close "Close"
   :language "Language"
   :lang-add "Add a language"
   :lang-url "Language pack URL"
   :lang-download "Download"
   :lang-busy "Downloading..."
   :lang-ok "Language added"
   :lang-failed "Download failed. Check the URL or the language pack format."
   :weekdays "Su,Mo,Tu,We,Th,Fr,Sa"
   :months "January,February,March,April,May,June,July,August,September,October,November,December"
   :reminder "Daily reminder"
   :reminder-body "Time for today's reading."
   :reminder-denied "Notifications are blocked. Allow them in system settings."
   :reminder-time "Reminder time"
   :on "On"
   :off "Off"
   :preview "Preview"
   :preview-empty "Nothing written yet"
   :choose-template "Choose a template"
   :cmd-heading "Heading"
   :cmd-quote "Quote"
   :cmd-list "Bullet list"
   :cmd-divider "Divider"
   :cmd-callout "Callout"
   :cmd-passage "Insert passage"
   :cmd-none "No matching command"
   :tpl-soap "SOAP"
   :tpl-soap-desc "Scripture, Observation, Application, Prayer"
   :tpl-lectio "Lectio Divina"
   :tpl-lectio-desc "Read, Meditate, Pray, Contemplate"
   :tpl-gratitude "Gratitude"
   :tpl-gratitude-desc "A passage, three thanks, reflection, prayer"
   :lec-lectio "Lectio (read)"
   :lec-lectio-hint "Read slowly. Which word or phrase stands out?"
   :lec-meditatio "Meditatio (meditate)"
   :lec-meditatio-hint "What is God saying to me through it?"
   :lec-oratio "Oratio (pray)"
   :lec-oratio-hint "Respond to God in prayer"
   :lec-contemplatio "Contemplatio (rest)"
   :lec-contemplatio-hint "Rest quietly in God's presence"
   :grat-thanks "Gratitude"
   :grat-thanks-hint "Three things I am thankful for today"
   :grat-reflect "Reflection"
   :grat-reflect-hint "What made these moments meaningful?"
   :tab-search "Search"
   :tab-diary "Diary"
   :search-hint "Search verses or journal"
   :search-bible "Bible"
   :search-journal "Journal"
   :search-empty "Type a word or phrase to search."
   :cloud-title "Frequent words"
   :cloud-all "Whole Bible"
   :cloud-book "This book"
   :cloud-busy "Counting words..."
   :searching "Searching..."
   :results "results"
   :stat-month "This month"
   :stat-streak "Day streak"
   :stat-total "Entries"
   :diary-empty "No entries on this day."
   :loading "Opening your Bible..."
   :error-title "Something went wrong"
   :chapter "Chapter"
   :old-testament "Old Testament"
   :new-testament "New Testament"
   :choose-book "Choose a book"
   :choose-chapter "Choose a chapter"
   :prev "Previous"
   :next "Next"
   :selected "selected"
   :write-soap "Write SOAP"
   :clear "Clear"
   :journal-empty "No entries yet. Read a passage, select verses, and tap Write SOAP."
   :new-entry "New entry"
   :entry "Entry"
   :scripture "Scripture"
   :observation "Observation"
   :application "Application"
   :prayer "Prayer"
   :scripture-hint "Passage reference and text"
   :ref-hint "Passage reference (e.g. John 3:16)"
   :observation-hint "What does this passage say? What stands out?"
   :application-hint "How does this apply to my life today?"
   :prayer-hint "Write your prayer"
   :saved "Saved"
   :saving "Saving..."
   :delete "Delete"
   :confirm-delete "Delete this entry?"
   :cancel "Cancel"
   :back "Back"
   :untitled "Untitled entry"
   :theme "Theme"
   :theme-light "Light"
   :theme-dark "Dark"
   :font-size "Text size"
   :translation "Bible translation"
   :about "About"
   :about-text "Daily Grace keeps everything on this device. No account, no tracking. The network is used only if you download a language pack."
   :licenses "Texts: King James Version (public domain); Chinese Union Version 1919 (public domain in most jurisdictions)."})

(def builtin
  {"en" {:name "English" :strings en}
   "zh-Hant" {:name "\u7E41\u9AD4\u4E2D\u6587" :strings zh/hant}
   "zh-Hans" {:name "\u7B80\u4F53\u4E2D\u6587" :strings zh/hans}})

(def builtin-order ["en" "zh-Hant" "zh-Hans"])

(def packs-key "dg.langpacks")

(defn- obj->map [o]
  (into {} (map (fn [k] [(keyword k) (aget o k)]) (js/Object.keys o))))

(defn load-packs []
  (try
    (let [raw (js/localStorage.getItem packs-key)
          o (if raw (js/JSON.parse raw) #js {})]
      (into {} (map (fn [code] [code {:name (aget (aget o code) "name")
                                       :strings (obj->map (aget (aget o code) "strings"))}])
                    (js/Object.keys o))))
    (catch :default _ {})))

(def packs (atom (load-packs)))

(def lang (atom "en"))

(defn set-lang! [code] (reset! lang (or code "en")))

(defn languages
  "Ordered [code name] pairs: built-in languages first, then downloaded packs."
  []
  (concat (map (fn [c] [c (:name (get builtin c))]) builtin-order)
          (map (fn [[c p]] [c (:name p)]) (sort-by first @packs))))

(defn- strings-of [code]
  (or (:strings (get builtin code)) (:strings (get @packs code))))

(defn t [k]
  (or (get (strings-of @lang) k) (get en k) (name k)))

(defn install-pack!
  "Validates a parsed pack object and stores it. Returns its code, or throws."
  [o]
  (let [code (aget o "code")
        pname (aget o "name")
        strs (aget o "strings")]
    (when (or (not (string? code)) (= "" code) (not (string? pname)) (nil? strs)
              (contains? builtin code))
      (throw (js/Error. "invalid pack")))
    (let [raw (js/localStorage.getItem packs-key)
          all (if raw (js/JSON.parse raw) #js {})]
      (aset all code #js {:name pname :strings strs})
      (js/localStorage.setItem packs-key (js/JSON.stringify all))
      (swap! packs assoc code {:name pname :strings (obj->map strs)})
      code)))

(defn detect-lang []
  (let [l (str (.-language js/navigator))]
    (cond
      (or (.startsWith l "zh-TW") (.startsWith l "zh-HK") (.startsWith l "zh-Hant")) "zh-Hant"
      (.startsWith l "zh") "zh-Hans"
      :else "en")))
