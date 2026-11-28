(ns ife.save)

(defn save! [prefix slot {:keys [seed journal tick]}]
  (let [value (js/Object.)
        entries (js/Array. (count journal))]
    (dotimes [index (count journal)]
      (aset entries index (nth journal index)))
    (set! (.-v value) 1)
    (set! (.-seed value) seed)
    (set! (.-tick value) tick)
    (set! (.-journal value) entries)
    (.setItem js/localStorage (str prefix slot) (.stringify js/JSON value))))

(defn load [prefix slot]
  (let [raw (.getItem js/localStorage (str prefix slot))]
    (when raw
      (let [value (.parse js/JSON raw)]
        {:seed (.-seed value)
         :tick (.-tick value)
         :journal (into [] (.-journal value))}))))

(defn slots [prefix]
  (filter (fn [key] (.startsWith key prefix))
          (into [] (.keys js/Object js/localStorage))))
