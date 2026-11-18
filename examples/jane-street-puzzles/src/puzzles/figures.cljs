(ns puzzles.figures
  (:require [puzzles.math :as math]
            [puzzles.y2024m08 :as tree]
            [puzzles.y2025m07 :as road]))

(defn escape-xml [value]
  (reduce (fn [text [from to]] (.replaceAll text from to))
          (str value)
          [["&" "&amp;"] ["<" "&lt;"] [">" "&gt;"]
           ["\"" "&quot;"] ["'" "&apos;"]]))

(defn- join-text [separator values]
  (apply str (interpose separator values)))

(defn- element [tag attributes content]
  (str "<" tag
       (apply str (map (fn [[key value]]
                         (str " " (name key) "=\"" (escape-xml value) "\""))
                       attributes))
       ">" content "</" tag ">"))

(defn- text-at [x y value]
  (element "text" {:x x :y y} (escape-xml value)))

(defn- number-text [value]
  (str (math/finite value)))

(defn- sample-curve [f lo hi intervals]
  (math/natural intervals)
  (mapv (fn [i]
          (let [a (+ lo (* (- hi lo) (/ i intervals)))]
            [(math/finite a) (math/finite (f a))]))
        (range (inc intervals))))

(defn- x-coordinate [a lo hi]
  (math/finite (+ 80 (* 640 (/ (- a lo) (- hi lo))))))

(defn- y-coordinate [value maximum]
  (math/finite (- 375 (* 300 (/ value maximum)))))

(defn- points-text [samples lo hi maximum]
  (join-text " "
             (map (fn [[a value]]
                    (str (number-text (x-coordinate a lo hi)) ","
                         (number-text (y-coordinate value maximum))))
                  samples)))

(defn- line [x1 y1 x2 y2 attributes]
  (element "line" (merge {:x1 x1 :y1 y1 :x2 x2 :y2 y2} attributes) ""))

(defn- axes [lo hi maximum y-label]
  (str (line 80 75 80 375 {:stroke "#334155"})
       (line 80 375 720 375 {:stroke "#334155"})
       (apply str
              (map (fn [i]
                     (let [a (+ lo (* (- hi lo) (/ i 4)))
                           value (* maximum (/ i 4))
                           x (x-coordinate a lo hi)
                           y (y-coordinate value maximum)]
                       (str (line x 375 x 381 {:stroke "#334155"})
                            (element "text" {:x x :y 400 :text-anchor "middle"}
                                     (escape-xml (.toFixed a 3)))
                            (line 74 y 80 y {:stroke "#334155"})
                            (element "text" {:x 68 :y (+ y 4) :text-anchor "end"}
                                     (escape-xml (.toFixed value 4))))))
                   (range 5)))
       (text-at 390 425 "a")
       (text-at 80 60 y-label)))

(defn- curve [samples lo hi maximum]
  (element "polyline"
           {:id "curve" :fill "none" :stroke "#0369a1" :stroke-width 2
            :data-sample-count (count samples) :data-a-min lo :data-a-max hi
            :data-y-min 0 :data-y-max maximum
            :points (points-text samples lo hi maximum)}
           ""))

(defn- marker [a value lo hi maximum]
  (element "circle"
           {:id "critical-point" :cx (x-coordinate a lo hi)
            :cy (y-coordinate value maximum) :r 5 :fill "#be123c"
            :data-a (number-text a) :data-value (number-text value)}
           (element "title" {} (escape-xml (str "a=" a ", value=" value)))))

(defn- legend [label a value]
  (str (line 80 450 110 450 {:stroke "#0369a1" :stroke-width 2})
       (text-at 120 454 label)
       (element "circle" {:cx 355 :cy 450 :r 5 :fill "#be123c"} "")
       (text-at 370 454 (str "Critical: a=" (.toFixed a 6)
                            ", y=" (.toFixed value 6)))))

(defn- svg [title samples a value y-label curve-label detail reference]
  (let [lo (first (first samples))
        hi (first (last samples))
        maximum (* 1.1 (apply max value (map second samples)))
        reference-line (when reference
                         (line 80 (y-coordinate reference maximum)
                               720 (y-coordinate reference maximum)
                               {:stroke "#64748b" :stroke-dasharray "5 4"}))]
    (str "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
         (element "svg" {:xmlns "http://www.w3.org/2000/svg" :viewBox "0 0 760 500"
                         :role "img" :aria-labelledby "figure-title"}
                  (str (element "title" {:id "figure-title"} (escape-xml title))
                       (element "rect" {:width 760 :height 500 :fill "white"} "")
                       (element "g" {:font-family "sans-serif" :font-size 12 :fill "#0f172a"}
                                (str (text-at 80 30 title)
                                     (axes lo hi maximum y-label)
                                     reference-line
                                     (curve samples lo hi maximum)
                                     (marker a value lo hi maximum)
                                     (legend curve-label a value)
                                     (text-at 80 483 detail)))))
         "\n")))

(defn render
  "Return filename-to-SVG texts for bounded solver-backed charts, without I/O."
  []
  (let [tree-result (tree/solve)
        road-result (road/solve)
        tree-samples (sample-curve #(js/Math.pow (tree/q-of-a %) (/ 1 3)) 0.01 1 200)
        road-samples (sample-curve road/loss 1 2 200)]
    {"tree-critical.svg"
     (svg "Tree triage: p(a) & minimum at a=8/9, p=(27/32)^(1/3)" tree-samples
          (:a tree-result) (:answer tree-result) "p(a)"
          "p(a) = q(a)^(1/3)"
          "Shown: 0.01 <= a <= 1; a→0: p→∞. Dashed: p=1; p>1 is infeasible." 1)
     "highway-loss.svg"
     (svg "Robot road trip: loss & optimal threshold" road-samples
          (:answer road-result) (:loss road-result) "Encounter-weighted loss"
          "Loss from road/loss"
          "Full threshold domain: 1 <= a <= 2. Marker: road/solve optimum." nil)}))
