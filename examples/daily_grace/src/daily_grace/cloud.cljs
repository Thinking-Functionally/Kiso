(ns daily-grace.cloud)

;; Word-frequency counting for the Search tab's word cloud.
;; English: whole words minus stop words. Chinese (no spaces): two-character pairs.

(def stop-en
  (set (vec (.split "the and of to in that he his a i is shall unto for him thou thee thy they them their with be not but my me it as was all which have are will from by was were this said ye you your we our us on at or an then there when who what unto upon also had has hath do doth did come came out up so if no one man into than these those her she more may yet now shalt art am been being before after over every ones set let go thus according against among any away because bring brought down even forth give great made make neither nor pass say saying should sons thereof therefore thine things took two went whom hast saith day days behold take took unto" " "))))

(def stop-zh
  (set (vec (.split "的 了 不 是 我 你 他 她 它 們 在 有 和 就 都 也 說 要 到 這 那 之 與 為 以 上 中 對 但 若 因 其 又 把 被 從 並 而 或 乃 必 所 將 卻 使 請 我們 你們 他們" " "))))

(defn- bump! [counts w]
  (aset counts w (inc (or (aget counts w) 0))))

(defn- count-en! [counts text]
  (let [ws (.match (.toLowerCase text) (js/RegExp. "[a-z']+" "g"))]
    (when ws
      (doseq [w (vec ws)]
        (when (and (> (count w) 2) (not (contains? stop-en w)))
          (bump! counts w))))))

(defn- count-zh! [counts text]
  (let [runs (.match text (js/RegExp. "[\\u4e00-\\u9fff]{2,}" "g"))]
    (when runs
      (doseq [run (vec runs)]
        (dotimes [i (dec (count run))]
          (let [a (subs run i (inc i))
                b (subs run (inc i) (+ i 2))]
            (when (not (or (contains? stop-zh a) (contains? stop-zh b)))
              (bump! counts (str a b)))))))))

(defn top-words [translation texts n]
  (let [counts (js-obj)
        zh? (= translation "cuv")]
    (doseq [t texts]
      (if zh? (count-zh! counts t) (count-en! counts t)))
    (let [pairs (vec (map (fn [k] [k (aget counts k)]) (js/Object.keys counts)))]
      (vec (take n (sort-by (fn [p] (- (nth p 1))) pairs))))))
