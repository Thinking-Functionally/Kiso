(ns jax.example.mathematics.dynamics
  "Runnable deterministic examples following D2L Chapter 26, Dynamics.

  The numerical comparison starts with dx/dt=f(x,t) and contrasts forward
  Euler with fourth-order Runge-Kutta. Integrator inputs and outputs retain
  jax ownership, so internal stage states are disposed by a scoped computation."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

;; D2L 26.1.1 Initial-Value Problems / linear ODE
(defn exponential-decay
  "Returns the vector field f(x,t)=rate*x for constant linear dynamics."
  [rate]
  (fn [x _time] (np/multiply rate x)))

;; D2L 26.2.1 Euler Method
(defn euler-step
  "Advances x by one explicit Euler step.

  Three-argument form assumes time 0. Four-argument form evaluates the field
  at the absolute solver time, as required by a nonautonomous IVP."
  ([field x step-size] (euler-step field 0 x step-size))
  ([field time x step-size]
   (jax/scoped
     (fn []
       (np/add x (np/multiply step-size (field x time)))))))

;; D2L 26.2.2 Runge-Kutta Methods
(defn rk4-step
  "Advances x by one classical fourth-order Runge-Kutta step.

  Four-argument form propagates absolute stage times for nonautonomous IVPs."
  ([field x step-size] (rk4-step field 0 x step-size))
  ([field time x step-size]
   (jax/scoped
     (fn []
       (let [half-time (/ step-size 2)
             half-step (np/multiply 0.5 step-size)
             k1 (field x time)
             k2 (field (np/add x (np/multiply half-step k1)) (+ time half-time))
             k3 (field (np/add x (np/multiply half-step k2)) (+ time half-time))
             k4 (field (np/add x (np/multiply step-size k3)) (+ time step-size))
             weighted (np/add k1 (np/multiply 2 k2) (np/multiply 2 k3) k4)]
         (np/add x (np/multiply (np/divide step-size 6) weighted)))))))

;; D2L 26.1.2 Phase Portrait / linear rotation field
(def rotation-field
  "Rotation vector field dx/dt=(-y,x), a divergence-free flow."
  (let [rotation (np/array [[0 -1] [1 0]])]
    (fn [x _time] (np/matmul rotation x))))

;; D2L 26.1.1 Initial-Value Problem solver over [t0,t1]
(defn solve-ivp
  "Solves explicit IVP x'=f(x,t), x(t0)=x0 through end-time.

  A shortened final step lands exactly at end-time. Returned metadata includes
  :state, :time, and :steps. Generated states are disposed after acceptance."
  [field start-time end-time initial max-step step]
  (when (<= max-step 0)
    (throw (js/Error. "IVP max-step must be positive")))
  (loop [state initial time start-time steps 0]
    (if (>= time end-time)
      {:state state :time time :steps steps}
      (let [h (min max-step (- end-time time))
            next-state (step field time state h)
            next-time (+ time h)]
        (when (pos? steps) (jax/dispose state))
        (recur next-state next-time (inc steps))))))

;; D2L 26.2 Fixed-step numerical integration
(defn integrate
  "Applies a one-step solver repeatedly while disposing generated history."
  [step field initial step-size steps]
  (loop [state initial index 0]
    (if (>= index steps)
      state
      (let [next-state (step field state step-size)]
        (when (pos? index) (jax/dispose state))
        (recur next-state (inc index))))))

;; D2L 26.4 Stochastic Differential Equations / Euler-Maruyama
(defn euler-maruyama-step
  "Euler-Maruyama: x+h*f(x,t)+sigma*sqrt(h)*standard-noise."
  [drift state standard-noise step-size diffusion]
  (jax/scoped
    (fn []
      (np/add
        (euler-step drift state step-size)
        (np/multiply (np/multiply diffusion (np/sqrt step-size))
                     standard-noise)))))

;; D2L 26.2 Numerical Stability
(defn stability-multiplier
  "Euler amplification factor 1+h*lambda for a linear mode."
  [eigenvalue step-size]
  (np/add 1 (np/multiply eigenvalue step-size)))

;; D2L 26.4.2 Ornstein-Uhlenbeck Process
(defn ou-exact-step
  "Mean transition for OU: mu+(x0-mu)*exp(-theta*h)."
  [state theta long-run-mean step-size]
  (jax/scoped
    #(np/add long-run-mean
       (np/multiply (np/subtract state long-run-mean)
                    (np/exp (np/negative (np/multiply theta step-size)))))))

;; D2L 26.7.2 Rectified Flow / Flow Matching Transport
(defn flow-matching-loss
  "Zero-noise transport loss for straight-line source-target velocity."
  [source target]
  (jax/scoped
    (fn []
      (let [velocity (np/subtract target source)
            prediction velocity]
        (np/mean (np/square (np/subtract prediction velocity)))))))

(defn- neural-ode-one-step-loss
  "Loss after one RK4 step of x'=rate*x, starting from x0=1."
  [rate step-size]
  (let [initial (np/array [1])
        field (fn [x _time] (np/multiply rate x))
        final (rk4-step field initial step-size)]
    (np/sum (np/square (np/subtract final 1.5)))))

;; D2L 26.3 Neural ODEs: differentiate-through one RK4 step (not adjoint)
(def neural-ode-one-step-rate-gradient
  "Reverse-mode autodiff of a one-step RK4 Neural ODE objective.

  jax/grad differentiates the RK4 stage graph with respect to rate. This is
  deliberately one fixed step; a continuous-adjoint solver is a separate
  numerical system and is not represented by this function."
  (jax/grad
    (fn [rate step-size]
      (neural-ode-one-step-loss rate step-size))))

;; D2L 26.5 Fokker-Planck density evolution for OU variance
(defn ou-variance-evolution
  "Exact OU/Fokker-Planck variance under dX=-theta*X dt+sigma dW.

  v(t+h)=e^(-2theta h)v(t)+sigma^2(1-e^(-2theta h))/(2theta)."
  [initial-variance theta sigma step-size]
  (jax/scoped
    (fn []
      (let [decay (np/exp (np/multiply -2 theta step-size))
            stationary (np/divide (np/square sigma) (np/multiply 2 theta))]
        (np/add (np/multiply decay initial-variance)
                (np/multiply stationary (np/subtract 1 decay)))))))

;; D2L 26.6 Score of a Gaussian log density
(defn gaussian-score
  "Score derivative of log density N(0,variance): -x/variance."
  [x variance]
  (np/divide (np/negative x) variance))

;; D2L 26.3.2 Continuous Adjoint Method: exact linear special case
(defn linear-adjoint-rate-gradient
  "Exact continuous-adjoint gradient for d/dxrate on x'=rate*x.

  For cost 1/2*(x(T)-target)^2, solve the forward state exactly and integrate
  the scalar adjoint identity dλ/dt=-rate*λ. In this linear case both pieces
  admit a closed form, providing a verified special-case adjoint rather than
  claiming a generic continuous-adjoint solver."
  [rate horizon initial target]
  (jax/scoped
    (fn []
      (let [final (np/multiply initial (np/exp (np/multiply rate horizon)))]
        (np/multiply (np/subtract final target)
                     (np/multiply initial horizon
                                  (np/exp (np/multiply rate horizon))))))))
