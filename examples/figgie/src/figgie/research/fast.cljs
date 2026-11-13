(ns figgie.research.fast
  "Monomorphic two-argument arithmetic and array access for hot numeric loops.
  Kiso compiles + * < to variadic runtime calls and aget/aset to one shared function, which V8
  cannot specialise; these small functions are inlined by V8 into the loop bodies.")

(defn f+ [a b] (js* "a + b"))
(defn f- [a b] (js* "a - b"))
(defn f* [a b] (js* "a * b"))
(defn f-div [a b] (js* "a / b"))
(defn f< [a b] (js* "a < b"))
(defn f> [a b] (js* "a > b"))
(defn f= [a b] (js* "a === b"))

;; One accessor pair per array kind keeps each element access monomorphic.
(defn f64-get [arr i] (js* "arr[i]"))
(defn f64-set [arr i v] (js* "arr[i] = v"))
(defn arr-get [arr i] (js* "arr[i]"))
(defn arr-set [arr i v] (js* "arr[i] = v"))

;; Whole-loop kernels: Kiso wraps every loop in closures, so the innermost numeric loops are
;; written once as plain JS statements. Arithmetic order matches the cljs definitions exactly.
(defn dot
  "Dot product of A[ao..ao+w) and B[bo..bo+w)."
  [A ao B bo w]
  (js* "(() => { let acc = 0; for (let j = 0; j < w; j++) acc += A[ao + j] * B[bo + j]; return acc; })()"))

(defn axpy-mean
  "G[go+j] += e * X[xo+j] / n for j in [0, w)."
  [G go X xo w e n]
  (js* "(() => { for (let j = 0; j < w; j++) G[go + j] += e * X[xo + j] / n; return null; })()"))
