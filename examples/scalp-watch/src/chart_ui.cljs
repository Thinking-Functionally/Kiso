(ns scalp-watch.chart-ui
  (:require [clojure.string :as string]
            [scalp-watch.chart :as chart]))

(def svg-ns "http://www.w3.org/2000/svg")

(defn svg-node [tag attrs & [text]]
  (let [node (js/document.createElementNS svg-ns tag)]
    (doseq [[key value] attrs]
      (.setAttribute node (name key) (str value)))
    (when (some? text)
      (set! (.-textContent node) (str text)))
    node))

(defn append! [parent tag attrs & [text]]
  (let [node (svg-node tag attrs text)]
    (.appendChild parent node)
    node))

(defn chart-price-y [model price]
  (+ 20
     (* 0.67
        (if (= (:priceMax model) (:priceMin model))
          280
          (* (/ (- (:priceMax model) price)
                (- (:priceMax model) (:priceMin model)))
             560)))))

(defn line-points [points y-fn]
  (string/join " "
               (map (fn [{:keys [x] :as point}]
                      (str x "," (y-fn point)))
                    points)))

(defn render! [symbol bars analysis]
  (let [svg (js/document.getElementById "chart-svg")
        drawer (js/document.getElementById "candidate-chart")
        symbol-node (js/document.getElementById "chart-symbol")
        status-node (js/document.getElementById "chart-status")
        model (chart/chart-model {:symbol symbol
                                  :bars bars
                                  :range (:range analysis)
                                  :signal (:signal (last (:positions analysis)))})
        points (:points model)
        vwap (:vwap model)
        macd (:macd model)
        macd-values (mapcat (fn [item] [(:macd item) (:signal item)]) macd)
        macd-low (if (seq macd-values) (min 0 (reduce min macd-values)) 0)
        macd-high (if (seq macd-values) (max 0 (reduce max macd-values)) 1)
        macd-range (if (= macd-high macd-low) 1 (- macd-high macd-low))
        macd-y (fn [value]
                 (+ 570 (* (/ (- macd-high value) macd-range) 135)))
        latest (:latest model)]
    (.replaceChildren svg)
    (append! svg "rect" {:x 0 :y 0 :width 1000 :height 760 :fill "#070a08"})
    (doseq [y [20 115 210 305 395]]
      (append! svg "line" {:x1 0 :y1 y :x2 1000 :y2 y
                           :stroke "#1a2921" :stroke-width 1}))
    (append! svg "line" {:x1 0 :y1 520 :x2 1000 :y2 520
                         :stroke "#26382e" :stroke-width 1})
    (append! svg "line" {:x1 0 :y1 550 :x2 1000 :y2 550
                         :stroke "#26382e" :stroke-width 1})
    (when (seq points)
      (append! svg "polyline"
               {:points (line-points points #(+ 20 (* 0.67 (:y %))))
                :fill "none" :stroke "#67b7ff" :stroke-width 2.5}))
    (when (seq vwap)
      (append! svg "polyline"
               {:points (line-points vwap #(+ 20 (* 0.67 (:y %))))
                :fill "none" :stroke "#e3ae52" :stroke-width 2}))
    (doseq [bar (:volume model)]
      (append! svg "rect"
               {:x (- (:x bar) 3)
                :y (- 520 (* (:height bar) 90))
                :width 5
                :height (* (:height bar) 90)
                :fill (if (:positive bar) "#3c9e70" "#bd5c59")
                :opacity 0.7}))
    (doseq [[key color] [[:orh "#62c98f"] [:orl "#c96868"]
                         [:entry "#67b7ff"] [:stop "#ef746d"]
                         [:target "#72d59d"]]]
      (when-let [price (get (:levels model) key)]
        (let [y (chart-price-y model price)]
          (append! svg "line"
                   {:x1 0 :y1 y :x2 1000 :y2 y
                    :stroke color :stroke-width 1.5
                    :stroke-dasharray
                    (if (contains? #{:entry :stop :target} key) "6 5" "0")})
          (append! svg "text" {:x 8 :y (- y 5) :fill color :font-size 11}
                   (str (string/upper-case (name key)) " "
                        (.toFixed (js/Number. price) 2))))))
    (when (seq macd)
      (let [zero-y (macd-y 0)]
        (append! svg "line" {:x1 0 :y1 zero-y :x2 1000 :y2 zero-y
                             :stroke "#55665d" :stroke-width 1})
        (doseq [item macd]
          (let [hist-y (macd-y (:histogram item))]
            (append! svg "rect"
                     {:x (- (:x item) 2)
                      :y (min zero-y hist-y)
                      :width 4
                      :height (max 1 (js/Math.abs (- zero-y hist-y)))
                      :fill (if (>= (:histogram item) 0) "#3c9e70" "#bd5c59")
                      :opacity 0.8})))
        (append! svg "polyline"
                 {:points (line-points macd #(macd-y (:macd %)))
                  :fill "none" :stroke "#d889f2" :stroke-width 1.8})
        (append! svg "polyline"
                 {:points (line-points macd #(macd-y (:signal %)))
                  :fill "none" :stroke "#e5b75c" :stroke-width 1.5})))
    (append! svg "text" {:x 820 :y 28 :fill "#9fb2a7" :font-size 12}
             (if latest
               (str "LAST " (.toFixed (js/Number. (:close latest)) 2)
                    "  " (or (:time latest) ""))
               "NO DATA"))
    (set! (.-textContent symbol-node) symbol)
    (set! (.-textContent status-node)
          (str "Live 1m / " (count points) " bars / "
               (.toLocaleTimeString (js/Date.) "en-GB"
                                    #js {:hour "2-digit" :minute "2-digit"
                                         :second "2-digit"})))
    (.setAttribute drawer "aria-hidden" "false")))
