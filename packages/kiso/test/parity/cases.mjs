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
];

export const call = (op, value) => op.replace(/%/g, value);
