(ns jax.numpy
  "Ownership-safe NumPy-style operations over jax-js arrays.

  Array arguments are retained before every wrapped call, so passing an array
  does not invalidate the caller's reference. Results carry a caller-owned
  reference and must be disposed directly or returned from jax.core/scoped.
  Kiso vectors are converted to JS arrays, maps to option objects, and keyword
  dtype values to jax-js dtype constants.

  Most functions mirror jax-js names. add/subtract/multiply/divide additionally
  support variadic use; their intermediate values are collected by an internal
  scope. Use call for an operation that is not explicitly wrapped. raw exposes
  the original jax-js numpy module for cases where the wrapper is unsuitable."
  (:refer-clojure :exclude [array + - * / < > <= >= max min abs mod identity sort])
  (:require [jax.runtime :as rt]))

(def raw rt/raw-numpy)
(def array rt/array)
(def call rt/call-numpy)
(def invoke-method rt/invoke-method)

(defn add
  "Adds values without consuming array arguments.

  Zero arguments return 0; one argument is returned unchanged. More than two
  arguments are folded in an internal scope so fold intermediates are disposed."
  ([] 0)
  ([x] x)
  ([x y] (rt/call-numpy "add" x y))
  ([x y & more]
   (rt/scoped #(reduce add (add x y) more))))
(declare negative reciprocal)

(defn subtract
  "Negates one value or subtracts successive values with scoped intermediates."
  ([x] (negative x))
  ([x y] (rt/call-numpy "subtract" x y))
  ([x y & more]
   (rt/scoped #(reduce subtract (subtract x y) more))))

(defn multiply
  "Multiplies values without consuming caller arrays; folds inside a scope."
  ([] 1)
  ([x] x)
  ([x y] (rt/call-numpy "multiply" x y))
  ([x y & more]
   (rt/scoped #(reduce multiply (multiply x y) more))))

(defn divide
  "Takes a reciprocal for one value or divides successive values with cleanup."
  ([x] (reciprocal x))
  ([x y] (rt/call-numpy "divide" x y))
  ([x y & more]
   (rt/scoped #(reduce divide (divide x y) more))))
(defn negative [x] (rt/call-numpy "negative" x))
(defn reciprocal [x] (rt/call-numpy "reciprocal" x))
(defn square [x] (rt/call-numpy "square" x))
(defn sum [& args] (apply rt/call-numpy "sum" args))
(defn prod [& args] (apply rt/call-numpy "prod" args))
(defn mean [& args] (apply rt/call-numpy "mean" args))
(defn max [& args] (apply rt/call-numpy "max" args))
(defn min [& args] (apply rt/call-numpy "min" args))
(defn variance [& args] (apply rt/call-numpy "var_" args))
(defn std [& args] (apply rt/call-numpy "std" args))

(defn zeros [& args] (apply rt/call-numpy "zeros" args))
(defn ones [& args] (apply rt/call-numpy "ones" args))
(defn full [& args] (apply rt/call-numpy "full" args))
(defn arange [& args] (apply rt/call-numpy "arange" args))
(defn linspace [& args] (apply rt/call-numpy "linspace" args))
(defn identity [& args] (apply rt/call-numpy "identity" args))

(defn eye [& args] (apply rt/call-numpy "eye" args))
(defn zeros-like [& args] (apply rt/call-numpy "zerosLike" args))
(defn ones-like [& args] (apply rt/call-numpy "onesLike" args))
(defn full-like [& args] (apply rt/call-numpy "fullLike" args))

(defn abs [x] (rt/call-numpy "abs" x))
(defn sign [x] (rt/call-numpy "sign" x))
(defn exp [x] (rt/call-numpy "exp" x))
(defn expm1 [x] (rt/call-numpy "expm1" x))
(defn log [x] (rt/call-numpy "log" x))
(defn log1p [x] (rt/call-numpy "log1p" x))
(defn sqrt [x] (rt/call-numpy "sqrt" x))
(defn power [x y] (rt/call-numpy "power" x y))
(defn sin [x] (rt/call-numpy "sin" x))
(defn cos [x] (rt/call-numpy "cos" x))
(defn tan [x] (rt/call-numpy "tan" x))
(defn tanh [x] (rt/call-numpy "tanh" x))
(defn sigmoid [x] (rt/call-numpy "sigmoid" x))
(defn floor [x] (rt/call-numpy "floor" x))
(defn ceil [x] (rt/call-numpy "ceil" x))
(defn round [x] (rt/call-numpy "round" x))
(defn maximum [x y] (rt/call-numpy "maximum" x y))
(defn minimum [x y] (rt/call-numpy "minimum" x y))
(defn clip [& args] (apply rt/call-numpy "clip" args))
(defn where [& args] (apply rt/call-numpy "where" args))

(defn equal [x y] (rt/call-numpy "equal" x y))
(defn not-equal [x y] (rt/call-numpy "notEqual" x y))
(defn greater [x y] (rt/call-numpy "greater" x y))
(defn greater-equal [x y] (rt/call-numpy "greaterEqual" x y))
(defn less [x y] (rt/call-numpy "less" x y))
(defn less-equal [x y] (rt/call-numpy "lessEqual" x y))
(defn logical-and [x y] (rt/call-numpy "logicalAnd" x y))
(defn logical-or [x y] (rt/call-numpy "logicalOr" x y))
(defn logical-not [x] (rt/call-numpy "logicalNot" x))

(defn matmul [x y] (rt/call-numpy "matmul" x y))
(defn dot [x y] (rt/call-numpy "dot" x y))
(defn diag [& args] (apply rt/call-numpy "diag" args))

(defn outer [x y] (rt/call-numpy "outer" x y))
(defn tensordot [& args] (apply rt/call-numpy "tensordot" args))
(defn einsum [& args] (apply rt/call-numpy "einsum" args))
(defn reshape [& args] (apply rt/call-numpy "reshape" args))
(defn transpose [& args] (apply rt/call-numpy "transpose" args))
(defn concatenate [& args] (apply rt/call-numpy "concatenate" args))
(defn stack [& args] (apply rt/call-numpy "stack" args))
(defn squeeze [& args] (apply rt/call-numpy "squeeze" args))
(defn expand-dims [& args] (apply rt/call-numpy "expandDims" args))
(defn broadcast-to [& args] (apply rt/call-numpy "broadcastTo" args))
(defn sort [& args] (apply rt/call-numpy "sort" args))

(defn tile [& args] (apply rt/call-numpy "tile" args))
(defn split [& args] (apply rt/call-numpy "split" args))
(defn astype [& args] (apply rt/call-numpy "astype" args))
