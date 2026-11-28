(ns ife.engine)

(defn next-rand [seed]
  (let [s (mod (* seed 16807) 2147483647)]
    [(/ (dec s) 2147483646) s]))

(defn new-game [story seed]
  (merge {:room (:start story) :turn 0 :tick 0 :seed (max 1 seed)
          :flags {} :resources {} :fire 0
          :items (reduce (fn [m [id item]] (assoc m id (:at item))) {} (:items story))
          :visited {(:start story) true}
          :tried {} :unlocked {} :cooldowns {} :fired {}}
         (:start-state story)))

(defn lit? [story s]
  (boolean
   (some (fn [[id loc]]
           (and (= loc :player) (get-in story [:items id :light])))
         (:items s))))

(defn check [s condition]
  (if (nil? condition)
    true
    (case (first condition)
      :always true
      :not (not (check s (second condition)))
      :and (every? (fn [x] (check s x)) (rest condition))
      :or (boolean (some (fn [x] (check s x)) (rest condition)))
      :flag (boolean (get-in s [:flags (second condition)]))
      :has (= :player (get-in s [:items (second condition)]))
      :here (= (:room s) (get-in s [:items (second condition)]))
      :in (= (:room s) (second condition))
      :res>= (>= (get-in s [:resources (second condition)] 0) (nth condition 2))
      :fire>= (>= (:fire s) (second condition))
      :fire= (= (:fire s) (second condition))
      :turn>= (>= (:turn s) (second condition))
      false)))

(defn pick-text [s pairs]
  (some (fn [[condition text]]
          (when (check s condition) text))
        pairs))

(defn room-name [story s room-id]
  (let [label (get-in story [:rooms room-id :name])]
    (if (string? label) label (pick-text s label))))

(defn st [ctx] (:state ctx))
(defn say [ctx text] (update ctx :out conj text))
(defn emit [ctx event] (update ctx :events conj event))

(defn message [ctx key replacements]
  (reduce
   (fn [text [token value]]
     (.replace text (str "{" (name token) "}") (str value)))
   (get-in ctx [:story :messages key])
   replacements))

(defn say-message
  ([ctx key] (say ctx (message ctx key {})))
  ([ctx key replacements] (say ctx (message ctx key replacements))))

(defn upd [ctx f & args]
  (assoc ctx :state (apply f (:state ctx) args)))

(defn exit-key [room direction]
  (str (name room) ">" (name direction)))

(defn describe [ctx]
  (let [story (:story ctx)
        s (st ctx)
        room (get-in story [:rooms (:room s)])]
    (if (and (:dark room) (not (lit? story s)))
      (-> ctx
          (say-message :dark-warning)
          (emit [:dark true]))
      (let [lines (keep (fn [[condition text]]
                          (when (check s condition) text))
                        (:desc room))
            here (filter (fn [[_ loc]] (= loc (:room s))) (:items s))
            title (str "【" (room-name story s (:room s)) "】")
            with-lines (reduce say (say ctx title) lines)]
        (emit (reduce (fn [c [id _]]
                        (say-message c :item-present
                                     {:item (get-in story [:items id :name])}))
                      with-lines
                      here)
              [:dark false])))))

(defn enter-room [ctx to]
  (let [first? (not (get-in (st ctx) [:visited to]))]
    (-> ctx
        (upd assoc :room to)
        (upd assoc-in [:visited to] true)
        (emit [:entered to first?])
        describe)))

(declare apply-effects)

(defn apply-effect [ctx effect]
  (let [[op a b c] effect]
    (case op
      :say (say ctx a)
      :emit (emit ctx [a])
      :set (upd ctx assoc-in [:flags a] b)
      :unlock (-> ctx
                  (upd assoc-in [:unlocked a] true)
                  (emit [:unlocked a]))
      :res (upd ctx update-in [:resources a]
                (fn [n] (max 0 (+ (or n 0) b))))
      :res-rand
      (let [[r seed] (next-rand (:seed (st ctx)))
            n (+ b (js/Math.floor (* r (inc (- c b)))))]
        (-> ctx
            (upd assoc :seed seed)
            (upd update-in [:resources a] (fn [x] (+ (or x 0) n)))
            (say (or (message ctx :resource-gathered
                              {:amount n
                               :resource (get-in ctx [:story :resource-names a] (name a))})
                     (str "gathered " n " " (get-in ctx [:story :resource-names a] (name a)) ".")))))
      :fire
      (let [before (:fire (st ctx))
            after (max 0 (min 4 (+ before a)))
            next-ctx (upd ctx assoc :fire after)]
        (if (not= before after)
          (emit next-ctx [:fire after])
          next-ctx))
      :give (upd ctx assoc-in [:items a] :player)
      :move-item (upd ctx assoc-in [:items a] b)
      :move (enter-room ctx a)
      :when (if (check (st ctx) a)
              (apply-effects ctx (drop 2 effect))
              ctx)
      ctx)))

(defn apply-effects [ctx effects]
  (reduce apply-effect ctx effects))

(defn go [ctx direction]
  (let [s (st ctx)
        room (get-in (:story ctx) [:rooms (:room s)])
        to (get-in room [:exits direction])
        guard (get-in room [:guards direction])
        marked (if direction
                 (upd ctx assoc-in [:tried (exit-key (:room s) direction)] true)
                 ctx)]
    (cond
      (nil? direction) (say-message marked :where)
      (nil? to) (say-message marked :no-exit)
      (and guard (not (check s (:if guard)))) (say marked (:else guard))
      :else (enter-room marked to))))

(defn take-item [ctx id]
  (let [story (:story ctx)
        s (st ctx)
        item (get-in story [:items id])
        room (get-in story [:rooms (:room s)])]
    (cond
      (nil? item) (say-message ctx :item-missing)
      (and (:dark room) (not (lit? story s))) (say-message ctx :too-dark)
      (not= (get-in s [:items id]) (:room s)) (say-message ctx :item-not-here)
      :else (-> ctx
                (upd assoc-in [:items id] :player)
                (say-message :item-taken {:item (:name item)})
                (emit [:took id])))))

(defn drop-item [ctx id]
  (if (= :player (get-in (st ctx) [:items id]))
    (-> ctx
        (upd assoc-in [:items id] (:room (st ctx)))
        (say-message :item-dropped)
        (emit [:dropped id]))
    (say-message ctx :item-not-carried)))

(defn inventory [ctx]
  (let [mine (filter (fn [[_ loc]] (= loc :player)) (:items (st ctx)))]
    (if (empty? mine)
      (say-message ctx :inventory-empty)
      (reduce (fn [c [id _]]
                (say-message c :inventory-item
                             {:item (get-in (:story ctx) [:items id :name])}))
              (say-message ctx :inventory-title)
              mine))))

(defn find-action [story s cmd]
  (some (fn [action]
          (when (and (= (:verb cmd) (:verb action))
                     (= (:noun cmd) (:noun action))
                     (or (nil? (:room action)) (= (:room action) (:room s))))
            action))
        (:actions story)))

(defn cooling? [s action]
  (< (:tick s) (get-in s [:cooldowns (:id action)] 0)))

(defn run-action [ctx action]
  (let [s (st ctx)]
    (cond
      (cooling? s action) (say-message ctx :cooling)
      (not (check s (:if action))) (say ctx
                                        (or (:else action)
                                            (message ctx :action-failed {})))
      :else
      (-> ctx
          (upd assoc-in [:cooldowns (:id action)]
               (+ (:tick s) (or (:cooldown action) 0)))
          (apply-effects (:do action))))))

(defn run-triggers [ctx]
  (reduce (fn [current trigger]
            (if (and (not (and (:once trigger)
                               (get-in (st current) [:fired (:id trigger)])))
                     (check (st current) (:if trigger)))
              (-> current
                  (upd assoc-in [:fired (:id trigger)] true)
                  (apply-effects (:do trigger)))
              current))
          ctx
          (:triggers (:story ctx))))

(defn dispatch [ctx cmd]
  (let [action (find-action (:story ctx) (st ctx) cmd)
        verb (:verb cmd)]
    (cond
      action (run-action ctx action)
      (= verb :noop) ctx
      (= verb :look) (describe ctx)
      (= verb :go) (go ctx (:dir cmd))
      (= verb :take) (take-item ctx (:noun cmd))
      (= verb :drop) (drop-item ctx (:noun cmd))
      (= verb :inventory) (inventory ctx)
      (= verb :unknown) (say-message ctx :unknown-command)
      :else (say-message ctx :no-effect))))

(defn step [story s cmd]
  (-> {:story story :state s :out [] :events []}
      (dispatch cmd)
      (upd update :turn inc)
      run-triggers
      (dissoc :story)))

(defn tick [story s]
  (let [next-state (update s :tick inc)
        ctx {:story story :state next-state :out [] :events []}
        next-ctx (reduce (fn [current rule]
                           (if (and (zero? (mod (:tick next-state) (:every rule)))
                                    (check (st current) (:if rule)))
                             (apply-effects current (:do rule))
                             current))
                         ctx
                         (:ticks story))]
    (dissoc (run-triggers next-ctx) :story)))
