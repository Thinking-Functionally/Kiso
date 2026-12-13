(ns jax.runtime
  (:require [clojure.string :as str]
            [jax.bridge :as bridge]))

(def ^:dynamic *scope* nil)

(defn jax-array? [x]
  (and (some? x)
       (identical? "object" (js* "typeof x"))
       (fn? (.-dispose x))
       (.isArray js/Array (.-shape x))
       (some? (.-dtype x))))

(defn retain [x]
  (if (jax-array? x) (.-ref x) x))

(defn ref-count [x]
  (when-not (jax-array? x)
    (throw (js/Error. "Expected a jax-js Array or tracer")))
  (.-refCount x))

(defn tree-map
  ([f tree]
   (cond
     (nil? tree) nil
     (jax-array? tree) (f tree)
     (map? tree) (reduce-kv (fn [m k v] (assoc m k (tree-map f v))) tree tree)
     (vector? tree) (mapv #(tree-map f %) tree)
     (.isArray js/Array tree) (into-array (mapv #(tree-map f %) tree))
     (and (some? tree) (identical? js/Object (.-constructor tree)))
     (let [out (js-obj)]
       (doseq [k (js-keys tree)]
         (aset out k (tree-map f (aget tree k))))
       out)
     (sequential? tree) (doall (map #(tree-map f %) tree))
     :else (f tree)))
  ([f tree & trees]
   (cond
     (nil? tree) nil
     (map? tree)
     (reduce-kv
       (fn [m k v]
         (assoc m k (apply tree-map f v (map #(get % k) trees))))
       tree
       tree)
     (vector? tree)
     (apply mapv (fn [& xs] (apply tree-map f xs)) tree trees)
     (sequential? tree)
     (doall (apply map (fn [& xs] (apply tree-map f xs)) tree trees))
     :else (apply f tree trees))))

(defn retain-tree [tree]
  (cond
    (jax-array? tree) (retain tree)
    (map? tree) (reduce-kv (fn [m k v] (assoc m k (retain-tree v))) tree tree)
    (vector? tree) (mapv retain-tree tree)
    (.isArray js/Array tree) (into-array (mapv retain-tree tree))
    (and (some? tree) (identical? js/Object (.-constructor tree)))
    (let [out (js-obj)]
      (doseq [k (js-keys tree)]
        (aset out k (retain-tree (aget tree k))))
      out)
    :else tree))

(defn leaves [tree]
  (let [out (js* "[]")]
    (tree-map (fn [x] (.push out x) x) tree)
    (vec out)))

(defn array-leaves [tree]
  (vec (filter jax-array? (leaves tree))))

(defn track! [tree]
  (when-let [scope *scope*]
    (doseq [x (array-leaves tree)]
      (.push scope x)))
  tree)

(defn- dispose-after-error! [x]
  (try
    (.dispose x)
    (catch :default _ nil)))

(defn dispose [tree]
  (doseq [x (array-leaves tree)]
    (.dispose x))
  nil)

(defn- finalize! [owned result]
  (let [needed (js/Map.)]
    (doseq [x (array-leaves result)]
      (.set needed x (inc (or (.get needed x) 0))))
    (doseq [x owned]
      (let [n (or (.get needed x) 0)]
        (if (pos? n)
          (.set needed x (dec n))
          (.dispose x))))
    (.forEach needed
              (fn [n x]
                (dotimes [_ n]
                  (retain x))))
    result))

(defn- run-owned [owned f]
  (let [result (try
                 (binding [*scope* owned]
                   (f))
                 (catch :default error
                   (doseq [x owned]
                     (dispose-after-error! x))
                   (throw error)))]
    (finalize! owned result)))

(defn scoped [f]
  (track! (run-owned (js* "[]") f)))

(defn tree->js [tree]
  (clj->js tree))

(defn js->tree [tree]
  (cond
    (jax-array? tree) tree
    (.isArray js/Array tree) (mapv js->tree tree)
    (and (some? tree) (identical? js/Object (.-constructor tree)))
    (js->clj tree :keywordize-keys true)
    :else tree))

(defn- key->js [k]
  (if (keyword? k)
    (let [n (name k)
          prefix (namespace k)]
      (if prefix (str prefix "/" n) n))
    (str k)))

(defn- camel [s]
  (str/replace s #"-(\w)" (fn [[_ c]] (str/upper-case c))))

(def ^:private dtype-names
  #{"float16" "float32" "float64" "int8" "int16" "int32" "uint8" "uint16" "uint32" "bool"})

(defn- keyword->js [k]
  (let [n (name k)
        dtype (aget bridge/numpy n)]
    (if (contains? dtype-names n)
      (if (some? dtype) dtype n)
      n)))

(declare options-value->js)

(defn- options->js [options]
  (let [out (js-obj)]
    (reduce-kv
      (fn [_ k v]
        (aset out (camel (key->js k)) (options-value->js v)))
      nil
      options)
    out))

(defn- options-value->js [v]
  (cond
    (jax-array? v) (retain v)
    (keyword? v) (keyword->js v)
    (map? v)
    (let [out (js-obj)]
      (reduce-kv (fn [_ k x] (aset out (key->js k) (options-value->js x))) nil v)
      out)
    (sequential? v) (into-array (mapv options-value->js v))
    :else v))

(defn- transform-options->js [options]
  (if (map? options) (options->js options) (options-value->js options)))

(defn- arg->js [x]
  (cond
    (jax-array? x) (retain x)
    (keyword? x) (keyword->js x)
    (map? x) (options->js x)
    (sequential? x) (into-array (mapv arg->js x))
    :else x))

(defn- call-op [target name args]
  (let [f (aget target name)]
    (when-not (fn? f)
      (throw (js/Error. (str "jax-js has no function named " name))))
    (track! (js->tree (.apply f target (into-array (mapv arg->js args)))))))

(defn once-async [f]
  (let [pending (atom nil)]
    (fn [& args]
      (or @pending
          (let [promise (.resolve js/Promise (apply f args))]
            (reset! pending promise)
            promise)))))

(defn init [& backends]
  (.then
    (.apply bridge/init nil (into-array (mapv name backends)))
    (fn [ds] (mapv keyword ds))))

(declare set-default-device)

(def ^:private preferred-devices [:webgpu :wasm :webgl :cpu])

(defn- first-available [available priority]
  (some #(when (some #{%} available) %) priority))

(defn- initialize-best [priority]
  (-> (init)
      (.then
        (fn [available]
          (let [selected (first-available available priority)]
            (when-not selected
              (throw (js/Error.
                       (str "No usable jax-js backend was initialized. Preferred: "
                            (pr-str priority) ", available: " (pr-str available)))))
            (set-default-device selected))))))

(def ^:private initialize-best-once
  (once-async #(initialize-best preferred-devices)))

(defn init-best
  ([] (initialize-best-once))
  ([priority] (initialize-best priority)))

(defn devices []
  (mapv keyword bridge/devices))

(defn default-device []
  (keyword (bridge/defaultDevice)))

(defn set-default-device [value]
  (keyword (bridge/defaultDevice (if (keyword? value) (name value) value))))

(defn device-put [tree value]
  (.then
    (bridge/devicePut (tree->js (retain-tree tree))
                      (if (keyword? value) (name value) value))
    (fn [result] (track! (js->tree result)))))

(defn item [x]
  (.item (retain x)))

(defn block-until-ready [tree]
  (.then
    (bridge/blockUntilReady (tree->js tree))
    (fn [result] (js->tree result))))

(defn array
  ([values] (array values nil))
  ([values options]
   (track!
     (let [f (.-array bridge/numpy)]
       (if (nil? options)
         (.call f bridge/numpy (clj->js values))
         (.call f bridge/numpy (clj->js values) (transform-options->js options)))))))

(defn add [x y] (call-op bridge/numpy "add" [x y]))
(defn multiply [x y] (call-op bridge/numpy "multiply" [x y]))
(defn square [x] (call-op bridge/numpy "square" [x]))
(defn sum [x] (call-op bridge/numpy "sum" [x]))

(defn- read-array [x]
  (js->clj (.js (retain x))))

(defn shape [x] (vec (.-shape x)))

(defn dtype [x] (str (.-dtype x)))

(defn ndim [x] (count (shape x)))

(defn size [x] (reduce * 1 (shape x)))

(defn device [x] (keyword (str (.-device x))))

(defn to-clj [tree]
  (tree-map #(if (jax-array? %) (read-array %) %) tree))

(defn lift-fn [f]
  (fn [& js-args]
    (let [args (mapv js->tree js-args)
          owned (into-array (array-leaves args))]
      (tree->js (run-owned owned #(apply f args))))))

(defn lower-fn [js-f]
  (let [wrapped (fn [& args]
                  (track!
                    (js->tree
                      (.apply js-f nil (into-array (mapv #(tree->js (retain-tree %)) args))))))]
    (when (fn? (.-dispose js-f))
      (set! (.-dispose wrapped) (.bind (.-dispose js-f) js-f)))
    wrapped))

(defn grad
  ([f] (grad f nil))
  ([f options]
   (lower-fn
     (if (nil? options)
       (bridge/grad (lift-fn f))
       (bridge/grad (lift-fn f) (transform-options->js options))))))

(defn- transform [raw-transform f options]
  (let [raw-fn (if (nil? options)
                 (raw-transform (lift-fn f))
                 (raw-transform (lift-fn f) (transform-options->js options)))]
    (lower-fn raw-fn)))

(defn jit
  ([f] (jit f nil))
  ([f options]
   (transform bridge/jit f options)))

(defn vmap
  ([f] (vmap f nil))
  ([f options]
   (transform bridge/vmap f options)))

(def raw bridge/raw)
(def raw-numpy bridge/numpy)
(def raw-nn bridge/nn)
(def raw-random bridge/random)

(defn call-root [name & args]
  (call-op bridge/raw (str name) args))

(defn call-numpy [name & args]
  (call-op bridge/numpy (str name) args))

(defn call-nn [name & args]
  (call-op bridge/nn (str name) args))

(defn call-random [name & args]
  (call-op bridge/random (str name) args))

(defn invoke-method [array method & args]
  (let [f (aget array method)]
    (when-not (fn? f)
      (throw (js/Error. (str "jax Array has no method named " method))))
    (track!
      (js->tree
        (.apply f (retain array) (into-array (mapv arg->js args)))))))

(defn value-and-grad
  ([f] (value-and-grad f nil))
  ([f options]
   (transform bridge/valueAndGrad f options)))

(defn to-clj-async [tree]
  (let [xs (leaves tree)
        promises (into-array
                   (mapv
                     (fn [x]
                       (if (jax-array? x)
                         (.jsAsync (retain x))
                         (.resolve js/Promise x)))
                     xs))]
    (.then
      (.all js/Promise promises)
      (fn [values]
        (let [i (atom -1)]
          (tree-map (fn [_] (js->tree (aget values (swap! i inc)))) tree))))))

(defn jvp
  ([f primals tangents] (jvp f primals tangents nil))
  ([f primals tangents options]
   (let [args [(lift-fn f)
               (tree->js (retain-tree primals))
               (tree->js (retain-tree tangents))]]
     (track!
       (js->tree
         (.apply bridge/jvp nil
           (into-array
             (if (nil? options)
               args
               (conj args (transform-options->js options))))))))))

(defn vjp
  ([f primals] (vjp f primals nil))
  ([f primals options]
   (let [args [(lift-fn f) (tree->js (retain-tree primals))]
         result (.apply bridge/vjp nil
                  (into-array
                    (if (nil? options)
                      args
                      (conj args (transform-options->js options)))))]
     (cond-> [(track! (js->tree (aget result 0)))
              (lower-fn (aget result 1))]
       (>= (alength result) 3)
       (conj (track! (js->tree (aget result 2))))))))

(defn jacfwd [f]
  (lower-fn (bridge/jacfwd (lift-fn f))))

(defn jacrev [f]
  (lower-fn (bridge/jacrev (lift-fn f))))

(defn hessian [f]
  (lower-fn (bridge/hessian (lift-fn f))))

(def raw-lax bridge/lax)
(def raw-profiler bridge/profiler)

(defn call-lax [name & args]
  (call-op bridge/lax (str name) args))

(defn profiler-start []
  (.startTrace bridge/profiler))

(defn profiler-stop []
  (.stopTrace bridge/profiler))

(def raw-linalg bridge/numpyLinalg)
(def raw-fft bridge/numpyFft)

(defn call-linalg [name & args]
  (call-op bridge/numpyLinalg (str name) args))

(defn call-fft [name & args]
  (call-op bridge/numpyFft (str name) args))
