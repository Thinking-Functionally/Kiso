(ns jax.example.mathematics.dynamics-test
  "Kiso assertions for D2L Chapter 26 (Dynamics and flows).

  Vitest is only the test host. All assertions are evaluated by Kiso source.
  Checks that create jax arrays run in a jax scope so they are released."
  (:require [jax.core :as jax]
            [jax.numpy :as np]
            [jax.example.mathematics.dynamics :as dyn]))

(defn- close? [expected actual tolerance]
  (< (abs (- expected actual)) tolerance))

(defn- host [x] (jax/to-clj x))

;; toBeCloseTo(x, d) is |diff| < 0.5 * 10^-d
(defn- close-digits? [expected actual digits]
  (close? expected actual (* 0.5 (js/Math.pow 10 (- digits)))))

(defn euler-rk4-check []
  (jax/scoped
    (fn []
      (let [point (np/array [1])
            field (dyn/exponential-decay -1)
            euler (dyn/euler-step field point 0.1)
            rk4 (dyn/rk4-step field point 0.1)]
        (and (close-digits? 0.9 (nth (host euler) 0) 5)
             (close-digits? (js/Math.exp -0.1) (nth (host rk4) 0) 4))))))

;; solve-ivp, integrate and adjoint-gradient release their own intermediates,
;; so these checks dispose their arguments and results explicitly (no jax/scoped).
(defn solve-ivp-check []
  (let [initial (np/array [1])
        solution (dyn/solve-ivp (dyn/exponential-decay -1) 2 3
                                initial 0.1 dyn/rk4-step)
        ok (and (close-digits? 3 (:time solution) 10)
                (= 10 (:steps solution))
                (close-digits? (js/Math.exp -1) (nth (host (:state solution)) 0) 4))]
    (jax/dispose [initial solution])
    ok))

(defn nonautonomous-check []
  (let [initial (np/array [0])
        solution (dyn/solve-ivp (fn [_x time] (np/array [time])) 0 1
                                initial 0.1 dyn/rk4-step)
        ok (close-digits? 0.5 (nth (host (:state solution)) 0) 6)]
    (jax/dispose [initial solution])
    ok))

(defn rotation-ou-check []
  (let [initial (np/array [1 0])
        orbit (dyn/integrate dyn/rk4-step dyn/rotation-field initial 0.1 10)
        state (np/array [2])
        noise (np/array [0.5])
        sde (dyn/euler-maruyama-step (dyn/exponential-decay -1) state noise 0.1 1)
        end (host orbit)
        ok (and (close-digits? 1 (js/Math.hypot (nth end 0) (nth end 1)) 2)
                (close-digits? 1.958113883 (nth (host sde) 0) 5))]
    (jax/dispose [initial orbit state noise sde])
    ok))

(defn stability-flow-check []
  (jax/scoped
    (fn []
      (let [stable (dyn/stability-multiplier -10 0.05)
            ou (dyn/ou-exact-step (np/array 2) 1 0 0.1)
            loss (dyn/rectified-flow-loss (fn [_x _t] (np/array [0]))
                                          (np/array [1]) (np/array [3]) 0.5)
            neural-gradient (dyn/neural-ode-one-step-rate-gradient (np/array 0.2) 0.1)]
        (and (close-digits? 0.5 (host stable) 6)
             (close-digits? (* 2 (js/Math.exp -0.1)) (host ou) 5)
             ;; the zero model misses the target velocity 3-1=2, so the loss is 4
             (close-digits? 4 (host loss) 5)
             (close-digits? -0.09789824 (host neural-gradient) 5))))))

(defn fokker-planck-check []
  (jax/scoped
    (fn []
      (let [variance (dyn/ou-variance-evolution 0 1 1 0.5)
            score (dyn/gaussian-score (np/array [1 -1]) variance)]
        (and (close-digits? (/ (- 1 (js/Math.exp -1)) 2) (host variance) 6)
             (close-digits? (/ -2 (- 1 (js/Math.exp -1))) (nth (host score) 0) 6))))))

(defn linear-adjoint-check []
  (jax/scoped
    (fn []
      (let [gradient (dyn/linear-adjoint-rate-gradient 0.2 1.5 1 1)
            terminal (js/Math.exp (* 0.2 1.5))
            direct (* (- terminal 1) terminal 1.5)]
        (close-digits? direct (host gradient) 6)))))

(defn adjoint-gradient-check []
  (let [field (fn [x theta _t] (np/multiply theta x))
        theta (np/array [1])
        x0 (np/array [1])
        adjoint (dyn/adjoint-gradient field theta x0 1 20 identity)
        direct (dyn/unrolled-gradient
                 field theta x0 1 20
                 (fn [x] (np/multiply 0.5 (np/sum (np/square x)))))
        gradient (nth (host (:gradient adjoint)) 0)
        ok (and (close-digits? (js/Math.pow js/Math.E 2) gradient 4)
                (close-digits? (nth (host direct) 0) gradient 5)
                (close-digits? js/Math.E (nth (host (:state adjoint)) 0) 5)
                (close-digits? (js/Math.pow js/Math.E 2)
                               (nth (host (:start-adjoint adjoint)) 0) 4))]
    (jax/dispose [theta x0 adjoint direct])
    ok))

(defn discrete-adjoint-trace-check []
  (jax/scoped
    (fn []
      (let [flip (host (dyn/rotation-flow-map js/Math.PI 1))
            state (np/array [1 0])
            rotation-field (fn [x _t] (np/matmul (np/array [[-0.5 -1] [1 -0.5]]) x))]
        (and (close-digits? -1 (nth (nth flip 0) 0) 5)
             (close-digits? -1 (nth (nth flip 1) 1) 5)
             (close-digits? 6.116
                            (host (dyn/euler-discrete-adjoint-gradient
                                    (np/array 1) (np/array 1) 1 10))
                            3)
             (close-digits? 1 (host (dyn/log-density-rate rotation-field state 0)) 6)
             (close-digits? -1
                            (host (dyn/hutchinson-trace rotation-field state 0
                                                        (np/array [1 1])))
                            6))))))

(defn score-matching-check []
  (jax/scoped
    (fn []
      (and (close-digits? -0.25 (host (dyn/implicit-score-matching-gaussian 2 2)) 6)
           (close-digits? -2 (host (dyn/denoising-score-target (np/array 1) 0.5)) 6)
           (close-digits? 3.2 (host (dyn/gaussian-dsm-floor 1 0.5)) 6)
           (close-digits? 0.8 (host (dyn/gaussian-posterior-mean 1 1 0.5)) 6)))))

(defn velocity-transport-check []
  (jax/scoped
    (fn []
      (let [half (/ js/Math.PI 4)
            s2 (+ (* (js/Math.pow (js/Math.cos half) 2) 4)
                  (js/Math.pow (js/Math.sin half) 2))
            score (/ -1 s2)
            loss (dyn/rectified-flow-loss (fn [_x _t] (np/array [2]))
                                          (np/array [1]) (np/array [3]) 0.5)]
        (and (close-digits? -2.86 (host (dyn/two-point-velocity 0.5 0.5 2)) 2)
             (close-digits? 0.97 (host (dyn/two-point-velocity -1 0.7 2)) 2)
             (close-digits? -0.94
                            (host (dyn/score-velocity
                                    1 score (js/Math.cos half) (js/Math.sin half)
                                    (- (* (/ js/Math.PI 2) (js/Math.sin half)))
                                    (* (/ js/Math.PI 2) (js/Math.cos half))))
                            2)
             (close-digits? 0 (host loss) 6)
             (close-digits? 1 (host (dyn/gaussian-wasserstein-squared 0 2)) 6)
             (close-digits? 1 (dyn/gaussian-flow-kinetic-energy (fn [t] (- 2 t)) 1000) 6)
             (close-digits? 1.858
                            (dyn/gaussian-flow-kinetic-energy
                              (fn [t] (js/Math.sqrt (+ (* 4 (js/Math.pow (- 1 t) 2))
                                                       (* t t))))
                              100000)
                            3)
             (close-digits? 1.234
                            (dyn/gaussian-flow-kinetic-energy
                              (fn [t] (js/Math.sqrt
                                        (+ 1 (* 3 (js/Math.pow
                                                    (js/Math.cos (/ (* js/Math.PI t) 2)) 2)))))
                              100000)
                            3))))))

(def cases
  [["advances an exponential decay with Euler and RK4" euler-rk4-check]
   ["solves an explicit initial-value problem with absolute time" solve-ivp-check]
   ["uses absolute time for a nonautonomous IVP" nonautonomous-check]
   ["integrates a rotation and advances an Ornstein-Uhlenbeck SDE" rotation-ou-check]
   ["checks linear stability, OU transition, and flow/Neural ODE gradients" stability-flow-check]
   ["tracks OU Fokker-Planck variance and Gaussian score" fokker-planck-check]
   ["checks a closed-form continuous adjoint gradient for a linear ODE" linear-adjoint-check]
   ["D2L 26.3.2.2 integrates the adjoint backward and matches differentiating the solver" adjoint-gradient-check]
   ["D2L 26.3 rotation map, discrete adjoint, and trace rule" discrete-adjoint-trace-check]
   ["D2L 26.6 score matching formulas for a Gaussian" score-matching-check]
   ["D2L 26.7 velocity identities, rectified flow loss, and transport costs" velocity-transport-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
