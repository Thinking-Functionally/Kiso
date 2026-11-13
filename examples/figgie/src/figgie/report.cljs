(ns figgie.report)

(defn- object? [value]
  (and (some? value) (= "object" (js/typeof value)) (not (js/Array.isArray value))))

(defn- metrics-map? [value]
  (or (nil? value)
      (and (object? value) (.every (js/Object.values value) object?))))

(defn- valid-horizon? [horizon]
  (and (object? horizon)
       (= "string" (js/typeof (.-label horizon)))
       (metrics-map? (.-holdoutVariants horizon))
       (metrics-map? (.-holdoutUncertainty horizon))))

(defn parse-report [text]
  (let [report (js/JSON.parse text)]
    (when (and (object? report) (= 1 (.-formatVersion report)))
      (throw (js/Error. "formatVersion: 1 舊版報告已不支援；請使用 forecast.json（formatVersion: 2）。")))
    (when-not (and (object? report) (= 2 (.-formatVersion report))
                   (object? (.-dataset report)) (js/Array.isArray (.-horizons report)))
      (throw (js/Error. "需要 formatVersion: 2、dataset 及 horizons 的預測報告（forecast.json）。")))
    (when-not (.every (.-horizons report) valid-horizon?)
      (throw (js/Error. "每個 horizon 都需要 label，以及有效的 holdoutVariants／holdoutUncertainty 物件。")))
    report))

(defn upload-report [event success failure]
  (let [input (.-target event)
        files (when input (.-files input))
        file (when files (aget files 0))]
    (if-not file
      (js/Promise.resolve)
      (-> (js/Promise.resolve)
          (.then (fn []
                   (when (> (.-size file) (* 20 1024 1024))
                     (throw (js/Error. "檔案超過 20 MB。")))
                   (.text file)))
          (.then (fn [text] (success (parse-report text))))
          (.catch (fn [error] (failure (str "未能載入：" (.-message error)))))
          (.finally (fn [] (set! (.-value input) "")))))))
