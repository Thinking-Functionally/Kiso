(ns jax.example.book.part4
  "Companion code for Part 4: scaled dot-product attention, multi-head
  attention, a tiny encoder-decoder Transformer, training step and greedy
  decoding. Shapes: B batch, T source length, S target length, D model width,
  H heads, V vocabulary."
  (:require [jax.core :as jax]
            [jax.numpy :as jnp]
            [jax.nn :as nn]
            [jax.random :as random]
            [jax.example.book.part1 :as p1]
            [jax.example.book.part3 :as p3]))

(def neg-inf -1e9)

(defn causal-mask
  "Additive [S S] mask: 0 on and below the diagonal, -1e9 above."
  [n]
  (jnp/array (vec (for [i (range n)]
                    (vec (for [j (range n)] (if (<= j i) 0 neg-inf)))))))

(defn padding-mask
  "Additive [B 1 1 T] key mask from int ids: -1e9 where the id is <pad>."
  [ids]
  (jnp/array (mapv (fn [row] [[(mapv #(if (zero? %) neg-inf 0) row)]]) ids)))

(defn attention
  "softmax(Q K^T / sqrt(d_k) + mask) V.
  q [B H S dk], k and v [B H T dk]. Returns [output weights]."
  [q k v mask]
  (let [dk (last (jax/shape q))
        scores (jnp/divide (jnp/einsum "bhsd,bhtd->bhst" q k) (js/Math.sqrt dk))
        scores (if mask (jnp/add scores mask) scores)
        w (nn/softmax scores)]
    [(jnp/einsum "bhst,bhtd->bhsd" w v) w]))

(defn split-heads [x n-heads]
  (let [[b s d] (jax/shape x)]
    (jnp/transpose (jnp/reshape x [b s n-heads (quot d n-heads)]) [0 2 1 3])))

(defn merge-heads [x]
  (let [[b h s dk] (jax/shape x)]
    (jnp/reshape (jnp/transpose x [0 2 1 3]) [b s (* h dk)])))

(defn multi-head-attention
  "Projects x-q [B S D] and x-kv [B T D], attends per head, merges, projects."
  [{:keys [wq wk wv wo]} n-heads x-q x-kv mask]
  (let [proj (fn [x w] (split-heads (jnp/einsum "bsd,de->bse" x w) n-heads))
        [out w] (attention (proj x-q wq) (proj x-kv wk) (proj x-kv wv) mask)]
    [(jnp/einsum "bsd,de->bse" (merge-heads out) wo) w]))

(defn sinusoidal-encoding
  "[n d] table: PE(pos,2i)=sin(pos/10000^(2i/d)), PE(pos,2i+1)=cos(...)."
  [n d]
  (jnp/array
    (vec (for [pos (range n)]
           (vec (for [j (range d)]
                  (let [angle (/ pos (js/Math.pow 10000 (/ (* 2 (quot j 2)) d)))]
                    (if (even? j) (js/Math.sin angle) (js/Math.cos angle)))))))))

(defn- rand-w [seed shape scale]
  (jnp/multiply (random/normal (random/key seed) shape) scale))

(defn- attn-params [seed d]
  (let [s (js/Math.sqrt (/ 1 d))]
    {:wq (rand-w seed [d d] s) :wk (rand-w (+ seed 1) [d d] s)
     :wv (rand-w (+ seed 2) [d d] s) :wo (rand-w (+ seed 3) [d d] s)}))

(defn- ln-params [d] {:g (jnp/ones [d]) :b (jnp/zeros [d])})

(defn- ffn-params [seed d ff]
  {:w1 (rand-w seed [d ff] (js/Math.sqrt (/ 2 d))) :b1 (jnp/zeros [ff])
   :w2 (rand-w (+ seed 1) [ff d] (js/Math.sqrt (/ 2 ff))) :b2 (jnp/zeros [d])})

(defn init-transformer
  "One encoder layer and one decoder layer; embeddings tied to the output."
  [{:keys [vocab d ff seed] :or {seed 0}}]
  {:emb (rand-w seed [vocab d] (js/Math.sqrt (/ 1 d)))
   :enc {:attn (attn-params (+ seed 10) d) :ln1 (ln-params d)
         :ffn (ffn-params (+ seed 20) d ff) :ln2 (ln-params d)}
   :dec {:self (attn-params (+ seed 30) d) :ln1 (ln-params d)
         :cross (attn-params (+ seed 40) d) :ln2 (ln-params d)
         :ffn (ffn-params (+ seed 50) d ff) :ln3 (ln-params d)}})

(defn- layer-norm [x {:keys [g b]}] (p1/layer-norm x g b))

(defn- feed-forward [x {:keys [w1 b1 w2 b2]}]
  (let [h (nn/relu (jnp/add (jnp/einsum "bsd,df->bsf" x w1) b1))]
    (jnp/add (jnp/einsum "bsf,fd->bsd" h w2) b2)))

(defn encoder-layer
  "Post-norm encoder block: self-attention and FFN, each with residual + LN."
  [{:keys [attn ln1 ffn ln2]} n-heads x mask]
  (let [[a _] (multi-head-attention attn n-heads x x mask)
        x (layer-norm (jnp/add x a) ln1)]
    (layer-norm (jnp/add x (feed-forward x ffn)) ln2)))

(defn decoder-layer
  [{:keys [self ln1 cross ln2 ffn ln3]} n-heads y memory self-mask cross-mask]
  (let [[a _] (multi-head-attention self n-heads y y self-mask)
        y (layer-norm (jnp/add y a) ln1)
        [c _] (multi-head-attention cross n-heads y memory cross-mask)
        y (layer-norm (jnp/add y c) ln2)]
    (layer-norm (jnp/add y (feed-forward y ffn)) ln3)))

(defn embed
  "Token ids [B n] -> [B n D]: scaled lookup plus positional encoding."
  [{:keys [emb]} ids]
  (let [[v d] (jax/shape emb)
        oh (nn/one-hot (jnp/array ids {:dtype :int32}) v)]
    (jnp/add (jnp/multiply (jnp/einsum "bnv,vd->bnd" oh emb) (js/Math.sqrt d))
             (sinusoidal-encoding (count (first ids)) d))))

(defn forward
  "Teacher-forced logits [B S V] for source ids and shifted target ids."
  [params n-heads src tgt-in]
  (let [src-mask (padding-mask src)
        memory (encoder-layer (:enc params) n-heads (embed params src) src-mask)
        y (decoder-layer (:dec params) n-heads (embed params tgt-in) memory
                         (causal-mask (count (first tgt-in))) src-mask)]
    (jnp/einsum "bsd,vd->bsv" y (:emb params))))

(defn loss [params n-heads src tgt-in tgt-out]
  (p3/masked-cross-entropy (forward params n-heads src tgt-in)
                           (jnp/array tgt-out {:dtype :int32})))

(defn train-step
  "One SGD step; returns [next-params loss]. Temporaries are released; the
  caller owns the result and should dispose the old params."
  [params n-heads src tgt-in tgt-out lr]
  (jax/scoped
    (fn []
      (let [vg (jax/value-and-grad (fn [p] (loss p n-heads src tgt-in tgt-out)))
            [value grads] (vg params)]
        [(jax/tree-map (fn [p g] (jnp/subtract p (jnp/multiply g lr))) params grads)
         value]))))

(defn greedy-decode
  "Feeds the argmax back in until <eos> (2) or max-len. Returns an id vector."
  [params n-heads src max-len]
  (loop [out [1]]
    (let [row (last (first (jax/to-clj (forward params n-heads src [out]))))
          nxt (first (apply max-key second (map-indexed vector row)))
          out (conj out nxt)]
      (if (or (= nxt 2) (>= (count out) max-len)) out (recur out)))))
