(ns stats.finance.volatility)

(defn- fail [message]
  (throw (ex-info message {})))

(defn- finite-return [value]
  (when (and (some? value)
             (not (and (number? value) (js/Number.isFinite value))))
    (fail "returns must be finite numbers or nil"))
  value)

(defn realized-volatility
  "Realized volatility sqrt(sum(r^2)); an optional periods argument
  annualizes by sqrt(periods). Missing returns are omitted."
  ([returns] (realized-volatility returns 1))
  ([returns periods]
   (when-not (and (number? periods) (pos? periods) (js/Number.isFinite periods))
     (fail "periods must be a positive finite number"))
   (let [complete (vec (remove nil? (map finite-return returns)))]
     (when (empty? complete)
       (fail "realized volatility requires at least one observation"))
     (js/Math.sqrt (* periods
                      (reduce + 0 (map (fn [r] (* r r)) complete)))))))

(defn- validate-decay [decay]
  (when-not (and (number? decay) (js/Number.isFinite decay)
                 (>= decay 0) (< decay 1))
    (fail "EWMA decay must be between 0 (inclusive) and 1 (exclusive)"))
  decay)

(defn ewma-variance
  "RiskMetrics-style EWMA variance: v[t]=decay*v[t-1]+(1-decay)*r[t]^2.
  The first complete return squared seeds the recursion; NA positions output nil."
  [returns decay]
  (let [lambda (validate-decay decay)]
    (loop [remaining returns
           variance nil
           out []]
      (if (empty? remaining)
        out
        (let [r (finite-return (first remaining))
              next-variance (cond
                              (nil? r) variance
                              (nil? variance) (* r r)
                              :else (+ (* lambda variance)
                                       (* (- 1 lambda) r r)))]
          (recur (rest remaining)
                 next-variance
                 (conj out (if (nil? r) nil next-variance))))))))

(defn ewma-volatility
  "Square root of ewma-variance, preserving nil positions."
  [returns decay]
  (mapv (fn [variance]
          (if (nil? variance) nil (js/Math.sqrt variance)))
        (ewma-variance returns decay)))
