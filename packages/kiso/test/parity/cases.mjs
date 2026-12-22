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

export const call = (op, value) => op.replace(/%/g, value);
