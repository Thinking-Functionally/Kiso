(ns figgie.research.forecast
  (:require [figgie.research.stats :as stats :refer [MINUTE each mean quantile classify design transform-into]]))

(def VARIANTS (js/Array. "prior" "price" "lob" "combined"))
(def MODEL_VARIANTS (js/Array. "price" "lob" "combined"))
(def HOLDOUT_FRACTION 0.15)
(def FLAT_QUANTILE (/ 1 3))
(def LAMBDAS (js/Array. 0.001 0.01 0.1))

(defn- softmax-into
  "Softmax of the three class logits W·X[offset..offset+w) written into out."
  [W X offset w out]
  (let [mx (loop [c 0 best (- js/Infinity)]
             (if (< c 3)
               (let [z (loop [j 0 acc 0]
                         (if (< j w)
                           (recur (inc j) (+ acc (* (aget W (+ (* c w) j)) (aget X (+ offset j)))))
                           acc))]
                 (aset out c z)
                 (recur (inc c) (if (> z best) z best)))
               best))
        sum (loop [c 0 acc 0]
              (if (< c 3)
                (let [e (js/Math.exp (- (aget out c) mx))]
                  (aset out c e)
                  (recur (inc c) (+ acc e)))
                acc))]
    (each 3 (fn [c] (aset out c (/ (aget out c) sum))))))

(defn- add-gradient
  "Accumulates the mean softmax cross-entropy gradient of all rows into G."
  [W X labels n w G logits]
  (loop [i 0]
    (when (< i n)
      (softmax-into W X (* i w) w logits)
      (loop [c 0]
        (when (< c 3)
          (let [e (- (aget logits c) (if (= (aget labels i) c) 1 0))
                o (* i w)
                go (* c w)]
            (loop [j 0]
              (when (< j w)
                (aset G (+ go j) (+ (aget G (+ go j)) (/ (* e (aget X (+ o j))) n)))
                (recur (inc j)))))
          (recur (inc c))))
      (recur (inc i)))))

(defn- step-weights
  "Heavy-ball momentum update with an L2 penalty on non-intercept weights."
  [W V G w lambda momentum lr]
  (loop [k 0]
    (when (< k (* 3 w))
      (let [j (mod k w)
            g (+ (aget G k) (if (> j 0) (* lambda (aget W k)) 0))]
        (aset V k (- (* momentum (aget V k)) (* lr 0.2 g)))
        (aset W k (+ (aget W k) (aget V k))))
      (recur (inc k)))))

(defn fit-softmax
  "Multinomial logistic regression, train-standardised, L2 penalty on non-intercept weights."
  [train variant lambda iterations]
  (let [m (design train variant)
        n (.-n m) w (.-w m) d (.-d m) X (.-X m)
        W (js/Float64Array. (* 3 w))
        V (js/Float64Array. (* 3 w))
        G (js/Float64Array. (* 3 w))
        labels (.map train (fn [s] (.-actual s)))
        logits (js/Float64Array. 3)
        row (js/Float64Array. w)
        out (js/Float64Array. 3)]
    (each (if (nil? iterations) 150 iterations)
          (fn [_]
            (.fill G 0)
            (add-gradient W X labels n w G logits)
            (step-weights W V G w lambda 0.9 1.0)))
    (js-obj "predict" (fn [s]
                        (transform-into s variant m row)
                        (softmax-into W row 0 w out)
                        (js/Array. (aget out 0) (aget out 1) (aget out 2))))))

(defn label-samples [samples threshold]
  (.map samples (fn [s] (js/Object.assign (js-obj) s (js-obj "actual" (classify (.-y s) threshold))))))

(defn prior-probabilities [train]
  (let [counts (js/Array. 1 1 1)
        n (.-length train)]
    (each n (fn [i] (let [a (.-actual (aget train i))] (aset counts a (inc (aget counts a))))))
    (.map counts (fn [c] (/ c (+ n 3))))))

(defn train-models
  "Per-variant {predict, mu}; lambdas maps variant -> ridge strength (default 0.01)."
  [train lambdas]
  (let [prior (prior-probabilities train)
        prior-mu (mean (.map train (fn [s] (.-y s))))
        models (js-obj "prior" (js-obj "predict" (fn [_] prior) "mu" (fn [_] prior-mu)))]
    (each (.-length MODEL_VARIANTS)
          (fn [k]
            (let [v (aget MODEL_VARIANTS k)
                  lam (when lambdas (aget lambdas v))
                  classifier (fit-softmax train v (if (nil? lam) 0.01 lam) 150)
                  regressor (stats/fit train v 0.01)]
              (aset models v (js-obj "predict" (fn [s] ((.-predict classifier) s))
                                     "mu" (fn [s] ((.-predict regressor) s)))))))
    models))

(defn- argmax [p]
  (loop [i 1 best 0]
    (if (< i (.-length p))
      (recur (inc i) (if (> (aget p i) (aget p best)) i best))
      best)))

(defn- score-bins [rows bins]
  (loop [i 0]
    (when (< i (.-length rows))
      (let [r (aget rows i)
            p (.-p r)
            predicted (argmax p)
            bin (aget bins (js/Math.min 9 (js/Math.floor (* (aget p predicted) 10))))]
        (aset bin "n" (inc (.-n bin)))
        (aset bin "p" (+ (.-p bin) (aget p predicted)))
        (aset bin "hit" (+ (.-hit bin) (if (= predicted (.-actual r)) 1 0))))
      (recur (inc i)))))

(defn score-rows
  "Accuracy, log loss, Brier, calibration and direction statistics of prediction rows."
  [rows]
  (let [n (.-length rows)
        confusion (js/Array. (js/Array. 0 0 0) (js/Array. 0 0 0) (js/Array. 0 0 0))
        bins (js/Array.from (js-obj "length" 10) (fn [_ _i] (js-obj "n" 0 "p" 0 "hit" 0)))
        acc (js-obj "logLoss" 0 "brier" 0 "abs" 0 "upDown" 0 "upDownHit" 0)]
    (each n
          (fn [i]
            (let [r (aget rows i)
                  p (.-p r)
                  actual (.-actual r)
                  predicted (argmax p)
                  cell (aget confusion actual)]
              (aset cell predicted (inc (aget cell predicted)))
              (aset acc "logLoss" (- (.-logLoss acc) (js/Math.log (js/Math.max 1e-12 (aget p actual)))))
              (each 3 (fn [c]
                        (let [d (- (aget p c) (if (= actual c) 1 0))]
                          (aset acc "brier" (+ (.-brier acc) (* d d))))))
              (aset acc "abs" (+ (.-abs acc) (js/Math.abs (- (.-y r) (.-mu r)))))
              (when (not= actual 1)
                (aset acc "upDown" (inc (.-upDown acc)))
                (when (= (> (aget p 2) (aget p 0)) (= actual 2))
                  (aset acc "upDownHit" (inc (.-upDownHit acc))))))))
    (score-bins rows bins)
    (let [row-sums (.map confusion (fn [r] (+ (aget r 0) (aget r 1) (aget r 2))))
          recall (.map confusion (fn [r i] (if (not= 0 (aget row-sums i)) (/ (aget r i) (aget row-sums i)) nil)))]
      (js-obj
       "n" n
       "accuracy" (/ (loop [i 0 s 0] (if (< i 3) (recur (inc i) (+ s (aget (aget confusion i) i))) s)) n)
       "balancedAccuracy" (if (.every recall (fn [x] (not (nil? x)))) (mean recall) nil)
       "classRecall" recall
       "confusion" confusion
       "logLoss" (/ (.-logLoss acc) n)
       "brier" (/ (.-brier acc) n)
       "maeBps" (/ (.-abs acc) n)
       "directionAccuracy" (if (not= 0 (.-upDown acc)) (/ (.-upDownHit acc) (.-upDown acc)) nil)
       "directionN" (.-upDown acc)
       "ece" (.reduce bins
                      (fn [s b]
                        (+ s (if (not= 0 (.-n b))
                               (* (/ (.-n b) n)
                                  (js/Math.abs (- (/ (.-p b) (.-n b)) (/ (.-hit b) (.-n b)))))
                               0)))
                      0)))))

(defn block-key-groups
  "Indices grouped by calendar block of max(1 day, horizon), in first-seen order."
  [times minutes]
  (let [size (* (js/Math.max 1440 minutes) MINUTE)
        blocks (js/Map.)]
    (each (.-length times)
          (fn [i]
            (let [k (js/Math.floor (/ (aget times i) size))]
              (when (not (.has blocks k)) (.set blocks k (js/Array.)))
              (.push (.get blocks k) i))))
    (js/Array.from (.values blocks))))

(defn block-bootstrap
  "Deterministic block bootstrap (LCG, seed 12345) of the mean of values over blocks of indices."
  [values blocks draws seed]
  (let [draws (if (nil? draws) 1000 draws)
        state (js/Uint32Array. 1)
        nb (.-length blocks)
        sums (.map blocks (fn [b] (.reduce b (fn [s i] (+ s (aget values i))) 0)))
        sizes (.map blocks (fn [b] (.-length b)))
        stats (js/Float64Array. draws)]
    (aset state 0 (if (nil? seed) 12345 seed))
    (each draws
          (fn [d]
            (let [total (loop [k 0 s 0 n 0]
                          (if (< k nb)
                            (do (aset state 0 (+ (js/Math.imul (aget state 0) 1664525) 1013904223))
                                (let [j (js/Math.floor (* (/ (aget state 0) 4294967296) nb))]
                                  (recur (inc k) (+ s (aget sums j)) (+ n (aget sizes j)))))
                            (/ s n)))]
              (aset stats d total))))
    (js-obj "estimate" (/ (.reduce values (fn [a b] (+ a b)) 0) (.-length values))
            "low" (quantile stats 0.025)
            "high" (quantile stats 0.975)
            "blocks" nb)))

(defn- nll [r]
  (- (js/Math.log (js/Math.max 1e-12 (aget (.-p r) (.-actual r))))))

(defn uncertainty [rows-by-variant minutes]
  (let [prior (.-prior rows-by-variant)
        blocks (block-key-groups (.map prior (fn [r] (.-t r))) minutes)
        out (js-obj)]
    (each (.-length MODEL_VARIANTS)
          (fn [k]
            (let [v (aget MODEL_VARIANTS k)
                  rows (aget rows-by-variant v)
                  loss-gain (.map rows (fn [r i] (- (nll (aget prior i)) (nll r))))
                  position (js/Map.)
                  dir-hit (js/Array.)]
              (each (.-length rows)
                    (fn [i]
                      (let [r (aget rows i)]
                        (when (not= (.-actual r) 1)
                          (.set position i (.-length dir-hit))
                          (.push dir-hit (if (= (> (aget (.-p r) 2) (aget (.-p r) 0)) (= (.-actual r) 2)) 1 0))))))
              (let [dir-blocks (.filter (.map blocks (fn [b] (.map (.filter b (fn [i] (.has position i)))
                                                                    (fn [i] (.get position i)))))
                                        (fn [b] (> (.-length b) 0)))]
                (aset out v (js-obj "logLossGainVsPrior" (block-bootstrap loss-gain blocks nil nil)
                                    "directionAccuracy" (if (> (.-length dir-hit) 0)
                                                          (block-bootstrap dir-hit dir-blocks nil nil)
                                                          nil)))))))
    out))

(defn ledger-row [t s per-variant]
  (let [cells (js/Array. t (.-end s) (.toFixed (.-y s) 3) (.-actual s))]
    (each (.-length VARIANTS)
          (fn [k]
            (let [v (aget VARIANTS k)
                  pv (aget per-variant v)]
              (each 3 (fn [c] (.push cells (.toFixed (aget (.-p pv) c) 4))))
              (.push cells (.toFixed (.-mu pv) 3)))))
    (.join cells ",")))

(def LEDGER_HEADER
  (.join (.concat (js/Array. "decision_time_ms" "label_end_ms" "actual_bps" "actual_class")
                  (.flatMap VARIANTS (fn [v] (js/Array. (str v "_p_down") (str v "_p_flat") (str v "_p_up") (str v "_mu_bps")))))
         ","))

(defn- predict-rows [models test]
  (let [out (js-obj)]
    (each (.-length VARIANTS) (fn [k] (aset out (aget VARIANTS k) (js/Array.))))
    (each (.-length test)
          (fn [i]
            (let [s (aget test i)]
              (each (.-length VARIANTS)
                    (fn [k]
                      (let [v (aget VARIANTS k)
                            m (aget models v)]
                        (.push (aget out v)
                               (js-obj "t" (.-t s) "y" (.-y s) "actual" (.-actual s)
                                       "p" ((.-predict m) s) "mu" ((.-mu m) s)))))))))
    out))

(defn development-folds [samples start dev-end minutes]
  (let [span (- dev-end start)
        bounds (js/Array. (js/Array. 0.5 0.7) (js/Array. 0.7 0.85) (js/Array. 0.85 1))
        folds (js/Array.)]
    (each 3
          (fn [i]
            (let [a (aget (aget bounds i) 0)
                  b (aget (aget bounds i) 1)
                  ts (+ start (* span a))
                  te (if (= i 2) dev-end (+ start (* span b)))
                  train (.filter samples (fn [s] (< (.-end s) ts)))
                  test (.filter samples (fn [s] (and (>= (.-t s) ts) (< (.-t s) te) (< (.-end s) dev-end))))]
              (when (and (>= (.-length train) (js/Math.max 200 (/ (* 8 minutes) 5)))
                         (>= (.-length test) 50))
                (.push folds (js-obj "ts" ts "te" te "train" train "test" test))))))
    folds))

(defn- extend! [target items]
  (each (.-length items) (fn [i] (.push target (aget items i)))))

(defn- iso [t] (.toISOString (js/Date. t)))

(defn- lambda-map [lambda]
  (let [o (js-obj)]
    (each (.-length MODEL_VARIANTS) (fn [k] (aset o (aget MODEL_VARIANTS k) lambda)))
    o))

(defn- abs-y [samples] (.map samples (fn [s] (js/Math.abs (.-y s)))))

(defn- score-by-variant [rows]
  (let [o (js-obj)]
    (each (.-length VARIANTS) (fn [k] (aset o (aget VARIANTS k) (score-rows (aget rows (aget VARIANTS k))))))
    o))

(defn- best-lambda [rows-per-lambda]
  (let [scored (.map LAMBDAS (fn [l i] (js/Array. l (.-logLoss (score-rows (aget rows-per-lambda i))))))]
    (aget (.reduce scored (fn [a b] (if (< (aget b 1) (aget a 1)) b a))) 0)))

(defn- run-development
  "Walk-forward folds for every ridge strength; returns pooled rows per variant and lambda."
  [folds]
  (let [lambda-rows (js-obj)
        dev-rows (js-obj)
        fold-info (js/Array.)]
    (each (.-length MODEL_VARIANTS)
          (fn [k] (aset lambda-rows (aget MODEL_VARIANTS k) (.map LAMBDAS (fn [_] (js/Array.))))))
    (each (.-length VARIANTS) (fn [k] (aset dev-rows (aget VARIANTS k) (js/Array.))))
    (each (.-length LAMBDAS)
          (fn [li]
            (let [lambda (aget LAMBDAS li)]
              (each (.-length folds)
                    (fn [fi]
                      (let [fold (aget folds fi)
                            threshold (quantile (abs-y (.-train fold)) FLAT_QUANTILE)
                            train (label-samples (.-train fold) threshold)
                            test (label-samples (.-test fold) threshold)
                            rows (predict-rows (train-models train (lambda-map lambda)) test)]
                        (each (.-length MODEL_VARIANTS)
                              (fn [k]
                                (let [v (aget MODEL_VARIANTS k)]
                                  (extend! (aget (aget lambda-rows v) li) (aget rows v)))))
                        (when (= lambda (aget LAMBDAS 1))
                          (each (.-length VARIANTS)
                                (fn [k] (extend! (aget dev-rows (aget VARIANTS k)) (aget rows (aget VARIANTS k)))))
                          (.push fold-info (js-obj "testStart" (iso (.-ts fold)) "testEnd" (iso (.-te fold))
                                                   "trainN" (.-length train) "testN" (.-length test)
                                                   "thresholdBps" threshold)))))))))
    (js-obj "lambdaRows" lambda-rows "devRows" dev-rows "foldInfo" fold-info)))

(defn forecast-horizon
  "Chooses each variant's ridge strength on development folds, then scores the protected holdout once.
  on-ledger, when given, receives one CSV line per holdout decision."
  [samples label minutes start end on-ledger]
  (let [holdout-start (+ start (* (- end start) (- 1 HOLDOUT_FRACTION)))
        folds (development-folds samples start holdout-start minutes)]
    (if (= 0 (.-length folds))
      (js-obj "label" label "minutes" minutes "status" "insufficient-data")
      (let [dev (run-development folds)
            chosen (js-obj)
            _ (each (.-length MODEL_VARIANTS)
                    (fn [k]
                      (let [v (aget MODEL_VARIANTS k)]
                        (aset chosen v (best-lambda (aget (.-lambdaRows dev) v))))))
            train (.filter samples (fn [s] (< (.-end s) holdout-start)))
            test (.filter samples (fn [s] (>= (.-t s) holdout-start)))]
        (if (or (< (.-length train) 200) (< (.-length test) 50))
          (js-obj "label" label "minutes" minutes "status" "insufficient-holdout")
          (let [threshold (quantile (abs-y train) FLAT_QUANTILE)
                labeled-train (label-samples train threshold)
                models (train-models labeled-train chosen)
                labeled (label-samples test threshold)
                held (predict-rows models labeled)
                dev-scores (score-by-variant (.-devRows dev))
                holdout-scores (score-by-variant held)
                dev-best (.reduce VARIANTS (fn [a b] (if (< (.-logLoss (aget dev-scores b)) (.-logLoss (aget dev-scores a))) b a)))]
            (when on-ledger
              (each (.-length labeled)
                    (fn [i]
                      (let [s (aget labeled i)
                            per (js-obj)]
                        (each (.-length VARIANTS)
                              (fn [k] (aset per (aget VARIANTS k) (aget (aget held (aget VARIANTS k)) i))))
                        (on-ledger (ledger-row (.-t s) s per))))))
            (js-obj "label" label "minutes" minutes "status" "ok"
                    "chosenLambda" chosen "devBestByLogLoss" dev-best
                    "holdout" (js-obj "start" (iso holdout-start) "end" (iso end)
                                      "trainN" (.-length train) "testN" (.-length test)
                                      "thresholdBps" threshold
                                      "priorProbabilities" (prior-probabilities labeled-train))
                    "development" (js-obj "folds" (.-foldInfo dev) "variants" dev-scores)
                    "holdoutVariants" holdout-scores
                    "holdoutUncertainty" (uncertainty held minutes))))))))
