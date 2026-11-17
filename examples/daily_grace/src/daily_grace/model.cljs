(ns daily-grace.model
  (:require [daily-grace.i18n :as i18n]
            [daily-grace.plan :as plan]))

;; Pure state + update function. Side effects (SQLite, localStorage) live in daily-grace.effects.

(def default-settings
  {:theme "light" :font-size 19 :translation "kjv" :book 43 :chapter 3
   :reminder-on false :reminder-time "07:00"})

(def min-font 14)
(def max-font 30)

;; -- Dates --

(defn fmt-date [dt] (.toLocaleDateString dt "sv-SE"))

(defn today-str [] (fmt-date (js/Date.)))

(defn month-of [d] (subs d 0 7))

(defn add-days [d n]
  (let [dt (js/Date. (str d "T12:00:00"))]
    (.setDate dt (+ (.getDate dt) n))
    (fmt-date dt)))

(defn- ym [m] [(js/parseInt (subs m 0 4) 10) (js/parseInt (subs m 5 7) 10)])

(defn shift-month [m delta]
  (let [[y mo] (ym m)
        idx (+ (* y 12) (dec mo) delta)
        ny (js/Math.floor (/ idx 12))
        nm (inc (mod idx 12))]
    (str ny "-" (if (< nm 10) "0" "") nm)))

(defn days-in-month [m]
  (let [[y mo] (ym m)] (.getDate (js/Date. y mo 0))))

(defn first-weekday [m]
  (let [[y mo] (ym m)] (.getDay (js/Date. y (dec mo) 1))))

(defn day-key [m d] (str m "-" (if (< d 10) "0" "") d))

(defn entry-dates [entries] (set (map :entry_date entries)))

(defn activity-dates [s]
  (into (entry-dates (:entries s)) (plan/done-dates (:plan-done s))))

(defn streak [dates today]
  (loop [d (if (contains? dates today) today (add-days today -1)) n 0]
    (if (contains? dates d) (recur (add-days d -1) (inc n)) n)))

(defn cloud-book [s]
  (if (= :book (get-in s [:search :cloud-scope])) (get-in s [:read :book]) 0))

(defn cloud-key [s]
  (str (get-in s [:settings :translation]) ":" (cloud-book s)))

(defn initial-state [saved]
  (let [s (merge default-settings saved)
        today (today-str)]
    {:ready? false
     :search {:query "" :scope :bible :results [] :busy? false
              :cloud-scope :all :cloud {:key nil :words [] :busy? false}}
     :diary {:month (month-of today) :selected today}
     :error nil
     :tab :read
     :books []
     :settings (assoc s :plan-start (or (:plan-start s) today)
                     :lang (or (:lang s) (i18n/detect-lang)))
     :lang-status nil
     :plan-done #{}
     :reminder-denied? false
     :read {:book (:book s) :chapter (:chapter s) :verses [] :loading? true
            :selected #{} :picker nil}
     :entries []
     :cards []
     :editor nil
     :confirm-delete? false
     :sheet? false
     :preview? false
     :slash nil
     :save-state :saved}))

;; -- Books and references --

(defn book-of [s book-id]
  (first (filter (fn [b] (= (:book_id b) book-id)) (:books s))))

(defn zh? [translation] (= translation "cuv"))

(defn book-name [s book-id translation]
  (let [b (book-of s book-id)]
    (if b (if (zh? translation) (:name_zh b) (:name_en b)) "")))

(defn- join-ranges [nums]
  (let [sorted (vec (sort nums))]
    (loop [i 0 start nil prev nil out []]
      (if (= i (count sorted))
        (str (apply str (interpose ", " (if start (conj out (if (= start prev) (str start) (str start "-" prev))) out))))
        (let [n (nth sorted i)]
          (cond
            (nil? start) (recur (inc i) n n out)
            (= n (inc prev)) (recur (inc i) start n out)
            :else (recur (inc i) n n (conj out (if (= start prev) (str start) (str start "-" prev))))))))))

(defn ref-label [s book chapter verses translation]
  (let [base (str (book-name s book translation) " " chapter)]
    (if (seq verses) (str base ":" (join-ranges verses)) base)))

(defn selection-entry [s today]
  (let [r (:read s)
        tr (:translation (:settings s))
        picked (sort (:selected r))
        picked-set (:selected r)
        texts (filter (fn [v] (contains? picked-set (:verse v))) (:verses r))]
    {:entry_date today
     :ref_label (ref-label s (:book r) (:chapter r) picked tr)
     :translation tr
     :book_id (:book r)
     :chapter (:chapter r)
     :verse_start (first picked)
     :verse_end (last picked)
     :scripture (apply str (interpose "\n" (map (fn [v] (str (:verse v) " " (:text v))) texts)))
     :template "soap"
     :observation "" :application "" :prayer ""}))

(def templates
  {"soap" [:scripture :observation :application :prayer]
   "lectio" [:lec-lectio :lec-meditatio :lec-oratio :lec-contemplatio]
   "gratitude" [:scripture :grat-thanks :grat-reflect :prayer]
   "quick" [:scripture :quick-reflect :quick-act :quick-prayer]})

(defn export-markdown [s]
  (let [kinds [:scripture :observation :application :prayer]
        entry (fn [e]
                (let [tpl (get templates (or (:template e) "soap") (get templates "soap"))]
                  (str "## " (:entry_date e) " \u00B7 " (:ref_label e) "\n\n"
                       (apply str
                              (map (fn [k lk]
                                     (let [txt (get e k)]
                                       (if (and txt (not= "" (.trim txt)))
                                         (str "### " (i18n/t lk) "\n\n" txt "\n\n")
                                         "")))
                                   kinds tpl)))))]
    (str "# Daily Grace\n\n"
         (apply str (map entry (:entries s)))
         "---\n\n"
         (i18n/t :plan-done-count) ": " (count (:plan-done s)) "\n")))

(defn add-days [date-str n]
  (let [d (js/Date. (str date-str "T12:00:00"))]
    (.setDate d (+ (.getDate d) n))
    (fmt-date d)))

(defn due-cards [s]
  (let [t (today-str)]
    (vec (filter (fn [c] (<= (:due c) t)) (:cards s)))))

;; Simple spaced repetition: again resets, good grows by ease, easy grows faster.
(defn grade-card [c grade today]
  (let [iv (or (:interval c) 0)
        ease (or (:ease c) 2.5)
        [iv2 ease2] (case grade
                      :again [1 (max 1.3 (- ease 0.2))]
                      :good [(max 2 (js/Math.round (* (max iv 1) ease))) ease]
                      [(max 4 (js/Math.round (* (max iv 1) ease 1.5))) (+ ease 0.15)])]
    (assoc c :interval iv2 :ease ease2 :due (add-days today iv2))))

(defn card-from-selection [s today]
  (let [e (selection-entry s today)]
    {:ref_label (:ref_label e) :text (:scripture e) :due today}))

(def template-order ["soap" "lectio" "gratitude" "quick"])

(defn blank-entry [today tpl]
  {:entry_date today :template tpl :ref_label "" :translation "" :book_id nil :chapter nil
   :verse_start nil :verse_end nil
   :scripture "" :observation "" :application "" :prayer ""})

(defn plan-label [s chs]
  (let [tr (get-in s [:settings :translation])
        [b1 c1] (first chs)
        [b2 c2] (last chs)
        n1 (book-name s b1 tr)]
    (cond
      (= chs [[b1 c1]]) (str n1 " " c1)
      (= b1 b2) (str n1 " " c1 "\u2013" c2)
      :else (str n1 " " c1 " \u2013 " (book-name s b2 tr) " " c2))))

(defn quick-entry [s today]
  (let [day (plan/plan-day (get-in s [:settings :plan-start]) today)
        chs (:am (plan/today-plan (:books s) day))
        [b c] (first chs)]
    (assoc (blank-entry today "quick")
           :ref_label (plan-label s chs)
           :translation (get-in s [:settings :translation])
           :book_id b :chapter c)))

(defn entry-empty? [e]
  (and (= "" (str (:scripture e)))
       (= "" (str (:observation e)))
       (= "" (str (:application e)))
       (= "" (str (:prayer e)))))

;; -- Chapter navigation --

(defn step-position [s delta]
  (let [r (:read s)
        book (:book r)
        ch (+ (:chapter r) delta)
        b (book-of s book)]
    (cond
      (and (> ch 0) (<= ch (:chapters b))) [book ch]
      (and (< ch 1) (> book 1)) [(dec book) (:chapters (book-of s (dec book)))]
      (and (> ch (:chapters b)) (< book 66)) [(inc book) 1]
      :else [book (:chapter r)])))

(defn open-chapter [s book chapter]
  (-> s
      (assoc-in [:settings :book] book)
      (assoc-in [:settings :chapter] chapter)
      (assoc :read {:book book :chapter chapter :verses [] :loading? true
                    :selected #{} :picker nil})))

;; -- Update --

(defn toggle-verse [s n]
  (let [sel (get-in s [:read :selected])]
    (assoc-in s [:read :selected] (if (contains? sel n) (disj sel n) (conj sel n)))))

(defn clamp [lo hi n] (max lo (min hi n)))

(defn replace-entry [entries e]
  (vec (map (fn [x] (if (= (:id x) (:id e)) e x)) entries)))

(defn update-model [s [tag a b c]]
  (case tag
    :init-done (-> s (assoc :ready? true) (assoc :books a) (assoc :entries b) (assoc :plan-done (set c)))
    :plan-toggle (let [k (plan/done-key (today-str) a)
                       done (:plan-done s)]
                   (assoc s :plan-done (if (contains? done k) (disj done k) (conj done k))))
    :init-failed (assoc s :error a)
    :nav (assoc s :tab a)
    :open-chapter (open-chapter s a b)
    :step-chapter (let [pos (step-position s a)] (open-chapter s (first pos) (nth pos 1)))
    :chapter-loaded (if (and (= a (get-in s [:read :book])) (= b (get-in s [:read :chapter])))
                      (-> s (assoc-in [:read :verses] c) (assoc-in [:read :loading?] false))
                      s)
    :toggle-verse (toggle-verse s a)
    :clear-selection (assoc-in s [:read :selected] #{})
    :picker (assoc-in s [:read :picker] a)
    :set-translation (assoc-in s [:settings :translation] a)
    :reminder-on (assoc-in s [:settings :reminder-on] a)
    :reminder-time (assoc-in s [:settings :reminder-time] a)
    :reminder-denied (-> s (assoc-in [:settings :reminder-on] false) (assoc :reminder-denied? true))
    :cards-loaded (assoc s :cards a)
    :memo-add (assoc-in s [:read :selected] #{})
    :review-open (assoc s :review {:shown? false})
    :review-show (assoc-in s [:review :shown?] true)
    :review-close (assoc s :review nil)
    :review-grade (-> s
                      (assoc :cards (vec (map (fn [c] (if (= (:id c) a) (grade-card c b (today-str)) c)) (:cards s))))
                      (assoc :review {:shown? false}))
    :card-delete (assoc s :cards (vec (remove (fn [c] (= (:id c) a)) (:cards s))))
    :lang-set (-> s (assoc-in [:settings :lang] a) (assoc :lang-status nil))
    :lang-download (assoc s :lang-status :busy)
    :lang-installed (-> s (assoc-in [:settings :lang] a) (assoc :lang-status :ok))
    :lang-failed (assoc s :lang-status :failed)
    :set-theme (assoc-in s [:settings :theme] a)
    :font-size (assoc-in s [:settings :font-size]
                         (clamp min-font max-font (+ (get-in s [:settings :font-size]) a)))
    :entries-loaded (assoc s :entries a)
    :template-sheet (assoc s :sheet? a)
    :new-entry (assoc s :sheet? false)
    :new-entry-quick s
    :toggle-preview (assoc s :preview? (not (:preview? s)))
    :slash-set (assoc s :slash a)
    :slash-close (assoc s :slash nil)
    :editor-open (-> s (assoc :editor a) (assoc :tab :journal)
                     (assoc :slash nil) (assoc :preview? false)
                     (assoc :confirm-delete? false) (assoc :save-state :saved)
                     (assoc-in [:read :selected] #{}))
    :editor-set (-> s
                    (assoc-in [:editor a] b)
                    (assoc :save-state :pending))
    :saved (-> s
               (assoc :save-state :saved)
               (assoc :entries (replace-entry (:entries s) a)))
    :ask-delete (assoc s :confirm-delete? true)
    :cancel-delete (assoc s :confirm-delete? false)
    :close-editor (-> s (assoc :editor nil) (assoc :confirm-delete? false))
    :delete-entry (-> s (assoc :editor nil) (assoc :confirm-delete? false))
    :search-set (-> s (assoc-in [:search :query] a) (assoc-in [:search :busy?] (not= a "")))
    :search-scope (assoc-in s [:search :scope] a)
    :cloud-scope (assoc-in s [:search :cloud-scope] a)
    :cloud-loading (assoc-in s [:search :cloud] {:key a :words [] :busy? true})
    :cloud-loaded (if (= a (get-in s [:search :cloud :key]))
                    (assoc-in s [:search :cloud] {:key a :words b :busy? false})
                    s)
    :search-results (if (= a (get-in s [:search :query]))
                      (-> s (assoc-in [:search :results] b) (assoc-in [:search :busy?] false))
                      s)
    :open-ref (-> (open-chapter s a b) (assoc :tab :read))
    :diary-month (assoc-in s [:diary :month] (shift-month (get-in s [:diary :month]) a))
    :diary-select (assoc-in s [:diary :selected] a)
    s))

