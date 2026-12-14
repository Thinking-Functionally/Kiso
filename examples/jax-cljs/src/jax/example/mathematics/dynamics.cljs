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

;; D2L 26.1.2 Phase Portrait / linear rotation field
(def rotation-field
  "Rotation vector field dx/dt=(-y,x), a divergence-free flow."
  (let [rotation (np/array [[0 -1] [1 0]])]
    (fn [x _time] (np/matmul rotation x))))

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

;; D2L 26.2 Numerical Stability
(defn stability-multiplier
  "Euler amplification factor 1+h*lambda for a linear mode."
  [eigenvalue step-size]
  (np/add 1 (np/multiply eigenvalue step-size)))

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

;; D2L 26.3.2.2 Adjoint dynamics for the augmented system [x, a, g]
(defn- augmented-rate
  "Backward-time rates of [x a g] for x'=f(x,theta,t): x'=f, a'=-a^T df/dx,
  g'=-a^T df/dtheta. The pullback of f applied to a yields both products."
  [field theta time [x adjoint _]]
  (let [[value pullback] (jax/vjp (fn [state params] (field state params time))
                                  [x theta])
        [adjoint-x adjoint-theta] (pullback adjoint)]
    (.dispose pullback)
    [value (np/negative adjoint-x) (np/negative adjoint-theta)]))

(defn- augmented-rk4-step
  "One RK4 step of the augmented system; step-size may be negative."
  [field theta time augmented step-size]
  (let [shift (fn [base rates scale]
                (mapv (fn [b r] (np/add b (np/multiply scale r))) base rates))
        half (/ step-size 2)
        k1 (augmented-rate field theta time augmented)
        k2 (augmented-rate field theta (+ time half) (shift augmented k1 (/ step-size 2)))
        k3 (augmented-rate field theta (+ time half) (shift augmented k2 (/ step-size 2)))
        k4 (augmented-rate field theta (+ time step-size) (shift augmented k3 step-size))]
    (mapv (fn [b a c d e]
            (np/add b (np/multiply (/ step-size 6)
                                   (np/add a (np/multiply 2 c) (np/multiply 2 d) e))))
          augmented k1 k2 k3 k4)))

;; D2L 26.3.2.2 Adjoint gradient by backward integration
(defn adjoint-gradient
  "D2L 26.3.2.2: gradient of a terminal loss via the continuous adjoint method.

  field is (fn [x theta t]); loss-grad maps x(T) to dL/dx(T). The state is
  first solved forward to T, then [x a g] is integrated backward to 0 with
  a(T)=dL/dx(T) and g(T)=0. Returns {:state :gradient :start-adjoint}, where
  :state is the forward-pass terminal state x(T),
  :gradient is dL/dtheta=g(0), and :start-adjoint is dL/dx0=a(0)."
  [field theta x0 horizon steps loss-grad]
  (let [h (/ horizon steps)
        forward (fn [x time] (rk4-step (fn [s t] (field s theta t)) time x h))
        final (loop [x x0 i 0]
                (if (>= i steps)
                  x
                  (recur (forward x (* i h)) (inc i))))
        augmented [final (loss-grad final) (np/zeros-like theta)]
        [start-state start-adjoint gradient]
        (loop [aug augmented i 0]
          (if (>= i steps)
            aug
            (let [next-aug (jax/scoped
                             #(augmented-rk4-step field theta (- horizon (* i h)) aug (- h)))]
              ;; The terminal state and loss gradient belong to the caller.
              (if (pos? i)
                (jax/dispose aug)
                (jax/dispose (nth aug 2)))
              (recur next-aug (inc i)))))]
    (jax/dispose start-state)
    {:state final :gradient gradient :start-adjoint start-adjoint}))

;; D2L 26.3.2.2 Differentiating through the fixed-step solver
(defn unrolled-gradient
  "D2L 26.3.2.2: dL/dtheta by reverse-mode autodiff through unrolled RK4 steps.

  loss maps the terminal state x(T) to a scalar."
  [field theta x0 horizon steps loss]
  (let [h (/ horizon steps)
        objective (fn [params]
                    (loop [x x0 i 0]
                      (if (>= i steps)
                        (loss x)
                        (recur (rk4-step (fn [s t] (field s params t)) (* i h) x h)
                               (inc i)))))]
    ((jax/grad objective) theta)))

;; D2L 26.3.1.2 Order Preservation on the Line / augmentation
(defn rotation-flow-map
  "D2L 26.3.1.2: time map exp(t*rate*K)=cos(rate*t)I+sin(rate*t)K of the
  planar rotation field x'=rate*K*x, K=[[0 -1] [1 0]].

  With rate=pi and t=1 it equals -I, so the extra dimension lets the flow
  realize x -> -x, which no flow on the line can."
  [rate time]
  (jax/scoped
    (fn []
      (let [angle (np/multiply rate time)
            rotation (np/array [[0 -1] [1 0]])]
        (np/add (np/multiply (np/cos angle) (np/eye 2))
                (np/multiply (np/sin angle) rotation))))))

;; D2L 26.3.2.3 Backpropagation as the Discrete Adjoint
(defn euler-discrete-adjoint-gradient
  "D2L 26.3.2.3: dL/dtheta for x'=theta*x, L=x_N^2/2 through N Euler steps.

  The program x_N=(1+h*theta)^N*x0 differentiates to T*x_N^2/(1+h*theta),
  which approaches the continuous-adjoint value T*x(T)^2 at first order in h."
  [theta x0 horizon steps]
  (jax/scoped
    (fn []
      (let [h (/ horizon steps)
            growth (np/add 1 (np/multiply h theta))
            final (np/multiply x0 (np/power growth steps))]
        (np/divide (np/multiply horizon (np/square final)) growth)))))

;; D2L 26.3.3.2 The Instantaneous Change of Variables
(defn log-density-rate
  "D2L 26.3.3.2: d/dt log p_t(x(t)) = -tr(df/dx) along a flow of x'=f(x,t)."
  [field x time]
  (jax/scoped
    (fn []
      (let [jacobian ((jax/jacfwd (fn [state] (field state time))) x)
            size (first (jax/shape x))]
        (np/negative (np/sum (np/multiply jacobian (np/eye size))))))))

;; D2L 26.6.1 / 26.3.3 Hutchinson trace estimator
(defn hutchinson-trace
  "D2L 26.3.3 (used in 26.6.1.1): single-probe estimate eps^T (df/dx) eps of
  the Jacobian trace through one vector-Jacobian product."
  [field x time probe]
  (jax/scoped
    (fn []
      (let [[_ pullback] (jax/vjp (fn [state] (field state time)) [x])
            [row] (pullback probe)]
        (.dispose pullback)
        (np/sum (np/multiply row probe))))))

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

;; D2L 26.4.2 Ornstein-Uhlenbeck Process
(defn ou-exact-step
  "Mean transition for OU: mu+(x0-mu)*exp(-theta*h)."
  [state theta long-run-mean step-size]
  (jax/scoped
    #(np/add long-run-mean
       (np/multiply (np/subtract state long-run-mean)
                    (np/exp (np/negative (np/multiply theta step-size)))))))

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

;; D2L 26.6.1.1 Implicit score matching (Gaussian data, model s_w=-x/w)
(defn implicit-score-matching-gaussian
  "D2L 26.6.1.1: J(w)=E[s_w^2/2 + s_w']=v/(2w^2)-1/w for data N(0,v) and the
  model s_w(x)=-x/w. Its minimizer is w=v."
  [variance width]
  (jax/scoped
    (fn []
      (np/subtract (np/divide variance (np/multiply 2 (np/square width)))
                   (np/divide 1 width)))))

;; D2L 26.6.1.2 Denoising score matching target
(defn denoising-score-target
  "D2L 26.6.1.2: conditional score (x-x~)/sigma^2 = -eps/sigma of the noising
  kernel, the regression target of denoising score matching."
  [noise sigma]
  (np/divide (np/negative noise) sigma))

;; D2L 26.6.1.2 Example: the Gaussian
(defn gaussian-dsm-floor
  "D2L 26.6.1.2: smallest DSM regression error 1/sigma^2-1/(v+sigma^2) for
  data N(0,v) noised at level sigma."
  [variance sigma]
  (np/subtract (np/divide 1 (np/square sigma))
               (np/divide 1 (np/add variance (np/square sigma)))))

;; D2L 26.6.1.2 Posterior shrinkage (Tweedie's formula)
(defn gaussian-posterior-mean
  "D2L 26.6.1.2: E[x | x~] = v/(v+sigma^2)*x~ for data N(0,v)."
  [noisy variance sigma]
  (np/multiply (np/divide variance (np/add variance (np/square sigma))) noisy))

;; D2L 26.7.1.3 Score, Noise, and Velocity
(defn score-velocity
  "D2L 26.7.1.3: marginal velocity on the Gaussian path x_t=alpha*x0+sigma*eps,
  u=(alpha'/alpha)x-(sigma*sigma'-sigma^2*alpha'/alpha)*score."
  [x score alpha sigma alpha-rate sigma-rate]
  (jax/scoped
    (fn []
      (let [ratio (/ alpha-rate alpha)
            coefficient (- (* sigma sigma-rate) (* sigma sigma ratio))]
        (np/subtract (np/multiply ratio x)
                     (np/multiply coefficient score))))))

;; D2L 26.7.1.4 Example: Two Points in One Dimension
(defn two-point-velocity
  "D2L 26.7.1.4: u_t(x)=(x-a*tanh((1-t)*a*x/t^2))/t for data at +-a and
  independent N(0,1) noise on the straight path."
  [x time half-width]
  (jax/scoped
    (fn []
      (let [argument (np/divide (np/multiply (* (- 1 time) half-width) x)
                                (* time time))]
        (np/divide (np/subtract x (np/multiply half-width (np/tanh argument)))
                   time)))))

;; D2L 26.7.2 Rectified Flow / Flow Matching Transport
;; D2L 26.7.2.1 Straight Paths and Their Crossings
(defn rectified-flow-loss
  "D2L 26.7.2.1: Monte Carlo rectified-flow loss
  mean ||u(x_t,t)-(eps-x0)||^2 on x_t=(1-t)x0+t*eps for a velocity model
  (fn [x t])."
  [velocity x0 noise time]
  (jax/scoped
    (fn []
      (let [xt (np/add (np/multiply (- 1 time) x0) (np/multiply time noise))]
        (np/mean (np/square (np/subtract (velocity xt time)
                                         (np/subtract noise x0))))))))

;; D2L 26.7.3.1 Couplings and the Wasserstein Distance
(defn gaussian-wasserstein-squared
  "D2L 26.7.3.1: W2^2(N(0,1), N(m,s^2)) = m^2+(s-1)^2 (sorted pairing)."
  [mean scale]
  (np/add (np/square mean) (np/square (np/subtract scale 1))))

;; D2L 26.7.3.1 Kinetic energy of a Gaussian flow
(defn gaussian-flow-kinetic-energy
  "D2L 26.7.3.1: integral of (ds/dt)^2 over [0,1] for marginals N(0,s_t^2),
  by a left-endpoint sum over steps intervals of the width function."
  [width steps]
  (let [h (/ 1 steps)]
    (reduce + (for [i (range steps)]
                (let [d (- (width (* (inc i) h)) (width (* i h)))]
                  (/ (* d d) h))))))
