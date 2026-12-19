(ns jax.example.book.part3
  "Companion code for Part 3: tokens, n-gram language models, masked loss.
  Counting code is plain Kiso data; the masked loss runs on jax arrays."
  (:require [jax.core :as jax]
            [jax.numpy :as jnp]
            [jax.nn :as nn]))

(def corpus
  [{:source ["ngo" "si" "hok6" "saang1"] :target ["i" "am" "a" "student"]}
   {:source ["nei" "si" "lou5" "si1"] :target ["you" "are" "a" "teacher"]}
   {:source ["ngo" "zung1" "ji3" "hok6"] :target ["i" "like" "learning"]}
   {:source ["nei" "zung1" "ji3" "hok6"] :target ["you" "like" "learning"]}])

(def special ["<pad>" "<bos>" "<eos>"])

(defn build-vocab
  "Token -> id map. Special tokens come first so <pad> is always id 0."
  [sentences]
  (let [toks (sort (distinct (apply concat sentences)))]
    (into {} (map-indexed (fn [i t] [t i]) (concat special toks)))))

(defn encode [vocab tokens] (mapv vocab tokens))

(defn pad
  "Right-pads id vectors to a common length with <pad> = 0."
  [seqs]
  (let [n (apply max (map count seqs))]
    (mapv #(into % (repeat (- n (count %)) 0)) seqs)))

(defn bigram-counts
  "Counts of [prev next] over sentences wrapped in <bos>/<eos>."
  [sentences]
  (frequencies
    (mapcat (fn [s] (let [w (concat ["<bos>"] s ["<eos>"])] (map vector w (rest w))))
            sentences)))

(defn bigram-prob
  "Maximum-likelihood P(next | prev), optionally add-k smoothed."
  ([counts prev nxt] (bigram-prob counts prev nxt 0 1))
  ([counts prev nxt k vocab-size]
   (let [total (reduce + (for [[[p _] c] counts :when (= p prev)] c))]
     (/ (+ (get counts [prev nxt] 0) k) (+ total (* k vocab-size))))))

(defn perplexity
  "exp of the mean negative log-probability."
  [log-probs]
  (js/Math.exp (- (/ (reduce + log-probs) (count log-probs)))))

(defn masked-cross-entropy
  "Mean cross entropy over non-pad targets (pad id is 0).
  logits [B S V], target-ids [B S] int32 array."
  [logits target-ids]
  (let [v (last (jax/shape logits))
        oh (nn/one-hot target-ids v)
        nll (jnp/negative (jnp/sum (jnp/multiply oh (nn/log-softmax logits)) -1))
        mask (jnp/astype (jnp/not-equal target-ids 0) "float32")]
    (jnp/divide (jnp/sum (jnp/multiply nll mask)) (jnp/sum mask))))
