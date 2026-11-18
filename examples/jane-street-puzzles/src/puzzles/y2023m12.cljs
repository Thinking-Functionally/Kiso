(ns puzzles.y2023m12)

(def info {:id "2023-12-hall-of-mirrors-2" :category :geometry :description "Hall of Mirrors 2: faithful informational manual solution"})

(defn reflect-direction [incoming axis]
  (mod (- (* 2 axis) incoming) 8))

(def steps
  [{:step 1 :title "Light ray" :details "Treat small dashes as mirrors; directions are multiples of 45 degrees. Manually trace the special ray joining the two off-center mirrors."}
   {:step 2 :title "Message" :details "Regard the image as a 4 by 4 array. The two ray segments per square, with yellow/red coloring, give flag semaphore letters."}])

(defn reflection-check []
  (every? true?
          (for [direction (range 8) axis (range 8)]
            (= direction (reflect-direction (reflect-direction direction axis) axis)))))

(defn solve []
  {:status :given-solution :answer "SEASON'S GREETINGS" :steps steps
   :checks {:reflection-involution (reflection-check)}
   :method "The reference is only a narrative docstring: no image, mirror grid, ray coordinates or semaphore input is present. This records its manual message; reflection helper is general and does not solve the missing grid."})
