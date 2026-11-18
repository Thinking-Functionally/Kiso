(ns puzzles.y2023m09
  (:require [puzzles.exact :as big]))

(def info {:id "2023-09-getting-from-a-to-b" :category :number-theory :description "Minimize n using the divisor count of n times the gcd of its prime exponents."})

(def sentence "Initially, nobody thought out the huge energy needed. Even quite useful approaches looked suspect, adding tons of thought heretofore even beginning.")
(def primes [2 3 5 7])

(defn gcd [a b]
  (loop [x a y b] (if (zero? y) x (recur y (mod x y)))))

(defn valuation [n p]
  (loop [x n e 0]
    (if (zero? (mod x p)) (recur (quot x p) (inc e)) e)))

(defn power [p e]
  (loop [n e result (big/big 1)]
    (if (zero? n) result (recur (dec n) (big/mul result (big/big p))))))

(defn factorizations [n]
  (if (= n 1)
    [[]]
    (vec (mapcat (fn [d]
                   (when (zero? (mod n d))
                     (map #(into [d] %) (factorizations (quot n d)))))
                 (range 2 (inc n))))))

(defn exponent-patterns [target]
  (vec (mapcat (fn [d]
                 (when (and (odd? d) (zero? (mod target d)))
                   (map #(into [(quot (dec d) 2)] (mapv dec %))
                        (factorizations (quot target d)))))
               (range 1 (inc target)))))

(defn odd-prime-factors [h]
  (loop [n h p 2 result []]
    (cond (= n 1) result
          (zero? (mod n p)) (recur (quot n p) p (if (or (= p 2) (some #{p} result)) result (conj result p)))
          :else (recur n (inc p) result))))

(defn smallest-free-primes [h k]
  (loop [p 3 result []]
    (if (= (count result) k)
      result
      (let [prime? (every? #(not (zero? (mod p %))) (range 2 (inc (js/Math.floor (js/Math.sqrt p)))))]
        (recur (+ p 2) (if (and prime? (not (zero? (mod h p)))) (conj result p) result))))))

(defn assignments [pool k]
  (if (zero? k)
    [[]]
    (vec (mapcat (fn [p] (map #(into [p] %) (assignments (vec (remove #{p} pool)) (dec k)))) pool))))

(defn exact-candidate [us h ps]
  (let [es (mapv #(valuation h %) ps) ms (mapv - us es)]
    (when (and (every? #(not (neg? %)) ms) (some pos? ms)
               (= h (reduce gcd 0 ms))
               (= (big/big h) (reduce big/mul (big/big 1) (map power ps es))))
      {:n (reduce big/mul (big/big 1) (map power ps ms))
       :primes ps :exponents ms :gcd h :u us})))

(defn candidates-for [us h]
  (let [k (dec (count us)) pool (into (odd-prime-factors h) (smallest-free-primes h k))
        e2 (valuation h 2) m2 (- (first us) e2)]
    (when (and (not (neg? m2)) (zero? (mod m2 h)))
      (keep #(exact-candidate us h (into [2] %)) (assignments pool k)))))

(defn smallest [target]
  (let [candidates (mapcat (fn [us]
                            (mapcat #(candidates-for us %) (range 1 (inc (apply max us)))))
                          (exponent-patterns target))]
    (reduce (fn [best item] (if (or (nil? best) (< (:n item) (:n best))) item best)) nil candidates)))

(defn representation-count
  ([ms] (representation-count (vec (take (count ms) primes)) ms))
  ([ps ms]
   (let [h (reduce gcd 0 ms)]
     (when (zero? h) (throw (js/Error. "n=1 has infinitely many representations")))
     (let [us (mapv + ms (mapv #(valuation h %) ps))]
       (* (inc (* 2 (first us))) (reduce * 1 (map inc (rest us))))))))

(defn solve []
  (let [best (smallest 2023)]
    {:status :solved :answer (big/decimal (:n best))
     :checks {:primes (:primes best) :prime-exponents (:exponents best) :gcd (:gcd best) :divisor-exponents (:u best)
              :representations (* (inc (* 2 (first (:u best)))) (reduce * 1 (map inc (rest (:u best)))))
              :acrostic (apply str (map #(subs % 0 1) (.split sentence " ")))}
     :method "Exact BigInt minimization over all exponent patterns, gcd values and eligible prime assignments"}))
