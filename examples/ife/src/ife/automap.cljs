(ns ife.automap
  (:require [ife.engine :as e]))

(defn- v+ [a b]
  (mapv + a b))

(defn layout [story]
  (loop [queue [[(:start story) [0 0 0]]]
         positions {}]
    (if (empty? queue)
      positions
      (let [[room xyz] (first queue)
            rest-queue (vec (rest queue))]
        (if (get positions room)
          (recur rest-queue positions)
          (let [nexts (map (fn [[direction to]]
                             [to (v+ xyz (get-in story [:dirs direction]))])
                           (get-in story [:rooms room :exits]))]
            (recur (into rest-queue nexts) (assoc positions room xyz))))))))

(def cell 44)

(defn view [story s]
  (let [positions (layout story)
        floor (nth (get positions (:room s)) 2)
        on-floor? (fn [room]
                    (= floor (nth (get positions room) 2)))
        visited (filter on-floor? (keys (:visited s)))
        edges
        (mapcat
         (fn [room]
           (map
            (fn [[direction to]]
              (let [[x y] (get positions room)
                    [x2 y2] (get positions to)
                    known (get-in s [:visited to])
                    tried (get-in s [:tried (e/exit-key room direction)])
                    ratio (if known 1 0.45)]
                (if (or (= direction :up) (= direction :down))
                  [:text {:x (+ (* x cell) 12)
                          :y (+ (* y cell) (if (= direction :up) -8 16))
                          :fill (if tried "#3f6" "#ffb84d")
                          :font-size "10"}
                   (if (= direction :up) "▲" "▼")]
                  [:line {:x1 (* x cell) :y1 (* y cell)
                          :x2 (+ (* x cell) (* ratio (- x2 x) cell))
                          :y2 (+ (* y cell) (* ratio (- y2 y) cell))
                          :stroke (if tried "#3f6" "#ffb84d")
                          :stroke-dasharray (if known "0" "3 3")}])))
            (get-in story [:rooms room :exits])))
         visited)
        nodes
        (map
         (fn [room]
           (let [[x y] (get positions room)
                 here (= room (:room s))]
             [:g
              [:rect {:x (- (* x cell) 16) :y (- (* y cell) 10)
                      :width 32 :height 20
                      :fill (if here "#1a3a1a" "#050805")
                      :stroke "#3f6" :stroke-width (if here 2 1)}]
              [:text {:x (* x cell) :y (+ (* y cell) 4)
                      :fill "#cfc" :font-size "9" :text-anchor "middle"}
               (e/room-name story s room)]]))
         visited)]
    (into [:svg {:viewBox "-130 -110 260 220" :class "automap"}]
          (concat edges
                  nodes
                  [[:text {:x -125 :y 105 :fill "#585" :font-size "9"}
                    (str "樓層 " floor)]]))))
