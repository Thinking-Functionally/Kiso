(ns jax.example.mathematics.dynamics
  "Runnable deterministic examples following D2L Chapter 26, Dynamics.

  The numerical comparison starts with dx/dt=f(x,t) and contrasts forward
  Euler with fourth-order Runge-Kutta. Integrator inputs and outputs retain
  jax ownership, so internal stage states are disposed by a scoped computation."
  (:require [jax.core :as jax]
            [jax.numpy :as np]))

(defn exponential-decay
  "Returns the vector field f(x,t)=rate*x for constant linear dynamics."
  [rate]
  (fn [x _time] (np/multiply rate x)))

(defn euler-step
  "Advances x by one explicit Euler step: x+h*f(x,t)."
  [field x step-size]
  (jax/scoped
    (fn []
      (np/add x (np/multiply step-size (field x 0))))))

(defn rk4-step
  "Advances x by one classical fourth-order Runge-Kutta step."
  [field x step-size]
  (jax/scoped
    (fn []
      (let [half (np/multiply 0.5 step-size)
            k1 (field x 0)
            k2 (field (np/add x (np/multiply half k1)) half)
            k3 (field (np/add x (np/multiply half k2)) half)
            k4 (field (np/add x (np/multiply step-size k3)) step-size)
            weighted (np/add k1 (np/multiply 2 k2) (np/multiply 2 k3) k4)]
        (np/add x (np/multiply (np/divide step-size 6) weighted))))))

(def rotation-field
  "Rotation vector field dx/dt=(-y,x), a divergence-free flow."
  (let [rotation (np/array [[0 -1] [1 0]])]
    (fn [x _time] (np/matmul rotation x))))

(defn integrate
  "Applies a one-step solver repeatedly while disposing generated history."
  [step field initial step-size steps]
  (loop [state initial index 0]
    (if (>= index steps)
      state
      (let [next-state (step field state step-size)]
        (when (pos? index) (jax/dispose state))
        (recur next-state (inc index))))))

(defn euler-maruyama-step
  "Euler-Maruyama: x+h*f(x,t)+sigma*sqrt(h)*standard-noise."
  [drift state standard-noise step-size diffusion]
  (jax/scoped
    (fn []
      (np/add
        (euler-step drift state step-size)
        (np/multiply (np/multiply diffusion (np/sqrt step-size))
                     standard-noise)))))

(defn stability-multiplier
  "Euler amplification factor 1+h*lambda for a linear mode."
  [eigenvalue step-size]
  (np/add 1 (np/multiply eigenvalue step-size)))

(defn ou-exact-step
  "Mean transition for OU: mu+(x0-mu)*exp(-theta*h)."
  [state theta long-run-mean step-size]
  (jax/scoped
    #(np/add long-run-mean
       (np/multiply (np/subtract state long-run-mean)
                    (np/exp (np/negative (np/multiply theta step-size)))))))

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

(def neural-ode-one-step-rate-gradient
  "Reverse-mode autodiff of a one-step RK4 Neural ODE objective.

  jax/grad differentiates the RK4 stage graph with respect to rate. This is
  deliberately one fixed step; a continuous-adjoint solver is a separate
  numerical system and is not represented by this function."
  (jax/grad
    (fn [rate step-size]
      (neural-ode-one-step-loss rate step-size))))
