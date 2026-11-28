(ns ife.validate
  (:require [ife.automap :as automap]))

(defn problems [story]
  (let [rooms (:rooms story)
        positions (automap/layout story)
        required-messages
        [:help :save-loaded :save-done :clue-empty :undo-empty :undo-done
         :dark-warning :item-present :where :no-exit :item-missing :too-dark
         :item-not-here :item-taken :item-dropped :item-not-carried
         :inventory-empty :inventory-title :inventory-item :cooling
         :action-failed :unknown-command :no-effect]
        duplicates
        (filter (fn [[_ room-ids]] (> (count room-ids) 1))
                (group-by (fn [room] (str (get positions room)))
                          (keys positions)))]
    (concat
     (for [[id room] rooms
           [direction target] (:exits room)
           :when (nil? (get rooms target))]
       (str id " 出口 " direction " 指去唔存在嘅 " target))
     (for [[id room] rooms
           :when (nil? (:clue room))]
       (str id " 冇 :clue"))
     (for [[id _] rooms
           :when (nil? (get positions id))]
       (str id " 由起點行唔到"))
     (for [key required-messages
           :when (nil? (get-in story [:messages key]))]
       (str "故事缺少訊息 " key))
     (for [action (:actions story)
           :when (and (:button action)
                      (not (some (fn [[_ verb]] (= verb (:verb action)))
                                 (:verbs story))))]
       (str "按鈕 " (:id action) " 嘅動詞冇指令"))
     (for [[_ room-ids] duplicates]
       (str "地圖座標撞咗：" room-ids)))))
