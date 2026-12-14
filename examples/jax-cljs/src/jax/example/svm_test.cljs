(ns jax.example.svm-test
  "Kiso assertions for the linear and kernel SVM example.

  Vitest is only the test host. Each check disposes the arrays it creates."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.svm :as svm]))

(defn- close? [expected actual tolerance]
  (< (abs (- expected actual)) tolerance))

;; toBeCloseTo(x, d) is |diff| < 0.5 * 10^-d
(defn- close-digits? [expected actual digits]
  (close? expected actual (* 0.5 (js/Math.pow 10 (- digits)))))

(defn- shows? [expected x] (= expected (pr-str (jax/to-clj x))))

(defn primal-step-check []
  (let [params {:w (np/array [1 0]) :b (np/array 0)}
        x (np/array [[0.5 1]])
        y (np/array [1])
        result (svm/train-step params x y 0.1 0.1)
        next-params (nth result 0)
        loss (nth result 1)
        ok (and (shows? "[1.0399999618530273 0.10000000149011612]" (:w next-params))
                (close-digits? 0.1 (jax/to-clj (:b next-params)) 6)
                (close-digits? 0.55 (jax/to-clj loss) 6))]
    (jax/dispose [params x y next-params loss])
    ok))

(defn rbf-gram-check []
  (let [samples (np/array [[0 0] [1 1] [3 4]])
        gram (svm/rbf-gram samples samples 0.5)
        values (jax/to-clj gram)
        ok (and (= 3 (count values))
                (close-digits? 1 (nth (nth values 0) 0) 6)
                (close-digits? (js/Math.exp -1) (nth (nth values 0) 1) 6)
                (close-digits? (js/Math.exp -12.5) (nth (nth values 0) 2) 6))]
    (jax/dispose [samples gram])
    ok))

(defn kernel-decision-check []
  (let [x (np/array [[-2] [0] [2]])
        support-vectors (np/array [[-1] [1]])
        alpha-y (np/array [-1 1])
        intercept (np/array 0)
        scores (svm/kernel-decision x support-vectors alpha-y intercept 0.5)
        labels (svm/kernel-predict x support-vectors alpha-y intercept 0.5)
        score-values (jax/to-clj scores)
        ok (and (shows? "[-1 0 1]" labels)
                (< (nth score-values 0) 0)
                (> (nth score-values 2) 0))]
    (jax/dispose [x support-vectors alpha-y intercept scores labels])
    ok))

(defn linear-training-check []
  (let [params {:w (np/array [0 0]) :b (np/array 0)}
        x (np/array [[-2 -1] [-1 -2] [1 2] [2 1]])
        y (np/array [-1 -1 1 1])
        result (svm/train-linear-svm params x y 0.01 0.2 20)
        final-params (nth result 0)
        final-loss (nth result 1)
        labels (svm/predict final-params x)
        ok (and (shows? "[-1 -1 1 1]" labels)
                (< (jax/to-clj final-loss) 0.2)
                (= 1 (.-refCount (:w params)))
                (= 1 (.-refCount (:b params)))
                (> (count (pr-str (jax/to-clj (svm/decision final-params x))))
                   0))]
    (jax/dispose [params x y final-params final-loss labels])
    ok))

(defn dual-xor-check []
  (let [x (np/array [[-1 -1] [-1 1] [1 -1] [1 1]])
        y (np/array [1 -1 -1 1])
        gram (svm/rbf-gram x x 1)
        alpha (np/array [0 0 0 0])
        result (svm/train-dual-svm alpha gram y 10 0.2 400)
        trained-alpha (nth result 0)
        objective (nth result 1)
        coefficients (np/multiply trained-alpha y)
        intercept (svm/dual-intercept gram trained-alpha y 10)
        scores (svm/kernel-predict x x coefficients intercept 1)
        alpha-values (jax/to-clj trained-alpha)
        support (svm/extract-support-vectors x y trained-alpha 1e-4)
        ok (and (every? (fn [i]
                          (let [value (nth alpha-values i)]
                            (and (>= value -1e-5) (<= value 10.00001))))
                        (range 4))
                (< (abs (+ (- (nth alpha-values 0) (nth alpha-values 1)
                              (nth alpha-values 2))
                           (nth alpha-values 3)))
                   1e-3)
                (shows? "[1 -1 -1 1]" scores)
                (> (jax/to-clj objective) 0)
                (> (count (:indices support)) 0))]
    (jax/dispose [x y gram alpha trained-alpha objective coefficients
                  intercept scores support])
    ok))

(def cases
  [["matches the article worked primal gradient step" primal-step-check]
   ["computes the RBF Gram matrix with the article values" rbf-gram-check]
   ["predicts RBF decisions from support-vector coefficients" kernel-decision-check]
   ["trains a separable linear model while disposing generated history" linear-training-check]
   ["trains the constrained RBF C-SVM dual on an XOR dataset" dual-xor-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
