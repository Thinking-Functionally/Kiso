(ns stats.plot
  (:require [stats.data :as data]))

;; A plot is data: {:width :height :title :x-label :y-label :layers [...]}.
;; render-svg is the only function that knows about SVG.

(defn- fail [message]
  (throw (ex-info message {})))

(defn- finite? [v]
  (and (number? v) (js/Number.isFinite v)))

(defn- numeric-column [ds column-name]
  (let [values (data/column ds column-name)]
    (when-not (every? (fn [v] (or (nil? v) (number? v))) values)
      (fail (str (data/label column-name) " must be numeric")))
    values))

(defn scatter
  "Scatter plot of two numeric columns. Points with NA or non-finite values are
  left out. Options: :title :x-label :y-label :width :height."
  ([ds x y] (scatter ds x y {}))
  ([ds x y options]
   (let [points (filterv (fn [p] (and (finite? (first p)) (finite? (second p))))
                         (map vector (numeric-column ds x) (numeric-column ds y)))]
     (when (empty? points)
       (fail "no points to plot"))
     (merge {:width 640
             :height 420
             :title ""
             :x-label (data/label x)
             :y-label (data/label y)}
            options
            {:x x
             :y y
             :layers [{:type :points :data points}]}))))

(defn add-fit
  "Add the regression line of a model with one numeric predictor, matching the
  plot's x and y columns."
  [plot model]
  (let [coefficients (:coefficients model)
        intercept? (:intercept model)
        slope (last coefficients)]
    (when-not (and (= (:terms model) [(:x plot)])
                   (= (:response model) (:y plot))
                   (= (:term slope) (data/label (:x plot))))
      (fail "add-fit needs a model of the plotted columns with one numeric predictor"))
    (assoc plot :layers
           (conj (:layers plot)
                 {:type :line
                  :intercept (if intercept? (:estimate (first coefficients)) 0)
                  :slope (:estimate slope)}))))

(defn ticks
  "About five round values within [low, high]."
  [low high]
  (let [raw (/ (- high low) 5)
        magnitude (js/Math.pow 10 (js/Math.floor (js/Math.log10 raw)))
        scaled (/ raw magnitude)
        step (* magnitude (cond (<= scaled 1) 1 (<= scaled 2) 2 (<= scaled 5) 5 :else 10))]
    (loop [i (js/Math.ceil (- (/ low step) 1e-9))
           out []]
      (if (<= (* i step) (+ high (* step 1e-9)))
        ;; + 0 turns -0 into 0; toPrecision drops floating-point noise
        (recur (inc i) (conj out (+ 0 (js/Number (.toPrecision (* i step) 12)))))
        out))))

;; ---- SVG ----

(defn- replace-all [s target replacement]
  (.join (.split s target) replacement))

(defn- escape [text]
  (-> (str text)
      (replace-all "&" "&amp;")
      (replace-all "<" "&lt;")
      (replace-all ">" "&gt;")
      (replace-all "\"" "&quot;")))

(defn- domain
  "Range of values, padded by 4% on each side; never empty."
  [values]
  (let [low (reduce (fn [a b] (js/Math.min a b)) (first values) values)
        high (reduce (fn [a b] (js/Math.max a b)) (first values) values)
        pad (if (= low high)
              (max 1 (* 0.04 (js/Math.abs low)))
              (* 0.04 (- high low)))]
    [(- low pad) (+ high pad)]))

(defn- scale [[low high] from to]
  (fn [v]
    (+ from (* (- to from) (/ (- v low) (- high low))))))

(defn- px [v]
  (.toFixed v 2))

(defn- svg-text [x y anchor extra content]
  (str "<text x=\"" (px x) "\" y=\"" (px y) "\" text-anchor=\"" anchor "\"" extra ">"
       (escape content) "</text>"))

(defn- svg-line [x1 y1 x2 y2 stroke]
  (str "<line x1=\"" (px x1) "\" y1=\"" (px y1) "\" x2=\"" (px x2) "\" y2=\"" (px y2)
       "\" stroke=\"" stroke "\"/>"))

(defn render-svg
  "Render a plot as an SVG string."
  [plot]
  (let [{:keys [width height title x-label y-label layers]} plot
        points (:data (first layers))
        left 60
        right (- width 20)
        top 36
        bottom (- height 50)
        x-domain (domain (vec (map first points)))
        y-domain (domain (vec (map second points)))
        sx (scale x-domain left right)
        sy (scale y-domain bottom top)
        x-axis (map (fn [t]
                      (str (svg-line (sx t) bottom (sx t) (+ bottom 5) "currentColor")
                           (svg-text (sx t) (+ bottom 20) "middle" "" t)))
                    (ticks (first x-domain) (second x-domain)))
        y-axis (map (fn [t]
                      (str (svg-line (- left 5) (sy t) left (sy t) "currentColor")
                           (svg-text (- left 9) (+ (sy t) 4) "end" "" t)))
                    (ticks (first y-domain) (second y-domain)))
        marks (map (fn [layer]
                     (if (= (:type layer) :points)
                       (apply str (map (fn [[x y]]
                                         (str "<circle cx=\"" (px (sx x)) "\" cy=\"" (px (sy y))
                                              "\" r=\"3.5\" fill=\"#2563eb\"/>"))
                                       (:data layer)))
                       (let [[x1 x2] x-domain
                             at (fn [x] (+ (:intercept layer) (* (:slope layer) x)))]
                         (str "<g clip-path=\"url(#plot-area)\">"
                              (svg-line (sx x1) (sy (at x1)) (sx x2) (sy (at x2)) "#dc2626")
                              "</g>"))))
                   layers)]
    (str "<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"" width "\" height=\"" height
         "\" viewBox=\"0 0 " width " " height "\" font-family=\"sans-serif\" font-size=\"12\">"
         "<defs><clipPath id=\"plot-area\"><rect x=\"" left "\" y=\"" top "\" width=\"" (- right left)
         "\" height=\"" (- bottom top) "\"/></clipPath></defs>"
         (svg-line left bottom right bottom "currentColor")
         (svg-line left top left bottom "currentColor")
         (apply str x-axis)
         (apply str y-axis)
         (apply str marks)
         (svg-text (/ (+ left right) 2) 22 "middle" " font-size=\"15\"" title)
         (svg-text (/ (+ left right) 2) (- height 10) "middle" "" x-label)
         (svg-text 16 (/ (+ top bottom) 2) "middle"
                   (str " transform=\"rotate(-90 16 " (/ (+ top bottom) 2) ")\"") y-label)
         "</svg>")))
