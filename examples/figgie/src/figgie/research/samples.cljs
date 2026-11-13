(ns figgie.research.samples
  (:require [figgie.research.stats :as stats :refer [MINUTE each]]))

(defn lower-bound
  "First index whose point time is >= t."
  [points t]
  (loop [lo 0 hi (.-length points)]
    (if (< lo hi)
      (let [m (js/Math.floor (/ (+ lo hi) 2))]
        (if (< (.-t (aget points m)) t)
          (recur (inc m) hi)
          (recur lo m)))
      lo)))

(defn- log-return-bps [a b]
  (* (js/Math.log (/ a b)) 1e4))

(defn- zero-prefix []
  (let [a (js/Array.)]
    (.push a 0)
    a))

(defn- prefix-sums
  "Running sums of book imbalance, minute returns, squared returns, adjacent-minute counts and gaps."
  [points]
  (let [n (.-length points)
        obi (zero-prefix) r (zero-prefix) r2 (zero-prefix) count (zero-prefix) gaps (zero-prefix)]
    (each n
          (fn [i]
            (let [p (aget points i)
                  adjacent (and (> i 0) (= (- (.-t p) (.-t (aget points (dec i)))) MINUTE))
                  ret (if adjacent (log-return-bps (.-mid p) (.-mid (aget points (dec i)))) 0)]
              (.push obi (+ (aget obi i) (aget (.-book p) 2)))
              (.push r (+ (aget r i) ret))
              (.push r2 (+ (aget r2 i) (* ret ret)))
              (.push count (+ (aget count i) (if adjacent 1 0)))
              (.push gaps (+ (aget gaps i)
                             (if (and (> i 0) (> (- (.-t p) (.-t (aget points (dec i)))) 120000)) 1 0))))))
    (js-obj "obi" obi "r" r "r2" r2 "count" count "gaps" gaps)))

(defn prepare-features
  "Returns {history prefixGaps}; (history i minutes) summarises the trailing window or is null."
  [points]
  (let [sums (prefix-sums points)
        obi (.-obi sums) r (.-r sums) r2 (.-r2 sums) counts (.-count sums)]
    (js-obj
     "prefixGaps" (.-gaps sums)
     "history"
     (fn [i minutes]
       (let [target (- (.-t (aget points i)) (* minutes MINUTE))
             found (lower-bound points target)
             j (if (or (= found (.-length points)) (> (.-t (aget points found)) target))
                 (dec found)
                 found)]
         (if (or (< j 0) (> (- target (.-t (aget points j))) 120000))
           nil
           (let [n (- i j)
                 adjacent-n (- (aget counts (inc i)) (aget counts (inc j)))]
             (if (or (< n (* minutes 0.9)) (< adjacent-n (* minutes 0.9)))
               nil
               (let [mean (/ (- (aget r (inc i)) (aget r (inc j))) adjacent-n)]
                 (js-obj
                  "ret" (log-return-bps (.-mid (aget points i)) (.-mid (aget points j)))
                  "obi" (/ (- (aget obi (inc i)) (aget obi (inc j))) n)
                  "vol" (js/Math.sqrt
                         (js/Math.max 0 (- (/ (- (aget r2 (inc i)) (aget r2 (inc j))) adjacent-n)
                                           (* mean mean))))))))))))))

(defn- sample-at
  "Feature row at point i for a horizon, or nil when history or the label point is missing."
  [points minutes prepared i]
  (let [history (.-history prepared)
        long? (>= minutes 1440)
        h5 (history i 5)
        h60 (history i 60)
        h240 (history i 240)]
    (when (and h5 h60 h240)
      (let [day (when long? (history i 1440))
            week (when long? (history i 10080))]
        (when (or (not long?) (and day week))
          (let [p (aget points i)
                target (+ (.-t p) (* minutes MINUTE))
                j (lower-bound points target)]
            (when (and (< j (.-length points))
                       (<= (- (.-t (aget points j)) target) 90000))
              (let [gaps (.-prefixGaps prepared)
                    price (js/Array. (.-ret h5) (.-ret h60) (.-ret h240) (.-vol h60))
                    lob (.concat (.-book p) (js/Array. (.-obi h60) (.-obi h240)))]
                (when long?
                  (.push price (.-ret day) (.-ret week))
                  (.push lob (.-obi day) (.-obi week)))
                (js-obj "t" (.-t p)
                        "end" (.-t (aget points j))
                        "continuous" (= (aget gaps (inc j)) (aget gaps (inc i)))
                        "y" (log-return-bps (.-mid (aget points j)) (.-mid p))
                        "price" price
                        "lob" lob)))))))))

(defn make-samples
  "Samples on the 5-minute grid for one horizon (minutes)."
  [points minutes prepared]
  (let [prepared (or prepared (prepare-features points))
        out (js/Array.)]
    (each (.-length points)
          (fn [i]
            (when (= 0 (mod (js/Math.floor (/ (.-t (aget points i)) MINUTE)) 5))
              (let [s (sample-at points minutes prepared i)]
                (when s (.push out s))))))
    out))
