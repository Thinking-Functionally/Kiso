(ns puzzles.trading
  (:require [puzzles.math :as m]))

(def info
  {:id "trading"
   :title "Trading mathematics: validated finite toy models"
   :description "Educational expectations, selection, inventory, allocation and FX; not investment advice."})

(defn- nonnegative [x]
  (m/finite x)
  (when (neg? x) (throw (js/Error. "Expected a nonnegative amount.")))
  x)

(defn- require-size [xs n]
  (when-not (and (vector? xs) (= n (count xs)))
    (throw (js/Error. "Expected a vector of the specified size.")))
  xs)

(defn expected-profit [p gain loss cost]
  (m/probability p)
  (doseq [x [gain loss cost]] (nonnegative x))
  (m/finite (- (* p gain) (* (- 1 p) loss) cost)))

(defn condition-on-fill [hypotheses bid fee]
  (m/finite bid)
  (nonnegative fee)
  (when-not (and (vector? hypotheses) (pos? (count hypotheses)))
    (throw (js/Error. "Supply a nonempty vector of hypotheses.")))
  (doseq [h hypotheses]
    (m/probability (:prior h))
    (m/probability (:fill-likelihood h))
    (m/finite (:future-mid h)))
  (let [prior-total (reduce + 0 (map :prior hypotheses))
        evidence (reduce + 0 (map (fn [h] (* (:prior h) (:fill-likelihood h))) hypotheses))]
    (when (> (js/Math.abs (- prior-total 1)) 1e-12)
      (throw (js/Error. "Hypothesis priors must sum to one.")))
    (when-not (pos? evidence) (throw (js/Error. "Fill has zero evidence.")))
    (let [posterior (mapv (fn [h] (assoc h :posterior (/ (* (:prior h) (:fill-likelihood h)) evidence))) hypotheses)
          before (m/finite (reduce + 0 (map (fn [h] (* (:prior h) (:future-mid h))) hypotheses)))
          after (m/finite (reduce + 0 (map (fn [h] (* (:posterior h) (:future-mid h))) posterior)))]
      {:fill-probability evidence :hypotheses posterior
       :prior-mid before :conditional-mid after
       :unconditional-edge (m/finite (- before bid fee))
       :conditional-edge (m/finite (- after bid fee))
       :adverse-selection (m/finite (- before after))})))

(defn- validate-inventory [c]
  (m/natural (:capacity c))
  (m/natural (:horizon c))
  (when-not (and (<= (:capacity c) 8) (<= (:horizon c) 20)
                 (js/Number.isSafeInteger (:inventory c))
                 (<= (- (:capacity c)) (:inventory c) (:capacity c)))
    (throw (js/Error. "Inventory model requires capacity <= 8, horizon <= 20, and feasible integer inventory.")))
  (m/probability (:fill-probability c))
  (doseq [k [:spread :fee :adverse-loss :inventory-penalty :terminal-penalty]]
    (nonnegative (get c k)))
  c)

(defn- inventory-action [c value t q action]
  (let [delta (case action :buy 1 :sell -1 0)
        next-q (+ q delta)
        p (if (= action :hold) 0 (:fill-probability c))
        income (- (:spread c) (:fee c) (:adverse-loss c))
        filled (- (+ income (:value (value (dec t) next-q)))
                  (* (:inventory-penalty c) next-q next-q))
        unfilled (- (:value (value (dec t) q)) (* (:inventory-penalty c) q q))]
    {:action action :value (m/finite (+ (* p filled) (* (- 1 p) unfilled)))}))

(defn- best-inventory-action [c value t q]
  (let [actions (cond-> [:hold]
                  (< q (:capacity c)) (conj :buy)
                  (> q (- (:capacity c))) (conj :sell))]
    (reduce (fn [best action]
              (let [candidate (inventory-action c value t q action)]
                (if (> (:value candidate) (:value best)) candidate best)))
            {:action :hold :value (- js/Infinity)} actions)))

(defn inventory-policy [config]
  (let [c (validate-inventory config)
        cache (atom {})]
    (letfn [(value [t q]
              (if-let [cached (get @cache [t q])]
                cached
                (let [result (if (zero? t)
                               {:action :liquidate :value (m/finite (- (* (:terminal-penalty c) (js/Math.abs q))))}
                               (best-inventory-action c value t q))]
                  (swap! cache assoc [t q] result)
                  result)))]
      (let [initial (value (:horizon c) (:inventory c))
            policy (vec (for [t (range (inc (:horizon c)))
                              q (range (- (:capacity c)) (inc (:capacity c)))]
                          (assoc (value t q) :time-left t :inventory q)))]
        (assoc initial :policy policy :states (count @cache))))))

(defn- validate-portfolio [c]
  (m/natural (:steps c))
  (when-not (<= 1 (:steps c) 100)
    (throw (js/Error. "Portfolio grid steps must be between 1 and 100.")))
  (doseq [k [:returns :caps :previous]] (require-size (get c k) 2))
  (doseq [r (:returns c)] (m/finite r))
  (doseq [w (concat (:caps c) (:previous c))] (m/probability w))
  (when (> (reduce + (:previous c)) 1)
    (throw (js/Error. "Previous risky weights must sum to at most one.")))
  (doseq [k [:lambda :turnover-cost]] (nonnegative (get c k)))
  (let [cov (require-size (:covariance c) 2)
        a (require-size (first cov) 2)
        b (require-size (second cov) 2)
        x (nonnegative (first a)) y (m/finite (second a))
        z (m/finite (first b)) w (nonnegative (second b))]
    (when-not (and (= y z) (<= (js/Math.abs y) (* (js/Math.sqrt x) (js/Math.sqrt w))))
      (throw (js/Error. "Covariance must be symmetric positive semidefinite."))))
  c)

(defn- allocation [c a b]
  (let [[r1 r2] (:returns c)
        [[v1 cov] [_ v2]] (:covariance c)
        [old1 old2] (:previous c)
        mean (m/finite (+ (* a r1) (* b r2)))
        variance (m/finite (max 0 (+ (* a a v1) (* 2 a b cov) (* b b v2))))
        turnover (m/finite (+ (js/Math.abs (- a old1)) (js/Math.abs (- b old2))))]
    {:weights [a b] :cash (- 1 a b) :expected-return mean
     :variance variance :turnover turnover
     :objective (m/finite (- mean (* (:lambda c) variance) (* (:turnover-cost c) turnover)))}))

(defn portfolio-allocation [config]
  (let [c (validate-portfolio config)
        n (:steps c)
        [cap1 cap2] (:caps c)
        candidates (vec (for [i (range (inc n)) j (range (inc (- n i)))
                              :when (and (<= (/ i n) cap1) (<= (/ j n) cap2))]
                          (assoc (allocation c (/ i n) (/ j n)) :cash (/ (- n i j) n))))
        best (reduce (fn [a b] (if (> (:objective b) (:objective a)) b a)) candidates)]
    (assoc best :evaluated (count candidates))))

(defn- validate-fx [rates fee]
  (require-size rates 3)
  (m/probability fee)
  (when (= fee 1) (throw (js/Error. "FX fee must be less than one.")))
  (doseq [i (range 3)]
    (require-size (nth rates i) 3)
    (doseq [r (nth rates i)]
      (when-not (pos? (m/finite r))
        (throw (js/Error. "FX rates must be positive."))))
    (when-not (= 1 (nth (nth rates i) i))
      (throw (js/Error. "FX diagonal rates must equal one."))))
  rates)

(defn- fx-cycle [rates fee path]
  (let [effective (mapv (fn [i]
                          (let [a (nth path i) b (nth path (inc i))]
                            (m/finite (* (nth (nth rates a) b) (- 1 fee)))))
                        (range (dec (count path))))]
    (when (some zero? effective) (throw (js/Error. "Effective FX rate underflow.")))
    (let [product (m/finite (reduce * 1 effective))
          weight (m/finite (reduce + 0 (map (fn [r] (- (js/Math.log r))) effective)))]
      {:path path :effective-rates effective :product product :log-weight weight
       :arbitrage? (and (> product (+ 1 1e-12)) (< weight -1e-12))})))

(defn fx-cycles [rates fee]
  (validate-fx rates fee)
  (let [paths [[0 1 0] [0 2 0] [1 2 1] [0 1 2 0] [0 2 1 0]]
        cycles (mapv (fn [path] (fx-cycle rates fee path)) paths)
        opportunities (vec (filter :arbitrage? cycles))]
    {:cycles cycles :arbitrage-cycles opportunities :has-arbitrage (pos? (count opportunities))}))

(defn solve []
  (let [hypotheses [{:prior 0.5 :fill-likelihood 0.2 :future-mid 101}
                    {:prior 0.5 :fill-likelihood 0.8 :future-mid 99}]
        inventory {:capacity 1 :horizon 2 :inventory 0
                   :fill-probability 0.5 :spread 0.3 :fee 0.05
                   :adverse-loss 0.05 :inventory-penalty 0.02 :terminal-penalty 0.4}
        portfolio {:steps 10 :returns [0.08 0.04]
                   :covariance [[0.04 0.01] [0.01 0.01]]
                   :caps [0.6 0.7] :previous [0 0]
                   :lambda 1 :turnover-cost 0.01}
        rates [[1 2 0.9] [0.5 1 0.6] [1 1.6666666666666667 1]]]
    {:status :solved
     :answer {:expected-profit (expected-profit 0.55 1 1 0.15)
              :selection (condition-on-fill hypotheses 99.5 0.1)
              :inventory (inventory-policy inventory)
              :portfolio (portfolio-allocation portfolio)
              :fx (fx-cycles rates 0.02)}}))
