(ns scalp-watch.chart)

(defn finite-number? [value]
  (and (number? value)
       (= value value)
       (not (= value js/Infinity))
       (not (= value (- 0 js/Infinity)))))

(defn ema [values period]
  (let [alpha (/ 2 (+ period 1))]
    (:output
     (reduce (fn [{:keys [previous output]} value]
               (let [next-value (if previous
                                  (+ (* value alpha) (* previous (- 1 alpha)))
                                  value)]
                 {:previous next-value :output (conj output next-value)}))
             {:previous nil :output []}
             values))))

(defn enrich [bars]
  (:output
   (reduce (fn [{:keys [pv total-volume output]} bar]
             (let [volume (get bar :volume 0)
                   close (get bar :close 0)
                   typical (/ (+ (get bar :high close)
                                 (get bar :low close)
                                 close)
                              3)
                   next-pv (+ pv (* typical volume))
                   next-volume (+ total-volume volume)]
               {:pv next-pv
                :total-volume next-volume
                :output (conj output
                              (assoc bar :vwap
                                     (if (> next-volume 0)
                                       (/ next-pv next-volume)
                                       close)))}))
           {:pv 0 :total-volume 0 :output []}
           bars)))

(defn scale-y [value low high top bottom]
  (if (= high low)
    (/ (+ top bottom) 2)
    (+ top (* (/ (- high value) (- high low)) (- bottom top)))))

(defn chart-model [input]
  (let [bars (vec (filter #(and (>= (get % :minute 0) 570)
                                (< (get % :minute 0) 960))
                          (get input :bars [])))
        enriched (enrich bars)
        signal (get input :signal {})
        rng (get input :range {})
        closes (mapv :close enriched)
        macd-fast (ema closes 12)
        macd-slow (ema closes 26)
        macd (mapv - macd-fast macd-slow)
        signal-line (ema macd 9)
        histogram (mapv - macd signal-line)
        candidate-prices (concat closes
                                 (mapv :vwap enriched)
                                 (filter finite-number?
                                         [(:orh rng) (:orl rng)
                                          (:price signal) (:stop signal) (:target signal)]))
        low (if (empty? candidate-prices) 0 (reduce min candidate-prices))
        high (if (empty? candidate-prices) 1 (reduce max candidate-prices))
        spread (if (= high low) 1 (- high low))
        padded-low (- low (* spread 0.08))
        padded-high (+ high (* spread 0.08))
        max-volume (if (empty? enriched)
                     1
                     (max 1 (reduce max (map #(get % :volume 0) enriched))))
        count-value (count enriched)
        x (fn [index]
            (if (<= count-value 1)
              500
              (* 1000 (/ index (dec count-value)))))]
    {:symbol (get input :symbol "")
     :priceMin padded-low
     :priceMax padded-high
     :points (vec (map-indexed
                   (fn [index bar]
                     {:x (x index)
                      :y (scale-y (:close bar) padded-low padded-high 0 560)
                      :close (:close bar)
                      :minute (:minute bar)
                      :time (:time bar)})
                   enriched))
     :vwap (vec (map-indexed
                 (fn [index bar]
                   {:x (x index)
                    :y (scale-y (:vwap bar) padded-low padded-high 0 560)})
                 enriched))
     :volume (vec (map-indexed
                   (fn [index bar]
                     {:x (x index)
                      :height (/ (get bar :volume 0) max-volume)
                      :positive (>= (:close bar) (get bar :open (:close bar)))})
                   enriched))
     :macd (vec (map-indexed
                 (fn [index value]
                   {:x (x index)
                    :macd value
                    :signal (get signal-line index value)
                    :histogram (get histogram index 0)})
                 macd))
     :levels {:orh (:orh rng)
              :orl (:orl rng)
              :entry (:price signal)
              :stop (:stop signal)
              :target (:target signal)}
     :latest (last enriched)}))

(defn model-json [text]
  (js/JSON.stringify
   (clj->js (chart-model
             (js->clj (js/JSON.parse text) :keywordize-keys true)))))
