(ns jax.runtime-test
  "Kiso assertions for the move-semantics ownership boundary.

  Checks verify that wrapper calls retain caller inputs, transforms lower and
  lift pytrees, and scope/compiled-function disposal preserve ownership.
  Vitest is only the test host."
  (:require [jax.runtime :as rt]))

(defn- shows? [expected x] (= expected (pr-str (rt/to-clj x))))

(defn scoped-result-check []
  (let [x (rt/array [1 2])
        result (rt/scoped #(rt/add x 2))
        ok (and (= 1 (rt/ref-count x))
                (shows? "[3 4]" result))]
    (rt/dispose result)
    (rt/dispose x)
    ok))

(defn grad-params-tree-check []
  (let [params {:w (rt/array [1 2])}
        loss (fn [tree] (rt/sum (rt/square (get tree :w))))
        gradient ((rt/grad loss) params)
        ok (and (= 1 (rt/ref-count (:w params)))
                (shows? "{:w [2 4]}" gradient))]
    (rt/dispose gradient)
    (rt/dispose params)
    ok))

(defn jit-vmap-check []
  (let [x (rt/array [1 2 3])
        f (fn [value] (rt/add (rt/square value) 1))
        compiled (rt/jit f)
        vectorized (rt/vmap f)
        compiled-result (compiled x)
        vectorized-result (vectorized x)
        ok (and (shows? "[2 5 10]" compiled-result)
                (shows? "[2 5 10]" vectorized-result)
                (= 1 (rt/ref-count x)))]
    (.dispose compiled)
    (rt/dispose [x compiled-result vectorized-result])
    ok))

(defn static-argnums-check []
  (let [static-type (atom nil)
        compiled (rt/jit
                   (fn [x n]
                     (reset! static-type (js/typeof n))
                     (rt/add x n))
                   {:static-argnums [1]})
        x (rt/array [1 2])
        result (compiled x 7)
        ok (and (= "number" @static-type)
                (shows? "[8 9]" result))]
    (.dispose compiled)
    (rt/dispose [x result])
    ok))

(defn jvp-check []
  (let [x (rt/array [2 3])
        tangent (rt/array [1 4])
        result (rt/jvp (fn [value] (rt/multiply value value)) [x] [tangent])
        ok (and (shows? "[4 9]" (nth result 0))
                (shows? "[4 24]" (nth result 1))
                (= 1 (.-refCount x))
                (= 1 (.-refCount tangent)))]
    (rt/dispose [x tangent result])
    ok))

(defn vjp-check []
  (let [x (rt/array [2 3])
        cotangent (rt/array 1)
        result (rt/vjp (fn [value] (rt/sum (rt/square value))) [x])
        output (nth result 0)
        pullback (nth result 1)
        gradient (pullback cotangent)
        shown (shows? "[[4 6]]" gradient)]
    (.dispose pullback)
    (let [ok (and shown
                  (= 1 (.-refCount x))
                  (= 1 (.-refCount cotangent)))]
      (rt/dispose [x cotangent output gradient])
      ok)))

(defn jacobian-hessian-check []
  (let [x (rt/array [2 3])
        jacobian ((rt/jacfwd (fn [value] (rt/multiply value value))) x)
        h ((rt/hessian (fn [value] (rt/sum (rt/square value)))) x)
        ok (and (shows? "[[4 0] [0 6]]" jacobian)
                (shows? "[[2 0] [0 2]]" h)
                (= 1 (.-refCount x)))]
    (rt/dispose [x jacobian h])
    ok))

(def cases
  [["keeps caller inputs alive and transfers only the scoped result" scoped-result-check]
   ["lifts gradients over a params tree without consuming caller arrays" grad-params-tree-check]
   ["keeps inputs alive through jit and vmap" jit-vmap-check]
   ["camel-cases kebab transform options" static-argnums-check]
   ["computes a jvp over primals and tangent trees" jvp-check]
   ["wraps vjp pullbacks as ownership-safe Clojure callables" vjp-check]
   ["exposes Jacobian and Hessian transforms" jacobian-hessian-check]])

(defn titles
  "Check titles as a JS array, in section order."
  []
  (to-array (mapv first cases)))

(defn run-check
  "Runs the check at index i and returns whether it passed."
  [i]
  (true? ((second (nth cases i)))))
