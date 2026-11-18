(ns puzzles.y2022m02)

(def info {:id "2022-02-eldrow" :category :constraint-search
           :description "Sixteen reverse Wordle guesses from the original local dictionary."})

(defn frequencies5 [word] (frequencies (seq word)))

(defn feedback [word target]
  (let [left (atom (frequencies5 target))
        green (mapv (fn [i] (= (nth word i) (nth target i))) (range 5))]
    (doseq [i (range 5)]
      (when (nth green i) (swap! left update (nth word i) dec)))
    (mapv (fn [i]
            (let [c (nth word i)]
              (cond (nth green i) 2
                    (pos? (get @left c 0)) (do (swap! left update c dec) 1)
                    :else 0))) (range 5))))

(defn compatible? [word colors later]
  (let [counts (frequencies5 later)
        non-gray (frequencies (keep-indexed (fn [i c] (when (pos? (nth colors i)) c)) (seq word)))
        gray (set (keep-indexed (fn [i c] (when (zero? (nth colors i)) c)) (seq word)))]
    (every? (fn [i]
              (let [c (nth word i) green (= 2 (nth colors i))
                    required (get non-gray c 0) actual (get counts c 0)]
                (and (= green (= c (nth later i)))
                     (or green (and (>= actual required)
                                    (or (not (contains? gray c)) (= actual required)))))))
            (range 5))))

(defn chain [candidates need suffix target]
  (if (zero? need) suffix
    (when (>= (count candidates) need)
      (some (fn [word]
              (let [colors (feedback word target)
                    remaining (vec (filter (fn [later] (compatible? word colors later)) candidates))]
                (when (>= (count remaining) (dec need))
                  (chain remaining (dec need) (conj suffix word) target)))) candidates))))

(defn search [words]
  (let [fixed (vec (filter (fn [word] (.test (js/RegExp. "^.OWER$") word)) words))
        target (last fixed)
        candidates (vec (filter (fn [word]
                                  (let [colors (feedback word target)]
                                    (and (not= word target)
                                         (every? (fn [later] (compatible? word colors later)) fixed)))) words))
        reversed (chain candidates (- 16 (count fixed)) [] target)]
    (when-not reversed (throw (js/Error. "No sixteen-word Eldrow chain exists")))
    ;; Each selected guess restricts all subsequent candidates, so selection is earliest first.
    (let [solution (into reversed fixed)]
      {:status :solved :answer solution
       :feedback (mapv (fn [word] (feedback word target)) solution)
       :checks {:length (count solution) :dictionary-size (count words) :all-pairs true}
       :method "Dictionary filtering and complete ordered compatibility search"})))

(defn solve []
  (.then (js/import "node:fs/promises")
         (fn [fs]
           (.then (.readFile fs (str (.cwd js/process) "/docs/reference/jane-street-puzzles/utils/eldrow_wordlist.csv") "utf8")
                  (fn [text] (search (vec (.split (.trim text) (js/RegExp. "\\s+")))))))))
