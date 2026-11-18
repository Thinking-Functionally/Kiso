(ns puzzles.solver)

(def initialization (atom nil))

(defn context []
  (when-not @initialization
    (reset! initialization
            (.then (js/import "z3-solver")
                   (fn [module] (.init module)))))
  (.then @initialization
         (fn [api] (new (.-Context api) "puzzles"))))

(defn solver
  ([ctx] (solver ctx 30000))
  ([ctx timeout]
   (let [instance (new (.-Solver ctx))]
     (.set instance "timeout" timeout)
     instance)))

(defn optimize
  ([ctx] (optimize ctx 30000))
  ([ctx timeout]
   (let [instance (new (.-Optimize ctx))]
     (.set instance "timeout" timeout)
     instance)))

(defn integer [ctx name]
  (.const (.-Int ctx) name))

(defn boolean [ctx name]
  (.const (.-Bool ctx) name))

(defn eq [a b] (.eq a b))
(defn ne [a b] (.neq a b))
(defn lt [a b] (.lt a b))
(defn le [a b] (.le a b))
(defn gt [a b] (.gt a b))
(defn ge [a b] (.ge a b))
(defn add [a b] (.add a b))
(defn sub [a b] (.sub a b))
(defn mul [a b] (.mul a b))
(defn mod [a b] (.mod a b))

(defn and [ctx values]
  (.apply (.-And ctx) ctx values))

(defn or [ctx values]
  (.apply (.-Or ctx) ctx values))

(defn not [ctx value] (.Not ctx value))
(defn implies [ctx a b] (.Implies ctx a b))
(defn iff [a b] (.eq a b))
(defn ite [ctx condition yes no] (.If ctx condition yes no))

(defn distinct [ctx values]
  (.apply (.-Distinct ctx) ctx values))

(defn sum [ctx values]
  (if (pos? (.-length values))
    (.apply (.-Sum ctx) ctx values)
    (.val (.-Int ctx) 0)))

(defn count [ctx values]
  (sum ctx (.map values (fn [value] (.If ctx value 1 0)))))

(defn assert [instance values]
  (.apply (.-add instance) instance values))

(defn value [model expression]
  (let [text (.toString (.eval model expression true))
        normalized (.replace text (js/RegExp. "^\\(- (\\d+)\\)$") "-$1")
        result (js/Number normalized)]
    (when-not (.test (js/RegExp. "^-?\\d+$") normalized)
      (throw (js/Error. (str "Not an integer model value: " text))))
    (when-not (js/Number.isSafeInteger result)
      (throw (js/Error. (str "Unsafe model integer: " text))))
    result))

(defn solver-error [instance status]
  (let [reason (if (= status "unknown") (.reasonUnknown instance) status)
        error (js/Error. (str "Solver returned " status ": " reason))]
    (set! (.-code error)
          (cond (= status "unsat") "UNSAT"
                (= reason "timeout") "TIMEOUT"
                :else "UNKNOWN"))
    error))

(defn check [instance]
  (.then (.check instance)
         (fn [status]
           (if (= status "sat")
             (.model instance)
             (throw (solver-error instance status))))))
