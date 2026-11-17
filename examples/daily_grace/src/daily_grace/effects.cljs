(ns daily-grace.effects
  (:require [daily-grace.cloud :as cloud]
            [daily-grace.i18n :as i18n :refer [t]]
            [daily-grace.db :as db]
            [daily-grace.model :as model]
            [daily-grace.plan :as plan]))

;; Side effects run after each model update: SQLite I/O, localStorage, theme.

(def settings-key "dg.settings")

(defn today [] (.toLocaleDateString (js/Date.) "sv-SE"))

(defn now-iso [] (.toISOString (js/Date.)))

(defn load-saved []
  (try
    (let [raw (js/localStorage.getItem settings-key)]
      (when raw
        (let [o (js/JSON.parse raw)]
          (into {} (filter (fn [[_ v]] (some? v))
                           {:theme (aget o "theme")
                            :font-size (aget o "fontSize")
                            :translation (aget o "translation")
                            :book (aget o "book")
                            :chapter (aget o "chapter")
                            :plan-start (aget o "planStart")
                            :reminder-on (aget o "reminderOn")
                            :reminder-time (aget o "reminderTime")
                            :lang (aget o "lang")})))))
    (catch :default _ nil)))

(defn save-settings! [s]
  (let [st (:settings s)]
    (js/localStorage.setItem
     settings-key
     (js/JSON.stringify #js {:theme (:theme st)
                             :fontSize (:font-size st)
                             :translation (:translation st)
                             :book (:book st)
                             :chapter (:chapter st)
                             :planStart (:plan-start st)
                             :reminderOn (:reminder-on st)
                             :reminderTime (:reminder-time st)
                             :lang (:lang st)}))))

(defn apply-theme! [s]
  (let [dark? (= "dark" (get-in s [:settings :theme]))
        color (if dark? "#14120f" "#faf6ef")]
    (set! (.-background (.-style js/document.body)) color)
    (db/set-system-bars! dark?)))

(defn load-chapter! [s dispatch]
  (let [r (:read s)
        book (:book r)
        ch (:chapter r)]
    (.then (db/load-chapter (get-in s [:settings :translation]) book ch)
           (fn [verses] (dispatch [:chapter-loaded book ch verses])))))

(defn fail! [dispatch err]
  (dispatch [:init-failed (str (or (.-message err) err))]))

(defn init! [dispatch]
  (-> (db/init!)
      (.then (fn [_] (js/Promise.all #js [(db/load-books) (db/load-entries) (db/load-plan-done)])))
      (.then (fn [res] (-> (db/load-cards) (.then (fn [cs] (dispatch [:cards-loaded cs])))) (dispatch [:init-done (aget res 0) (aget res 1) (aget res 2)])))
      (.catch (fn [err] (fail! dispatch err)))))

;; -- Reminder --

(defn apply-reminder! [s dispatch]
  (let [st (:settings s)
        [h m] (map (fn [x] (js/parseInt x 10)) (.split (:reminder-time st) ":"))]
    (.then (db/set-reminder! (:reminder-on st) h m (t :app-name) (t :reminder-body))
           (fn [res] (when (= res "denied") (dispatch [:reminder-denied]))))))

;; -- Languages --

(defn download-lang! [url dispatch]
  (-> (js/fetch (.trim url))
      (.then (fn [r] (if (.-ok r) (.json r) (throw (js/Error. "http")))))
      (.then (fn [o] (dispatch [:lang-installed (i18n/install-pack! o)])))
      (.catch (fn [_] (dispatch [:lang-failed])))))

;; -- Journal --

(def save-timer (atom nil))

(defn save-now! [editor dispatch]
  (when (and editor (:id editor))
    (let [now (now-iso)
          e (assoc editor :updated_at now)]
      (.then (db/update-entry! e now)
             (fn [_] (dispatch [:saved e]))))))

(defn schedule-save! [next dispatch]
  (when @save-timer (js/clearTimeout @save-timer))
  (reset! save-timer
          (js/setTimeout (fn [] (save-now! (:editor next) dispatch)) 600)))

(defn flush-save! [editor dispatch]
  (when @save-timer
    (js/clearTimeout @save-timer)
    (reset! save-timer nil))
  (save-now! editor dispatch))

(defn create-entry! [entry dispatch]
  (let [now (now-iso)]
    (-> (db/insert-entry! entry now)
        (.then (fn [id]
                 (let [e (assoc entry :id id :created_at now :updated_at now)]
                   (.then (db/load-entries)
                          (fn [entries]
                            (dispatch [:entries-loaded entries])
                            (dispatch [:editor-open e]))))))
        (.catch (fn [err] (fail! dispatch err))))))

(defn close-editor! [editor dispatch]
  (when editor
    (if (model/entry-empty? editor)
      (.then (db/delete-entry! (:id editor))
             (fn [_] (.then (db/load-entries) (fn [entries] (dispatch [:entries-loaded entries])))))
      (flush-save! editor dispatch))))

(defn delete-entry! [editor dispatch]
  (when @save-timer (js/clearTimeout @save-timer))
  (.then (db/delete-entry! (:id editor))
         (fn [_]
           (.then (db/load-entries)
                  (fn [entries] (dispatch [:entries-loaded entries]))))))

;; -- Search --

(def search-timer (atom nil))

(defn schedule-search! [next dispatch]
  (when @search-timer (js/clearTimeout @search-timer))
  (let [q (get-in next [:search :query])
        tr (get-in next [:settings :translation])]
    (if (= (.trim q) "")
      (dispatch [:search-results q []])
      (reset! search-timer
              (js/setTimeout
               (fn []
                 (.then (db/search-bible tr (.trim q))
                        (fn [rows] (dispatch [:search-results q rows]))))
               300)))))

;; -- Word cloud --

(def cloud-cache (atom {}))

(defn load-cloud! [next dispatch]
  (let [k (model/cloud-key next)
        tr (get-in next [:settings :translation])]
    (if (and (= k (get-in next [:search :cloud :key])) (not (get-in next [:search :cloud :busy?]))
             (seq (get-in next [:search :cloud :words])))
      nil
      (if-let [hit (get @cloud-cache k)]
        (do (dispatch [:cloud-loading k]) (dispatch [:cloud-loaded k hit]))
        (do
          (dispatch [:cloud-loading k])
          (.then (db/load-texts tr (model/cloud-book next))
                 (fn [texts]
                   (let [words (cloud/top-words tr texts 60)]
                     (swap! cloud-cache assoc k words)
                     (dispatch [:cloud-loaded k words])))))))))

;; -- Dispatcher --

(defn run-effects! [next prev ev dispatch]
  (let [tag (first ev)]
    (case tag
      :init-done (do (i18n/set-lang! (get-in next [:settings :lang])) (when (get-in next [:settings :reminder-on]) (apply-reminder! next dispatch)) (save-settings! next) (apply-theme! next) (load-chapter! next dispatch))
      :open-chapter (do (save-settings! next) (load-chapter! next dispatch))
      :open-ref (do (save-settings! next) (load-chapter! next dispatch))
      :search-set (schedule-search! next dispatch)
      :nav (when (= :search (nth ev 1)) (load-cloud! next dispatch))
      :cloud-scope (load-cloud! next dispatch)
      :step-chapter (do (save-settings! next) (load-chapter! next dispatch))
      :set-translation (do (save-settings! next) (load-chapter! next dispatch)
                           (when (= :search (:tab next)) (load-cloud! next dispatch))
                           (when (not= "" (get-in next [:search :query])) (schedule-search! next dispatch)))
      :plan-toggle (let [slot (nth ev 1)
                         k (plan/done-key (model/today-str) slot)]
                     (db/set-plan-done! (model/today-str) (name slot) (contains? (:plan-done next) k)))
      :reminder-on (do (save-settings! next) (apply-reminder! next dispatch))
      :reminder-time (do (save-settings! next) (when (get-in next [:settings :reminder-on]) (apply-reminder! next dispatch)))
      :reminder-denied (save-settings! next)
      :lang-set (do (i18n/set-lang! (get-in next [:settings :lang])) (save-settings! next)
                    (when (get-in next [:settings :reminder-on]) (apply-reminder! next dispatch)))
      :lang-installed (do (i18n/set-lang! (get-in next [:settings :lang])) (save-settings! next)
                          (when (get-in next [:settings :reminder-on]) (apply-reminder! next dispatch)))
      :export (.shareText (aget js/window "dgNative") (t :export) (model/export-markdown next))
      :memo-add (-> (db/insert-card! (model/card-from-selection prev (today)))
                    (.then (fn [_] (db/load-cards)))
                    (.then (fn [cs] (dispatch [:cards-loaded cs]))))
      :review-grade (let [c (first (filter (fn [c] (= (:id c) (nth ev 1))) (:cards next)))]
                      (when c (db/update-card! c)))
      :card-delete (db/delete-card! (nth ev 1))
      :lang-download (download-lang! (nth ev 1) dispatch)
      :set-theme (do (save-settings! next) (apply-theme! next))
      :font-size (save-settings! next)
      :new-entry-from-selection (create-entry! (model/selection-entry next (today)) dispatch)
      :new-entry-quick (create-entry! (model/quick-entry next (today)) dispatch)
      :new-entry (create-entry! (model/blank-entry (today) (nth ev 1)) dispatch)
      :editor-set (schedule-save! next dispatch)
      :close-editor (close-editor! (:editor prev) dispatch)
      :delete-entry (delete-entry! (:editor prev) dispatch)
      nil)))
