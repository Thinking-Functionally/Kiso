(ns puzzles.mixed-helpers)

(defn read-text [path]
  (.then (js/import "node:fs/promises")
         (fn [fs] (.readFile fs (js/URL. (str "../../" path) (js* "import.meta.url")) "utf8"))))

(defn inputs []
  (.then (read-text "data/reference-inputs.json")
         (fn [text] (js->clj (js/JSON.parse text)))))

(defn reference [path]
  (read-text (str "docs/reference/jane-street-puzzles/" path)))

(defn lines [text]
  (reduce (fn [result line] (if (empty? line) result (conj result line))) [] (.split text #"\r?\n")))

(defn sum [xs] (reduce + 0 xs))

(defn simpson [f a b n]
  (let [h (/ (- b a) n)
        terms (map (fn [i] (* (if (odd? i) 4 2) (f (+ a (* h i))))) (range 1 n))]
    (* (/ h 3) (+ (f a) (f b) (sum terms)))))

(defn join [separator xs]
  (.join (into-array (vec xs)) separator))
