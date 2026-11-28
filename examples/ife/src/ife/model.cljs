(ns ife.model
  (:require [ife.engine :as engine]
            [ife.parser :as parser]))

(defn initial-state [story seed]
  {:story story
   :state (engine/new-game story seed)
   :seed seed
   :log []
   :notes (vec (:intro story))
   :recent-result []
   :history []
   :journal []
   :pending-events []})

(defn- cap [values n]
  (let [size (count values)]
    (if (> size n) (subvec values (- size n)) values)))

(defn- append-log [model lines]
  (update model :log (fn [current] (cap (into current lines) 60))))

(defn- append-notes [model lines]
  (update model :notes (fn [current] (cap (into current lines) 30))))

(defn- notify [model lines]
  (-> model
      (append-log lines)
      (append-notes lines)
      (assoc :recent-result (vec lines))))

(defn- narrative-lines [story state]
  (let [room (get-in story [:rooms (:room state)])]
    (if (and (:dark room) (not (engine/lit? story state)))
      [(get-in story [:messages :dark-warning])]
      (concat
       [(str "【" (engine/room-name story state (:room state)) "】")]
       (keep (fn [[condition text]]
               (when (engine/check state condition) text))
             (:desc room))
       (map (fn [[id _]]
              (-> (get-in story [:messages :item-present])
                  (.replace "{item}" (get-in story [:items id :name]))))
            (filter (fn [[_ location]] (= location (:room state)))
                    (:items state)))))))

(defn- apply-engine-result [model {:keys [state out events]}]
  (let [narrative (set (narrative-lines (:story model) state))
        result (vec (remove narrative out))]
    (cond-> (-> model
                (assoc :state state :pending-events events)
                (append-log out)
                (append-notes result))
      (seq out) (assoc :recent-result (cap result 4)))))

(defn- command-result [model input]
  (let [story (:story model)
        state (:state model)
        result (engine/step story state (parser/parse story input))]
    (-> model
        (update :history (fn [history] (cap (conj history state) 50)))
        (apply-engine-result result)
        (update :journal conj (str (:tick state) "|" input)))))

(defn- tick-until [story state target]
  (loop [current state]
    (if (< (:tick current) target)
      (recur (:state (engine/tick story current)))
      current)))

(defn replay [story seed journal final-tick]
  (let [state
        (reduce
         (fn [current entry]
           (let [index (.indexOf entry "|")
                 target (js/parseInt (.slice entry 0 index))
                 command (.slice entry (inc index))]
             (:state
              (engine/step story
                           (tick-until story current target)
                           (parser/parse story command)))))
         (engine/new-game story seed)
         journal)]
    (tick-until story state (or final-tick 0))))

(defn- story-message [model key]
  (get-in model [:story :messages key]))

(defn- clue-text [model]
  (let [state (:state model)]
    (or (engine/pick-text state
                          (get-in model [:story :rooms (:room state) :clue]))
        (story-message model :clue-empty))))

(defn- undo-model [model]
  (let [history (:history model)]
    (if (empty? history)
      (notify model [(story-message model :undo-empty)])
      (-> model
          (assoc :state (peek history))
          (update :history pop)
          (update :journal (fn [journal] (if (empty? journal) journal (pop journal))))
          (notify [(story-message model :undo-done)])))))

(defn- hydrate-model [model saved]
  (if saved
    (-> model
        (assoc :seed (:seed saved)
               :journal (:journal saved)
               :state (replay (:story model) (:seed saved) (:journal saved) (:tick saved)))
        (notify [(story-message model :save-loaded)]))
    model))

(defn- command-model [model input]
  (case (.toLowerCase (.trim input))
    "help" (notify model [(story-message model :help)])
    "clue" (notify model [(clue-text model)])
    "undo" (undo-model model)
    "save" (notify model [(story-message model :save-done)])
    (command-result model input)))

(defn- press-command [action]
  (str (name (:verb action)) " " (name (:noun action))))

(defn update-model [model event]
  (let [model (assoc model :pending-events [])
        story (:story model)]
    (case (first event)
      :command (command-model model (second event))
      :press (command-model model (press-command (second event)))
      :tick (apply-engine-result model (engine/tick story (:state model)))
      :undo (undo-model model)
      :hydrate (hydrate-model model (second event))
      :look (apply-engine-result model (engine/step story (:state model) {:verb :look}))
      :reset (initial-state story (or (second event) (:seed model)))
      model)))
