(ns deploy.kernel)

(def api-version "0.1.0")

(defn ^:export checksum [x y]
  (+ (* x 31.0) y))

(defn connected-grid
  [size cells]
  (if (empty? cells)
    true
    (let [start (first cells)]
      (loop [todo [start] seen #{}]
        (if (empty? todo)
          (= (count seen) (count cells))
          (let [current (first todo)
                rest-todo (rest todo)]
            (if (contains? seen current)
              (recur rest-todo seen)
              (let [row (quot current size)
                    col (mod current size)
                    neighbours [[(dec row) col] [(inc row) col]
                                [row (dec col)] [row (inc col)]]
                    indexes (keep (fn [[r c]]
                                    (when (and (<= 0 r) (< r size)
                                               (<= 0 c) (< c size))
                                      (+ (* r size) c)))
                                  neighbours)
                    candidates (filter cells indexes)]
                (recur (concat rest-todo candidates) (conj seen current))))))))))

(defn validate-grid
  [request]
  (let [size (:size request)
        grid (:grid request)
        expected (* size size)]
    (cond
      (not (integer? size)) {:status 400 :body {:code "invalid-size"}}
      (or (< size 1) (> size 16)) {:status 400 :body {:code "size-out-of-range"}}
      (not (sequential? grid)) {:status 400 :body {:code "invalid-grid"}}
      (not= (count grid) expected) {:status 400 :body {:code "grid-length-mismatch"}}
      :else (let [cells (set (keep-indexed (fn [index value]
                                             (when (pos? value) index))
                                           grid))]
              {:status 200
               :body {:version api-version
                      :size size
                      :connected (connected-grid size cells)}}))))

(defn handle
  [request]
  (case (:path request)
    "/v1/health" {:status 200
                   :body {:status "ok"
                          :component "jane-street-puzzles"
                          :version api-version}}
    "/v1/validate-grid"
    (if (= (:method request) "POST")
      (validate-grid (host/json-parse (:body request)))
      {:status 405 :headers {:allow "POST"} :body {:code "method-not-allowed"}})
    {:status 404 :body {:code "not-found"}}))
