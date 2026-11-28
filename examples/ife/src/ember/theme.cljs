(ns ember.theme)

(def palette
  {:black [4 6 5]
   :dim [24 38 28]
   :wood [86 54 30]
   :wood-hi [122 78 44]
   :ember [255 110 30]
   :flame [255 210 95]
   :green [80 235 120]
   :sky [8 12 24]
   :moon [210 222 245]
   :fog [46 64 56]
   :stone [64 70 76]
   :stone-hi [92 100 108]
   :gold [240 208 88]})

(def bayer [0 8 2 10 12 4 14 6 3 11 1 9 15 7 13 5])

(def sprites
  {:stranger ["...####..."
              "..######.."
              "...####..."
              "..######.."
              ".########."
              ".##.##.##."
              "..##..##.."
              "..##..##.."]
   :rope ["###.."
          "#..#."
          ".#.#."
          "..##."
          ".##.."
          "#...."]
   :coin [".###."
          "#####"
          "#####"
          ".###."]
   :eyes ["##....##"]})

(def item-positions
  {:rope [188 122] :coin [126 134]})

(declare pixel!)

(defn fill-rect! [data width height x y rect-width rect-height colour]
  (dotimes [offset-y rect-height]
    (dotimes [offset-x rect-width]
      (pixel! data width height (+ x offset-x) (+ y offset-y) colour))))

(defn fill-background! [data width height top bottom]
  (dotimes [y height]
    (let [mix (/ y (max 1 (dec height)))
          colour (mapv (fn [a b] (js/Math.round (+ a (* (- b a) mix))))
                       top bottom)]
      (fill-rect! data width height 0 y width 1 colour))))

(defn horizontal-line! [data width height x y line-width colour]
  (fill-rect! data width height x y line-width 1 colour))

(defn bayer-at [x y]
  (/ (nth bayer (+ (mod x 4) (* 4 (mod y 4)))) 16))

(defn pixel! [data width height x y colour]
  (when (and (>= x 0) (< x width) (>= y 0) (< y height))
    (let [index (* 4 (+ x (* y width)))]
      (aset data index (nth colour 0))
      (aset data (+ index 1) (nth colour 1))
      (aset data (+ index 2) (nth colour 2))
      (aset data (+ index 3) 255))))

(defn dither-rect! [data width height x y rect-width rect-height c1 c2 amount]
  (dotimes [dy rect-height]
    (dotimes [dx rect-width]
      (let [px (+ x dx)
            py (+ y dy)]
        (when (< (bayer-at px py) amount)
          (pixel! data width height px py c2))))))

(defn glow-ellipse! [data width height cx cy rx ry colour peak]
  (let [x0 (max 0 (js/Math.floor (- cx rx)))
        x1 (min width (js/Math.ceil (+ cx rx)))
        y0 (max 0 (js/Math.floor (- cy ry)))
        y1 (min height (js/Math.ceil (+ cy ry)))]
    (loop [y y0]
      (when (< y y1)
        (let [dy (/ (- y cy) ry)]
          (loop [x x0]
            (when (< x x1)
              (let [dx (/ (- x cx) rx)
                    dist (js/Math.sqrt (+ (* dx dx) (* dy dy)))]
                (when (< dist 1)
                  (let [falloff (* peak (- 1 dist) (- 1 dist))]
                    (when (< (bayer-at x y) falloff)
                      (pixel! data width height x y colour)))))
              (recur (inc x)))))
        (recur (inc y))))))

(defn sprite! [data width height offset-x offset-y rows colour]
  (dotimes [y (count rows)]
    (let [row (nth rows y)]
      (dotimes [x (.-length row)]
        (when (= (.charAt row x) "#")
          (pixel! data width height (+ offset-x x) (+ offset-y y) colour))))))

(defn draw-hut [data width height state time]
  (let [fire (:fire state)
        glow (if (> fire 0) (/ fire 4) 0)
        fire-x 172
        fire-y 114
        floor-y 118
        flick (mod (js/Math.floor (/ time 85)) 4)]
    ;; Back wall & floorboards
    (fill-background! data width height [10 14 11] [26 24 18])
    (dotimes [row 9]
      (horizontal-line! data width height 0 (+ 10 (* row 12)) width
                        (if (even? row) [24 22 17] [20 18 14])))
    (dotimes [col 6]
      (fill-rect! data width height (+ 14 (* col 44)) 0 2 floor-y [12 14 11]))
    (fill-rect! data width height 0 floor-y width (- height floor-y) [18 14 10])
    (horizontal-line! data width height 0 floor-y width [54 44 30])
    (dotimes [plank 6]
      (horizontal-line! data width height 0 (+ floor-y 7 (* plank 7)) width [12 9 6]))

    ;; Moonlit paned window on the left
    (fill-rect! data width height 26 26 42 44 [6 8 7])
    (fill-rect! data width height 29 29 36 38 [18 28 46])
    (dither-rect! data width height 29 29 36 22 [18 28 46] [52 74 112] 0.45)
    (pixel! data width height 36 35 (:moon palette))
    (pixel! data width height 54 39 (:moon palette))
    (fill-rect! data width height 46 29 2 38 [14 16 14])
    (fill-rect! data width height 29 47 36 2 [14 16 14])
    ;; Moonlight shaft on floor
    (glow-ellipse! data width height 64 (+ floor-y 18) 46 14 [56 76 112] 0.42)

    ;; Stone hearth & chimney on the right
    (fill-rect! data width height 146 6 52 (- floor-y 6) [36 39 42])
    (fill-rect! data width height 144 4 56 4 [64 68 72])
    (fill-rect! data width height 142 52 60 4 [80 62 40])
    (fill-rect! data width height 154 78 36 40 [8 7 6])
    (fill-rect! data width height 146 floor-y 52 4 [54 58 62])
    ;; Logs in firebox
    (fill-rect! data width height 161 (- floor-y 5) 22 4 (:wood palette))
    (fill-rect! data width height 164 (- floor-y 7) 16 3 (:wood-hi palette))

    ;; Warm firelight glow across room
    (when (> fire 0)
      (glow-ellipse! data width height fire-x (- fire-y 6)
                     (+ 48 (* fire 24)) (+ 36 (* fire 16))
                     [132 68 24] (+ 0.25 (* glow 0.55)))
      (glow-ellipse! data width height fire-x (+ floor-y 6)
                     (+ 36 (* fire 14)) 18
                     [190 100 32] (+ 0.2 (* glow 0.45)))
      ;; Flames
      (dotimes [i (* fire 4)]
        (let [fx (+ fire-x -8 (mod (* i 5) 17))
              fh (+ 5 (mod (+ i flick) (+ 4 (* fire 3))))]
          (dotimes [k fh]
            (pixel! data width height fx (- fire-y k)
                    (cond
                      (< k 3) (:flame palette)
                      (< k 7) (:ember palette)
                      :else [200 60 15]))))))

    ;; Stranger silhouette beside the fire
    (when (get-in state [:flags :stranger])
      (let [stranger-col (if (get-in state [:flags :builder])
                           [130 98 68]
                           [68 78 72])]
        (sprite! data width height 116 (- floor-y 12) (:stranger sprites) stranger-col)))))

(defn draw-forest [data width height _state time]
  (let [mist-shift (mod (js/Math.floor (/ time 200)) 16)
        horizon 108]
    (fill-background! data width height [7 12 24] [20 34 32])
    ;; Stars
    (dotimes [i 24]
      (let [sx (mod (* i 53) width)
            sy (mod (* i 29) 72)]
        (when (> (js/Math.sin (+ (* time 0.002) i)) -0.2)
          (pixel! data width height sx sy (:moon palette)))))
    ;; Crescent moon + dithered halo
    (glow-ellipse! data width height 198 28 28 24 [64 84 126] 0.45)
    (fill-rect! data width height 193 22 10 10 (:moon palette))
    (fill-rect! data width height 196 20 8 8 [10 16 30])
    ;; Pine silhouettes
    (doseq [[x h] [[8 62] [34 78] [62 56] [94 74] [138 66] [174 82] [216 70] [240 60]]]
      (fill-rect! data width height (+ x 7) (- horizon h) 4 h [14 26 18])
      (fill-rect! data width height x (- horizon h -6) 18 16 [9 19 13])
      (fill-rect! data width height (- x 5) (- horizon h -20) 28 18 [9 19 13]))
    ;; Ground & clearing path
    (fill-rect! data width height 0 horizon width (- height horizon) [14 26 16])
    (horizontal-line! data width height 0 horizon width [42 66 40])
    (dither-rect! data width height 64 (+ horizon 10) 128 36 [14 26 16] [34 52 34] 0.4)
    ;; Drifting mist
    (dotimes [i 8]
      (horizontal-line! data width height
                        (mod (+ mist-shift (* i 34)) width)
                        (+ 88 (mod (* i 7) 18)) 24 (:fog palette)))))

(defn draw-well [data width height state time]
  (draw-forest data width height state time)
  ;; Stone well curb & wooden frame
  (fill-rect! data width height 92 98 72 28 (:stone palette))
  (fill-rect! data width height 96 94 64 6 (:stone-hi palette))
  (fill-rect! data width height 102 102 52 14 [4 6 6])
  (fill-rect! data width height 96 64 4 32 (:wood palette))
  (fill-rect! data width height 156 64 4 32 (:wood palette))
  (fill-rect! data width height 94 62 68 4 (:wood-hi palette))
  (when (get-in state [:flags :rope-tied])
    (fill-rect! data width height 127 66 3 48 (:gold palette))))

(defn draw-dark [data width height _state time]
  (fill-rect! data width height 0 0 width height (:black palette))
  (when (> (mod (js/Math.floor (/ time 700)) 5) 0)
    (sprite! data width height
             (+ 118 (js/Math.floor (* 12 (js/Math.sin (* time 0.0005)))))
             76
             (:eyes sprites)
             (:green palette))))

(defn draw-cave [data width height _state time]
  (fill-background! data width height [4 8 10] [18 28 30])
  (fill-rect! data width height 0 0 28 height [3 5 6])
  (fill-rect! data width height (- width 28) 0 28 height [3 5 6])
  (fill-rect! data width height 28 0 36 22 [3 5 6])
  (fill-rect! data width height (- width 64) 0 36 22 [3 5 6])
  ;; Cave floor & underground pool
  (fill-rect! data width height 0 124 width 36 [12 20 22])
  (fill-rect! data width height 76 128 104 16 [16 44 52])
  (horizontal-line! data width height 76 128 104 [70 128 140])
  (glow-ellipse! data width height 128 134 42 14 [56 108 118] 0.35)
  ;; Dripping water
  (pixel! data width height 162 (+ 22 (mod (js/Math.floor (/ time 65)) 102)) (:moon palette)))

(defn draw-items [data width height story state]
  (doseq [[id location] (:items state)]
    (let [sprite-name (get-in story [:items id :sprite])
          position (get item-positions id)]
      (when (and sprite-name position (= location (:room state)))
        (sprite! data width height
                 (nth position 0) (nth position 1)
                 (get sprites sprite-name)
                 (if (= sprite-name :coin)
                   (:gold palette)
                   (:wood-hi palette)))))))

(def renderers
  {:hut draw-hut
   :clearing draw-forest
   :path draw-forest
   :well draw-well
   :well-bottom draw-cave
   :dark draw-dark})

(def theme
  {:width 256
   :height 160
   :frame-ms 66
   :renderers renderers
   :after-render draw-items})
