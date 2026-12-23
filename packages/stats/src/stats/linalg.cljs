(ns stats.linalg)

;; A column whose remaining norm falls below this fraction of its original norm
;; is aliased (same tolerance as R's lm).
(def tolerance 1e-7)

(defn- dot-from [a b from]
  (loop [i from
         s 0.0]
    (if (< i (.-length a))
      (recur (inc i) (+ s (* (aget a i) (aget b i))))
      s)))

(defn- reflect!
  "Apply the Householder reflector v (zero above row `from`) to target in place."
  [v vv target from]
  (let [f (/ (* 2 (dot-from v target from)) vv)]
    (dotimes [i (- (.-length v) from)]
      (let [k (+ from i)]
        (aset target k (- (aget target k) (* f (aget v k))))))))

(defn- triangularize!
  "Reduce work (a js array of columns) and qty to R and Q'y.
  Returns the indices of the columns that are not aliased."
  [work qty]
  (let [m (.-length qty)
        p (.-length work)
        kept (js/Array.)]
    (dotimes [j p]
      (let [a (aget work j)
            r (.-length kept)
            original (js/Math.sqrt (dot-from a a 0))
            remaining (js/Math.sqrt (dot-from a a r))]
        (when (and (< r m) (> remaining (* tolerance original)))
          (let [alpha (if (neg? (aget a r)) remaining (- remaining))
                v (js/Float64Array. a)]
            (aset v r (- (aget v r) alpha))
            (let [vv (dot-from v v r)]
              (dotimes [k (- p j 1)]
                (reflect! v vv (aget work (+ j k 1)) r))
              (reflect! v vv qty r))
            (aset a r alpha)
            (.push kept j)))))
    kept))

(defn- invert-upper
  "Inverse of the upper-triangular matrix (r i k)."
  [r n]
  (let [inv (js/Array.)]
    (dotimes [i n]
      (.push inv (js/Float64Array. n)))
    (dotimes [k n]
      (aset (aget inv k) k (/ 1.0 (r k k)))
      (dotimes [step k]
        (let [i (- k step 1)
              s (loop [l (inc i)
                       s 0.0]
                  (if (<= l k)
                    (recur (inc l) (+ s (* (r i l) (aget (aget inv l) k))))
                    s))]
          (aset (aget inv i) k (/ (- s) (r i i))))))
    inv))

(defn least-squares
  "Solve min |y - Xb| by Householder QR. columns is a sequence of Float64Array
  columns of X and y a Float64Array; neither is modified.

  Returns [coefficients unscaled-diagonal residuals rank unscaled-matrix].
  The matrix form preserves off-diagonal covariance terms. Aliased rows and
  columns contain NaN."
  [columns y]
  (let [work (js/Array.)
        originals (js/Array.)
        _ (doseq [c columns]
            (.push originals c)
            (.push work (js/Float64Array. c)))
        qty (js/Float64Array. y)
        kept (triangularize! work qty)
        rank (.-length kept)
        r (fn [i k] (aget (aget work (aget kept k)) i))
        inverse (invert-upper r rank)
        p (.-length work)
        coefficients (.fill (js/Float64Array. p) js/Number.NaN)
        unscaled (.fill (js/Float64Array. p) js/Number.NaN)
        residuals (js/Float64Array. y)
        covariance (mapv (fn [_]
                           (.fill (js/Float64Array. p) js/Number.NaN))
                         (range p))]
    (dotimes [i rank]
      (let [row (aget inverse i)
            j (aget kept i)]
        (aset coefficients j (dot-from row qty 0))
        (aset unscaled j (dot-from row row i))))
    (dotimes [i rank]
      (let [row-i (aget inverse i)
            source-i (aget kept i)]
        (dotimes [j rank]
          (let [row-j (aget inverse j)
                source-j (aget kept j)]
            (aset (nth covariance source-i) source-j
                  (loop [k 0
                         total 0.0]
                    (if (< k rank)
                      (recur (inc k) (+ total (* (aget row-i k) (aget row-j k))))
                      total)))))))
    (dotimes [i rank]
      (let [j (aget kept i)
            x (aget originals j)
            b (aget coefficients j)]
        (dotimes [row (.-length y)]
          (aset residuals row (- (aget residuals row) (* b (aget x row)))))))
    [coefficients unscaled residuals rank covariance]))

(defn weighted-least-squares
  "Fit QR after multiplying X and y by sqrt(weights). Residuals are on the
  original y scale, and weights must be finite and non-negative."
  [columns y weights]
  (let [n (.-length y)]
    (when (not= (.-length weights) n)
      (throw (ex-info "weights and y must have the same length" {})))
    (dotimes [i n]
      (let [w (aget weights i)]
        (when-not (js/Number.isFinite w)
          (throw (ex-info "weights must be finite" {})))
        (when (neg? w)
          (throw (ex-info "weights must be non-negative" {})))))
    (let [scaled-y (js/Float64Array. n)
          scaled-columns (mapv (fn [column]
                                 (let [scaled (js/Float64Array. n)]
                                   (when (not= (.-length column) n)
                                     (throw (ex-info "columns and y must have the same length" {})))
                                   (dotimes [i n]
                                     (aset scaled i (* (js/Math.sqrt (aget weights i))
                                                       (aget column i))))
                                   scaled))
                               columns)]
      (dotimes [i n]
        (aset scaled-y i (* (js/Math.sqrt (aget weights i)) (aget y i))))
      (let [[coefficients unscaled _ rank covariance]
            (least-squares scaled-columns scaled-y)
            residuals (js/Float64Array. y)]
        (dotimes [i n]
          (doseq [[j column] (map-indexed vector columns)]
            (when (js/Number.isFinite (aget coefficients j))
              (aset residuals i
                    (- (aget residuals i)
                       (* (aget coefficients j) (aget column i)))))))
        [coefficients unscaled residuals rank covariance]))))
