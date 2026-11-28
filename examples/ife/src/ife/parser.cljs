(ns ife.parser)

(def stop-words
  {"the" true "a" true "an" true "to" true "at" true
   "個" true "啲" true "條" true "支" true})

(defn- normalize [s]
  (.toLowerCase (.trim s)))

(defn- tokens [s]
  (filter (fn [t] (and (not= t "") (not (get stop-words t))))
          (into [] (.split s (js/RegExp. "\\s+")))))

(defn- cjk-split [story s]
  (some (fn [[k v]]
          (when (.startsWith s k)
            [v (.trim (.slice s (.-length k)))]))
        (:verbs story)))

(defn- noun-of [story w]
  (get-in story [:nouns w]))

(defn parse [story input]
  (let [s (normalize input)]
    (or
     (get-in story [:phrases s])
     (let [[w1 w2] (tokens s)
           dir (get-in story [:directions w1])
           verb (get-in story [:verbs w1])]
       (cond
         (= s "") {:verb :noop}
         dir {:verb :go :dir dir}
         (= verb :go) {:verb :go :dir (get-in story [:directions w2])}
         verb {:verb verb :noun (noun-of story w2)}
         :else
         (let [[v rest-s] (cjk-split story s)]
           (cond
             (nil? v) {:verb :unknown :raw input}
             (= v :go) {:verb :go :dir (get-in story [:directions rest-s])}
             :else {:verb v :noun (noun-of story rest-s)})))))))
