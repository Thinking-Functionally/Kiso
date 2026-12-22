// Shared matrix for the parity suite: every op is applied to every value.
// reference.json holds what real ClojureScript prints (regenerate with `node test/parity/generate.mjs`).

export const values = [
  'nil', 'true', '1', '"ab"', '""', ':k', "'s",
  '[]', '[2 1]', "'()", "'(2 1)", '(cons 2 nil)', '(cons 2 [1])', '(range 3)', '(range 0)',
  '(seq [2 1])', '(map inc [2 1])', '(filter odd? [2])', '(rest [2 1])', "(rest '(2 1))", '(seq "ab")',
  '(seq {:a 1})', '(keys {:a 1})', '(sort [2 1])', '(reverse [2 1])',
  '{}', '{:a 1}', '#{}', '#{1}', '(sorted-map :b 2 :a 1)', '(sorted-set 2 1)',
];

export const ops = [
  // predicates
  '(coll? %)', '(sequential? %)', '(seqable? %)', '(counted? %)', '(associative? %)', '(seq? %)', '(list? %)',
  '(vector? %)', '(map? %)', '(set? %)', '(sorted? %)', '(indexed? %)', '(reversible? %)', '(fn? %)', '(ifn? %)',
  '(string? %)', '(number? %)', '(keyword? %)', '(symbol? %)', '(boolean? %)', '(nil? %)', '(some? %)',
  // seq and collection functions
  '(count %)', '(seq %)', '(first %)', '(second %)', '(rest %)', '(next %)', '(last %)', '(butlast %)',
  '(reverse %)', '(into [] %)', "(into '() %)", '(conj % [:z 9])', '(empty %)', '(not-empty %)', '(vec %)',
  '(map identity %)', '(take 1 %)', '(drop 1 %)', '(nth % 0 :none)', '(get % 0 :none)', '(contains? % 0)',
  '(peek %)', '(pop %)', '(apply list %)', '(concat % [9])', '(distinct %)', '(sort %)', '(interpose 0 %)',
  '(partition-all 1 %)', '(frequencies %)', '(reduce conj [] %)', '(cons 0 %)', '(= % %)', "(= % '(2 1))",
  '(pr-str %)', '(str %)',
  '(partition 2 1 %)', '(partition 2 %)', '(partition 3 3 [7 8] %)', '(partition 1 2 %)',
  '(partition-all 2 1 %)', '(partition-all 2 %)',
  '(keys %)', '(vals %)', '(list? (seq %))', '(counted? (rest %))', '(list? (conj % 1))', '(reversible? (seq %))',
];

// Standalone expressions, for functions the value matrix does not suit.
export const exprs = [
  // bit operations: 32-bit like JavaScript
  '(bit-and 12 10)', '(bit-and 15 7 2)', '(bit-or 12 3)', '(bit-or 1 2 4)', '(bit-xor 12 10)', '(bit-xor 1 2 7)',
  '(bit-not 8)', '(bit-not -1)', '(bit-and-not 8 1)', '(bit-and-not 15 1 2)', '(bit-set 8 1)', '(bit-clear 10 1)',
  '(bit-flip 8 1)', '(bit-flip 10 1)', '(bit-test 8 1)', '(bit-test 8 3)', '(bit-shift-left 1 4)',
  '(bit-shift-left 1 31)', '(bit-shift-left 1 32)', '(bit-shift-left 5 33)', '(bit-shift-right -8 1)',
  '(bit-shift-right 4294967296 1)', '(unsigned-bit-shift-right -8 1)', '(unsigned-bit-shift-right -1 0)',
  '(unsigned-bit-shift-right 8 1)', '(bit-shift-right-zero-fill -8 1)', '(bit-count 0)', '(bit-count 7)',
  '(bit-count -1)', '(bit-and 4294967297 3)', '(bit-or 2147483648 0)', '(bit-set 0 31)',
  // as function values
  '(reduce bit-or 0 [1 2 4])', '(reduce bit-xor [5 3 1])', '(map bit-not [0 1])', '(map bit-count [1 3 7])',
  '(apply bit-and [7 5 4])', '(map bit-set [0 0] [0 3])', '(map bit-clear [7] [0])', '(map bit-flip [7] [1])',
  '(map bit-test [5 5] [0 1])', '(map unsigned-bit-shift-right [-8] [28])', '(apply bit-and-not [15 1])',
  '(map bit-shift-left [1] [3])', '(map bit-shift-right [16] [2])',
  // type predicates
  ...['nil', '1', '-1', '0', '1.5', '##NaN', '##Inf', '"a"', ':a', ':n/a', "'a", "'n/a", '[1 2]', '{}'].flatMap((v) =>
    ['any?', 'NaN?', 'infinite?', 'double?', 'ident?', 'simple-ident?', 'qualified-ident?', 'simple-keyword?',
      'qualified-keyword?', 'simple-symbol?', 'qualified-symbol?', 'record?'].map((p) => `(${p} ${v})`)),
  ...['nil', '1', '-1', '0', '1.5', '##Inf', '"a"'].flatMap((v) => ['int?', 'pos-int?', 'neg-int?', 'nat-int?'].map((p) => `(${p} ${v})`)),
  '(map any? [1 nil])', '(filter ident? [1 :a \'b])', '(keyword-identical? :a :a)', '(keyword-identical? :a :b)',
  "(symbol-identical? 'a 'a)",
  // seq functions
  '(list* [1 2])', '(list* 1 [2 3])', '(list* 1 2 [3])', '(list* 1 2 3 4 [5])', '(list* nil)', '(list* 1 nil)',
  '(nthrest [1 2 3] 1)', '(nthrest [1 2 3] 0)', '(nthrest [1 2 3] 9)', '(nthrest nil 2)', '(take 2 (nthrest (range) 3))',
  '(nthnext [1 2 3] 1)', '(nthnext [1 2 3] 9)', '(nthnext nil 0)',
  '(tree-seq vector? seq [1 [2 [3]] 4])', '(replace {1 :a 2 :b} [1 2 3 1])', "(replace {1 :a} '(1 2))",
  '(replace {1 nil} [1])', '(replicate 3 :x)', '(splitv-at 2 [1 2 3])', '(partitionv 2 [1 2 3])',
  '(partitionv 2 1 [1 2 3])', '(partitionv 2 2 [0] [1 2 3])', '(partitionv-all 2 [1 2 3])',
  '(bounded-count 2 [1 2 3])', '(bounded-count 2 (map inc [1 2 3]))', '(run! println [])', '(run! identity [1 2])',
  "(update-keys {:a 1 :b 2} name)", '(update-vals {:a 1 :b 2} inc)', '(update-keys nil name)', '(update-vals {} inc)',
  '(contains? #{1 2 3} (rand-nth [1 2 3]))', '(count (random-sample 1.0 [1 2 3]))', '(count (random-sample 0.0 [1 2 3]))',
  '(map parse-boolean ["true" "false" "TRUE" ""])',
  // mutable state
  '(let [v (volatile! 1)] [(volatile? v) @v (vreset! v 2) @v (vswap! v + 5) @v])', '(volatile? (atom 1))', '(volatile? 1)',
  '(let [n (atom 0) d (delay (swap! n inc))] [(delay? d) @n (realized? d) @d (force d) @n (realized? d)])',
  '[(force 1) (delay? 1)]',
  '(let [a (atom 1)] [(reset-vals! a 2) (swap-vals! a + 3) (swap-vals! a + 1 2 3) @a])',
  '(let [a (atom [1])] [(compare-and-set! a [1] 2) (compare-and-set! a 9 3) @a])',
  // numeric casts and unchecked arithmetic
  ...['byte', 'short', 'float', 'double', 'unchecked-byte', 'unchecked-char', 'unchecked-short', 'unchecked-int',
    'unchecked-long', 'unchecked-float', 'unchecked-double', 'unchecked-inc', 'unchecked-dec', 'unchecked-negate',
    'unchecked-inc-int', 'unchecked-dec-int', 'unchecked-negate-int'].flatMap((f) => [`(${f} 65)`, `(${f} -3)`]),
  ...['unchecked-add', 'unchecked-subtract', 'unchecked-multiply', 'unchecked-add-int', 'unchecked-subtract-int',
    'unchecked-multiply-int', 'unchecked-divide-int', 'unchecked-remainder-int', 'js-mod'].flatMap((f) => [`(${f} 17 5)`, `(${f} -17 5)`]),
  '(unchecked-add-int 2147483647 1)', '(unchecked-multiply-int 65536 65536)', '(map unchecked-inc [1 2])',
  '(reduce unchecked-add 0 [1 2 3])',
  // arrays
  ...['int-array', 'long-array', 'double-array', 'object-array'].flatMap((f) =>
    [`(vec (${f} 3))`, `(vec (${f} [1 2]))`]),
  '(vec (int-array 3 7))', '(vec (int-array 3 [1]))', '(alength (make-array 4))', '(let [a (int-array [1 2])] [(aset a 0 9) (aget a 0)])',
  '(let [a (int-array [1 2 3])] (areduce a i acc 0 (+ acc (aget a i))))',
  '(let [a (int-array [1 2 3])] (vec (amap a i out (* 2 (aget a i)))))',
  '[(array? (array 1)) (array? [1]) (array? nil)]',
  // misc
  '(let [a (gensym) b (gensym "p__")] [(symbol? a) (= a b) (subs (name b) 0 3)])', '(with-out-str (print 1) (newline) (flush) (print 2))',
  '(vec (lazy-cat [1] (map inc [1 2])))', '(take 3 (lazy-cat [1] (range)))', '[(ex-cause (ex-info "m" {})) (ex-cause 1)]',
  '(ex-message (ex-cause (ex-info "outer" {} (ex-info "inner" {}))))',
];

export const call = (op, value) => op.replace(/%/g, value);
