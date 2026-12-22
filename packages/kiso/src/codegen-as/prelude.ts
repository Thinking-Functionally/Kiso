// AS prelude: clojure.core / clojure.set functions written in Kiso itself. Only the definitions a
// program actually references (transitively) are linked in, and a program's own top-level
// definitions always win. Everything here must stay inside the AS-supported subset.

import { readAllStr } from '../reader/reader.js';
import { isCoreNs, publicNs, type Form } from '../reader/form.js';

const PRELUDE = `
(defn byte [x] x)
(defn float [x] x)
(defn double [x] x)
(defn unchecked-byte [x] x)
(defn unchecked-char [x] x)
(defn unchecked-short [x] x)
(defn unchecked-int [x] x)
(defn unchecked-long [x] x)
(defn unchecked-float [x] x)
(defn unchecked-double [x] x)
(defn unchecked-inc [x] (inc x))
(defn unchecked-inc-int [x] (inc x))
(defn unchecked-dec [x] (dec x))
(defn unchecked-dec-int [x] (dec x))
(defn unchecked-negate [x] (- x))
(defn unchecked-negate-int [x] (- x))
(defn unchecked-add [a b] (+ a b))
(defn unchecked-add-int [a b] (+ a b))
(defn unchecked-subtract [a b] (- a b))
(defn unchecked-subtract-int [a b] (- a b))
(defn unchecked-multiply [a b] (* a b))
(defn unchecked-multiply-int [a b] (* a b))
(defn unchecked-divide-int [a b] (/ a b))
(defn unchecked-remainder-int [a b] (mod a b))
(defn js-mod [a b] (rem a b))
(defn force [x] (if (delay? x) (deref x) x))
(defn reset-vals! [a v] (let [old (deref a)] [old (reset! a v)]))
(defn swap-vals! [a f & args] (let [old (deref a)] [old (reset! a (apply f old args))]))
(defn compare-and-set! [a expected v] (if (= (deref a) expected) (do (reset! a v) true) false))
(defn kiso-array
  ([x] (if (number? x) (into-array (vec (repeat x nil))) (into-array x)))
  ([n init] (into-array (if (seq? init) (take n init) (vec (repeat n init))))))
(defn int-array ([x] (kiso-array x)) ([n init] (kiso-array n init)))
(defn long-array ([x] (kiso-array x)) ([n init] (kiso-array n init)))
(defn double-array ([x] (kiso-array x)) ([n init] (kiso-array n init)))
(defn object-array ([x] (kiso-array x)) ([n init] (kiso-array n init)))
(defn make-array
  ([n] (kiso-array n))
  ([_ n] (kiso-array n)))
(defn newline [] (print "\\n"))
(defn flush [] nil)
(defn any? [x] true)
(defn infinite? [x] (or (= x ##Inf) (= x ##-Inf)))
(defn double? [x] (number? x))
(defn int? [x] (and (integer? x) (<= -9007199254740991 x 9007199254740991)))
(defn pos-int? [x] (and (int? x) (pos? x)))
(defn neg-int? [x] (and (int? x) (neg? x)))
(defn nat-int? [x] (and (int? x) (not (neg? x))))
(defn ident? [x] (or (keyword? x) (symbol? x)))
(defn simple-ident? [x] (and (ident? x) (nil? (namespace x))))
(defn qualified-ident? [x] (and (ident? x) (some? (namespace x))))
(defn simple-keyword? [x] (and (keyword? x) (nil? (namespace x))))
(defn qualified-keyword? [x] (and (keyword? x) (some? (namespace x))))
(defn simple-symbol? [x] (and (symbol? x) (nil? (namespace x))))
(defn qualified-symbol? [x] (and (symbol? x) (some? (namespace x))))
(defn keyword-identical? [a b] (and (keyword? a) (= a b)))
(defn symbol-identical? [a b] (and (symbol? a) (= a b)))
(defn list*
  ([args] (seq args))
  ([a args] (cons a (seq args)))
  ([a b args] (cons a (cons b (seq args))))
  ([a b c args] (cons a (cons b (cons c (seq args)))))
  ([a b c d & more] (cons a (cons b (cons c (cons d (apply list* more)))))))
(defn nthrest [coll n]
  (loop [n n xs coll]
    (if (and (pos? n) (seq xs)) (recur (dec n) (rest xs)) xs)))
(defn tree-seq [branch? children root]
  (kiso-tree-walk branch? children root))
(defn kiso-tree-walk [branch? children node]
  (lazy-seq
   (cons node (when (branch? node)
                (mapcat (fn [c] (kiso-tree-walk branch? children c)) (children node))))))
(defn replace [smap coll]
  (let [swap (fn [x] (if (contains? smap x) (get smap x) x))]
    (if (vector? coll) (mapv swap coll) (map swap coll))))
(defn replicate [n x] (take n (repeat x)))
(defn splitv-at [n coll] [(vec (take n coll)) (drop n coll)])
(defn partitionv
  ([n coll] (map vec (partition n coll)))
  ([n step coll] (map vec (partition n step coll)))
  ([n step pad coll] (map vec (partition n step pad coll))))
(defn partitionv-all
  ([n coll] (map vec (partition-all n coll)))
  ([n step coll] (map vec (partition-all n step coll))))
(defn bounded-count [n coll]
  (if (counted? coll)
    (count coll)
    (loop [i 0 s (seq coll)]
      (if (and s (< i n)) (recur (inc i) (next s)) i))))
(defn run! [proc coll] (loop [s (seq coll)] (when s (proc (first s)) (recur (next s)))))
(defn update-keys [m f] (reduce (fn [acc k] (assoc acc (f k) (get m k))) {} (keys m)))
(defn update-vals [m f] (reduce (fn [acc k] (assoc acc k (f (get m k)))) {} (keys m)))
(defn random-sample [prob coll] (filter (fn [_] (< (rand) prob)) coll))
(defn parse-boolean [s] (case s "true" true "false" false nil))
(defn nnext [xs] (next (next xs)))
(defn ffirst [xs] (first (first xs)))
(defn fnext [xs] (first (next xs)))
(defn not-empty [c] (if (seq c) c nil))
(defn constantly [x] (fn [& _] x))
(defn complement [f] (fn [& args] (not (apply f args))))
(defn comp
  ([] identity)
  ([f] f)
  ([f g] (fn [& args] (f (apply g args))))
  ([f g & more] (reduce comp (comp f g) more)))
(defn partial
  ([f] f)
  ([f a] (fn [& args] (apply f a args)))
  ([f a b] (fn [& args] (apply f a b args)))
  ([f a b c] (fn [& args] (apply f a b c args))))
(defn juxt
  ([f] (fn [& args] [(apply f args)]))
  ([f g] (fn [& args] [(apply f args) (apply g args)]))
  ([f g h] (fn [& args] [(apply f args) (apply g args) (apply h args)])))
(defn fnil
  ([f x] (fn [a & more] (apply f (if (nil? a) x a) more)))
  ([f x y] (fn [a b & more] (apply f (if (nil? a) x a) (if (nil? b) y b) more))))
(defn min-key [f x & more]
  (reduce (fn [best y] (if (< (f best) (f y)) best y)) x more))
(defn max-key [f x & more]
  (reduce (fn [best y] (if (> (f best) (f y)) best y)) x more))
(defn kiso-distinct [coll seen]
  (lazy-seq
   (loop [s (seq coll)]
     (when s
       (let [x (first s)]
         (if (contains? seen x)
           (recur (next s))
           (cons x (kiso-distinct (rest s) (conj seen x)))))))))
(defn distinct [coll]
  ;; CLJS destructures with nth, so unordered collections are an error
  (lazy-seq (nth coll 0 nil) (kiso-distinct coll #{})))
(defn dedupe [coll]
  (loop [xs (seq coll) prev :kiso/none out []]
    (if xs
      (let [x (first xs)]
        (if (= x prev) (recur (next xs) prev out) (recur (next xs) x (conj out x))))
      out)))
(defn group-by [f coll]
  (reduce (fn [m x] (let [k (f x)] (assoc m k (conj (get m k []) x)))) {} coll))
(defn frequencies [coll]
  (reduce (fn [m x] (assoc m x (inc (get m x 0)))) {} coll))
(defn zipmap [ks vs]
  (loop [m {} ks (seq ks) vs (seq vs)]
    (if (and ks vs)
      (recur (assoc m (first ks) (first vs)) (next ks) (next vs))
      m)))
(defn butlast [coll]
  (loop [out [] s (seq coll)]
    (if (next s) (recur (conj out (first s)) (next s)) (seq out))))
(defn drop-last
  ([coll] (drop-last 1 coll))
  ([n coll] (let [v (vec coll)] (take (max 0 (- (count v) n)) v))))
(defn take-last [n coll] (let [v (vec coll)] (drop (max 0 (- (count v) n)) v)))
(defn take-nth [n coll]
  (loop [xs (seq coll) out []]
    (if xs (recur (nthnext xs n) (conj out (first xs))) out)))
(defn nthnext [coll n]
  (loop [xs (seq coll) n n] (if (and xs (pos? n)) (recur (next xs) (dec n)) xs)))
(defn split-at [n coll] [(vec (take n coll)) (vec (drop n coll))])
(defn split-with [pred coll] [(vec (take-while pred coll)) (vec (drop-while pred coll))])
(defn partition
  ([n coll] (partition n n coll))
  ([n step coll]
   (lazy-seq
    (when-let [s (seq coll)]
      (let [part (take n s)]
        (when (= n (count part)) (cons part (partition n step (drop step s))))))))
  ([n step pad coll]
   (lazy-seq
    (when-let [s (seq coll)]
      (let [part (take n s)]
        (if (= n (count part))
          (cons part (partition n step pad (drop step s)))
          (list (take n (concat part pad)))))))))
(defn partition-all
  ([n coll] (partition-all n n coll))
  ([n step coll]
   (lazy-seq
    (when-let [s (seq coll)]
      (cons (take n s) (partition-all n step (drop step s)))))))
(defn partition-by [f coll]
  (loop [xs (seq coll) out []]
    (if xs
      (let [k (f (first xs))
            run (vec (take-while (fn [y] (= (f y) k)) xs))]
        (recur (nthnext xs (count run)) (conj out run)))
      out)))
(defn reductions
  ([f coll] (if (seq coll) (reductions f (first coll) (rest coll)) [(f)]))
  ([f init coll]
   (loop [xs (seq coll) acc init out [init]]
     (if xs (let [a (f acc (first xs))] (recur (next xs) a (conj out a))) out))))
(defn map-indexed [f coll]
  (loop [xs (seq coll) i 0 out []]
    (if xs (recur (next xs) (inc i) (conj out (f i (first xs)))) out)))
(defn keep [f coll]
  (loop [xs (seq coll) out []]
    (if xs (let [v (f (first xs))] (recur (next xs) (if (nil? v) out (conj out v)))) out)))
(defn interleave [a b]
  (loop [xs (seq a) ys (seq b) out []]
    (if (and xs ys) (recur (next xs) (next ys) (conj (conj out (first xs)) (first ys))) out)))
(defn kiso-interpose-rest [sep coll]
  (lazy-seq
   (when-let [s (seq coll)]
     (cons sep (cons (first s) (kiso-interpose-rest sep (rest s)))))))
(defn interpose [sep coll]
  (lazy-seq
   (when-let [s (seq coll)]
     (cons (first s) (kiso-interpose-rest sep (rest s))))))
(defn flatten [x]
  (if (sequential? x) (vec (mapcat flatten x)) [x]))
(defn merge [& maps]
  (reduce (fn [acc m] (reduce (fn [a k] (assoc a k (get m k))) (or acc {}) (keys m))) nil (filter some? maps)))
(defn select-keys [m ks]
  (reduce (fn [acc k] (if (contains? m k) (assoc acc k (get m k)) acc)) {} ks))
(defn assoc-in [m ks v]
  (if (next ks) (assoc m (first ks) (assoc-in (get m (first ks)) (rest ks) v)) (assoc m (first ks) v)))
(defn update-in [m ks f & args]
  (assoc-in m ks (apply f (get-in m ks) args)))
(defn reduce-kv [f init m]
  (reduce (fn [acc k] (f acc k (get m k))) init (keys m)))
(defn repeatedly [n f] (vec (map (fn [_] (f)) (range n))))
(defn every-pred [p & ps] (fn [x] (and (p x) (every? (fn [q] (q x)) ps))))
(defn some-fn [p & ps] (fn [x] (or (p x) (some (fn [q] (q x)) ps))))
(defn not-any? [pred coll] (not (some pred coll)))
(defn not-every? [pred coll] (not (every? pred coll)))
(def __rng (atom 2463534242))
(defn rand-int [n]
  (let [x (mod (+ (* (deref __rng) 1103515245) 12345) 2147483648)]
    (reset! __rng x)
    (mod (quot x 65536) n)))
(defn shuffle [coll]
  (loop [v (vec coll) i (dec (count v))]
    (if (pos? i)
      (let [j (rand-int (inc i)) a (nth v i) b (nth v j)]
        (recur (assoc (assoc v i b) j a) (dec i)))
      v)))
(defn rand-nth [coll] (nth coll (rand-int (count coll))))
(defn keep-indexed [f coll]
  (loop [xs (seq coll) i 0 out []]
    (if xs (let [v (f i (first xs))] (recur (next xs) (inc i) (if (nil? v) out (conj out v)))) out)))
(defn run! [f coll] (doseq [x coll] (f x)) nil)
(defn subvec
  ([v start] (subvec v start (count v)))
  ([v start end] (vec (take (- end start) (drop start v)))))
(defn find [m k] (if (contains? m k) [k (get m k)] nil))
(defn nfirst [xs] (next (first xs)))
(defn trampoline [f & args]
  (loop [r (apply f args)] (if (fn? r) (recur (r)) r)))
(defn memoize [f]
  (let [cache (atom {})]
    (fn [& args]
      (let [hit (get (deref cache) args :kiso/none)]
        (if (= hit :kiso/none)
          (let [v (apply f args)] (swap! cache assoc args v) v)
          hit)))))
(defn print-str [& xs] (apply str (interpose " " (map str xs))))
(defn ifn? [x] (or (fn? x) (keyword? x) (symbol? x) (map? x) (set? x) (vector? x)))
(defn comparator [pred] (fn [a b] (cond (pred a b) -1 (pred b a) 1 :else 0)))
(defn rand ([] (/ (rand-int 1073741824) 1073741824)) ([n] (* n (rand))))
(defn distinct? [& xs] (= (count xs) (count (set xs))))
(defn sequence
  ([coll] (or (seq coll) ()))
  ([xf coll] (or (seq (into [] xf coll)) ())))
(defn rseq [v] (seq (reverse v)))
(defn bit-not [x] (- -1 x))
(defn vary-meta [obj f & args] (with-meta obj (apply f (meta obj) args)))
(defn alter-meta! [a f & args] (reset-meta! a (apply f (meta a) args)))
(defn sorted-map-by [cmp & kvs]
  (reduce (fn [m p] (assoc m (first p) (second p))) (sorted-map-empty-by cmp) (partition 2 kvs)))
(defn sorted-set-by [cmp & xs]
  (reduce conj (sorted-set-empty-by cmp) xs))
(defn prn-str [& xs] (str (apply pr-str xs) "\n"))
(defn println-str [& xs] (str (apply print-str xs) "\n"))
(defn merge-with [f & maps]
  (reduce (fn [acc m]
            (reduce (fn [a k] (if (contains? a k) (assoc a k (f (get a k) (get m k))) (assoc a k (get m k))))
                    (or acc {}) (keys m)))
          nil maps))
(defn map-xf [f]
  (fn [rf] (fn ([] (rf)) ([acc] (rf acc)) ([acc x] (rf acc (f x))))))
(defn filter-xf [pred]
  (fn [rf] (fn ([] (rf)) ([acc] (rf acc)) ([acc x] (if (pred x) (rf acc x) acc)))))
(defn take-xf [n]
  (fn [rf]
    (let [left (atom n)]
      (fn ([] (rf)) ([acc] (rf acc))
        ([acc x]
         (let [k (deref left)]
           (swap! left dec)
           (if (> k 1) (rf acc x) (if (= k 1) (ensure-reduced (rf acc x)) (ensure-reduced acc)))))))))
(defn completing
  ([f] (completing f identity))
  ([f cf] (fn ([] (f)) ([x] (cf x)) ([x y] (f x y)))))
(defn transduce
  ([xf f coll] (transduce xf f (f) coll))
  ([xf f init coll] (let [rf (xf f)] (rf (reduce rf init coll)))))
(defn into-xf [to xf from]
  (transduce xf (fn ([acc] acc) ([acc x] (conj acc x))) to from))
(defn cljset-rename-keys [m kmap]
  (reduce (fn [acc k]
            (if (contains? m k) (assoc acc (get kmap k) (get m k)) acc))
          (reduce dissoc m (keys kmap))
          (keys kmap)))
(defn cljset-map-invert [m] (reduce (fn [acc k] (assoc acc (get m k) k)) {} (keys m)))
(defn cljset-project [xrel ks] (set (map (fn [m] (select-keys m ks)) xrel)))
(defn cljset-rename [xrel kmap] (set (map (fn [m] (cljset-rename-keys m kmap)) xrel)))
(defn cljset-index [xrel ks]
  (reduce (fn [acc m] (let [k (select-keys m ks)] (assoc acc k (conj (get acc k #{}) m)))) {} xrel))
(defn cljwalk-walk [inner outer form]
  (if (list? form)
    (outer (apply list (map inner form)))
    (if (map? form)
      (outer (reduce (fn [m e] (let [r (inner e)] (assoc m (first r) (second r)))) {} form))
      (if (vector? form)
        (outer (mapv inner form))
        (if (set? form)
          (outer (set (map inner form)))
          (if (seq? form) (outer (doall (map inner form))) (outer form)))))))
(defn cljwalk-postwalk [f form] (cljwalk-walk (fn [x] (cljwalk-postwalk f x)) f form))
(defn cljwalk-prewalk [f form] (cljwalk-walk (fn [x] (cljwalk-prewalk f x)) identity (f form)))
(defn cljwalk-postwalk-replace [smap form]
  (cljwalk-postwalk (fn [x] (if (contains? smap x) (get smap x) x)) form))
(defn cljwalk-prewalk-replace [smap form]
  (cljwalk-prewalk (fn [x] (if (contains? smap x) (get smap x) x)) form))
(defn cljwalk-keywordize-keys [m]
  (cljwalk-postwalk
    (fn [x] (if (map? x) (reduce (fn [acc k] (assoc acc (if (string? k) (keyword k) k) (get x k))) {} (keys x)) x))
    m))
(defn cljwalk-stringify-keys [m]
  (cljwalk-postwalk
    (fn [x] (if (map? x) (reduce (fn [acc k] (assoc acc (if (keyword? k) (name k) k) (get x k))) {} (keys x)) x))
    m))
(defn cljset-union [& sets] (reduce (fn [acc s] (reduce conj acc s)) #{} sets))
(defn cljset-intersection [a & more]
  (reduce (fn [acc s] (reduce (fn [r x] (if (contains? s x) (conj r x) r)) #{} acc)) a more))
(defn cljset-difference [a & more]
  (reduce (fn [acc s] (reduce disj acc s)) a more))
(defn cljset-subset? [a b] (every? (fn [x] (contains? b x)) a))
(defn make-hierarchy [] {:parents {} :descendants {} :ancestors {}})
(defn hierarchy-link [m source sources target targets]
  (reduce (fn [ret k] (assoc ret k (reduce conj (get targets k #{}) (cons target (get targets target)))))
          m (cons source (get sources source))))
(defn isa-h? [h child parent]
  (or (= child parent)
      (contains? (get (:ancestors h) child #{}) parent)
      (and (vector? parent) (vector? child) (= (count parent) (count child))
           (loop [i 0]
             (if (= i (count parent))
               true
               (if (isa-h? h (nth child i) (nth parent i)) (recur (inc i)) false))))))
(defn derive-h [h tag parent]
  (if (contains? (get (:parents h) tag #{}) parent)
    h
    (if (= tag parent)
      (throw (ex-info "derive: tag and parent must differ" {}))
      (if (or (contains? (get (:ancestors h) tag #{}) parent) (contains? (get (:ancestors h) parent #{}) tag))
        (throw (ex-info "derive: cyclic hierarchy" {}))
        {:parents (assoc (:parents h) tag (conj (get (:parents h) tag #{}) parent))
         :ancestors (hierarchy-link (:ancestors h) tag (:descendants h) parent (:ancestors h))
         :descendants (hierarchy-link (:descendants h) parent (:ancestors h) tag (:descendants h))}))))
(defn underive-h [h tag parent]
  (let [rest-ps (disj (get (:parents h) tag #{}) parent)
        pm (if (seq rest-ps) (assoc (:parents h) tag rest-ps) (dissoc (:parents h) tag))]
    (reduce (fn [acc e] (reduce (fn [a p] (derive-h a (key e) p)) acc (val e)))
            (make-hierarchy) pm)))
(defn parents-h [h tag] (not-empty (get (:parents h) tag)))
(defn ancestors-h [h tag] (not-empty (get (:ancestors h) tag)))
(defn descendants-h [h tag] (not-empty (get (:descendants h) tag)))
(defn cljset-superset? [a b] (cljset-subset? b a))
(defn cljset-select [pred s] (reduce (fn [acc x] (if (pred x) acc (disj acc x))) s s))
`;

// Calls shaped like a transducer use (they may be threading forms, which is harmless over-linking).
const XF_SHAPES: Record<string, { len: number; fn: string }> = {
  map: { len: 2, fn: 'map-xf' },
  filter: { len: 2, fn: 'filter-xf' },
  take: { len: 2, fn: 'take-xf' },
  into: { len: 4, fn: 'into-xf' },
  derive: { len: 4, fn: 'derive-h' },
  underive: { len: 4, fn: 'underive-h' },
  'isa?': { len: 4, fn: 'isa-h?' },
  parents: { len: 3, fn: 'parents-h' },
  ancestors: { len: 3, fn: 'ancestors-h' },
  descendants: { len: 3, fn: 'descendants-h' },
};

let parsed: Map<string, Form> | null = null;
let deps: Map<string, Set<string>> | null = null;

const symName = (f: Form): string | null => (f.data.type === 'symbol' ? (publicNs(f.data.ns) && !isCoreNs(f.data.ns) ? `${f.data.ns}/${f.data.name}` : f.data.name) : null);

/** Point symbols that mean a renamed prelude fn at its new name. */
function renameSymbols(f: Form, match: (ns: string | null, name: string) => boolean): Form {
  const d = f.data;
  if (d.type === 'symbol') return match(d.ns, d.name) ? { ...f, data: { ...d, ns: null, name: CORE_COPY + d.name } } : f;
  if ('items' in d) return { ...f, data: { ...d, items: (d.items as Form[]).map((x) => renameSymbols(x, match)) } as Form['data'] };
  if (d.type === 'tagged') return { ...f, data: { ...d, form: renameSymbols(d.form, match) } };
  return f;
}
const CORE_COPY = 'kiso-core--';

function collectCoreRefs(f: Form, out: Set<string>): void {
  const d = f.data;
  if (d.type === 'symbol' && isCoreNs(d.ns)) out.add(d.name);
  if ('items' in d) for (const x of d.items as Form[]) collectCoreRefs(x, out);
  else if (d.type === 'tagged') collectCoreRefs(d.form, out);
}

function collect(f: Form, out: Set<string>): void {
  const n = symName(f);
  if (n) out.add(n);
  const d = f.data;
  if (d.type === 'list' && d.items.length > 1) {
    const head = symName(d.items[0]!);
    const xf = head && XF_SHAPES[head];
    if (xf && d.items.length === xf.len) out.add(xf.fn);
  }
  if ('items' in d) for (const x of d.items as Form[]) collect(x, out);
  else if (d.type === 'tagged') collect(d.form, out);
}

function load(): void {
  if (parsed) return;
  parsed = new Map();
  deps = new Map();
  for (const f of readAllStr(PRELUDE, ['as', 'cljs'])) {
    const it = (f.data as { items: Form[] }).items;
    const name = symName(it[1]!)!;
    parsed.set(name, f);
    const used = new Set<string>();
    for (const x of it.slice(2)) collect(x, used);
    deps.set(name, used);
  }
}

/** Prepend the prelude definitions `forms` need (transitively) and does not define itself. */
export function injectPrelude(forms: Form[], defined: Set<string>): Form[] {
  load();
  const used = new Set<string>();
  for (const f of forms) collect(f, used);
  const need: string[] = [];
  const seen = new Set<string>();
  // A prelude fn the user redefines is still required by other prelude fns and `clojure.core/x`; keep a renamed copy.
  const copies = new Set<string>();
  const coreRefs = new Set<string>();
  for (const f of forms) collectCoreRefs(f, coreRefs);
  const visit = (n: string, asCore: boolean): void => {
    if (!parsed!.has(n)) return;
    if (defined.has(n)) {
      if (!asCore) return;
      copies.add(n);
    }
    if (seen.has(n)) return;
    seen.add(n);
    for (const d of deps!.get(n)!) visit(d, true);
    need.push(n);
  };
  for (const n of used) visit(n, coreRefs.has(n));
  if (need.length === 0) return forms;
  if (copies.size > 0) {
    forms = forms.map((f) => renameSymbols(f, (ns, name) => isCoreNs(ns) && copies.has(name)));
  }
  const nsIdx = forms.findIndex((f) => f.data.type === 'list' && symName((f.data.items as Form[])[0]!) === 'ns');
  const pre = need.map((n) => (copies.size > 0 ? renameSymbols(parsed!.get(n)!, (ns, name) => copies.has(name) && (ns === null || isCoreNs(ns))) : parsed!.get(n)!));
  // Linked library forms precede the main ns; the prelude must come before all of them.
  return nsIdx === 0 ? [...forms.slice(0, 1), ...pre, ...forms.slice(1)] : [...pre, ...forms];
}
