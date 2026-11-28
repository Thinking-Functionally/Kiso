(ns ember.ui
  (:require [su.core :as su :refer [defc defstyle]]
            [ife.audio :as audio]
            [ife.automap :as automap]
            [ife.engine :as engine]
            [ember.store :as store :refer [!game]]
            [ember.story :refer [story]]))

(defstyle host-styles
  [:host {:display "block" :height "100%"}])

(defstyle app-styles
  [:.shell {:display "flex" :flex-direction "column" :height "100dvh" :overflow "hidden" :background "#020804" :color "#8affb0" :font-family "\"Courier New\", \"DejaVu Sans Mono\", ui-monospace, Menlo, monospace"}]
  [:.topbar {:display "flex" :align-items "center" :gap "10px" :padding "8px 16px" :border-bottom "2px solid #0a3318" :background "#03100a" :flex-shrink "0"}]
  [:.brand {:font-weight "800" :letter-spacing ".26em" :color "#ffe14a" :font-size "1rem"}]
  [:.where {:flex "1" :color "#5dff8a" :letter-spacing ".1em" :font-size ".9rem" :overflow "hidden" :text-overflow "ellipsis" :white-space "nowrap"}]
  [:.tool {:background "#04140a" :border "1px solid #1f5a33" :color "#8affb0" :padding "4px 10px" :font "inherit" :font-size ".82rem" :cursor "pointer"}]
  [:.tool:hover {:border-color "#5dff8a" :background "#0d3a1c" :color "#d8ffe4"}]
  [:.layout {:flex "1" :min-height "0" :display "grid" :grid-template-columns "minmax(0, 1fr) clamp(280px, 27vw, 360px)"}]
  [:.main-col {:min-width "0" :min-height "0" :display "grid" :grid-template-rows "52fr 48fr"}]
  [:.stage {:position "relative" :min-height "0" :background "#000" :border-bottom "2px solid #0a3318" :overflow "hidden"}]
  [:.scene {:display "block" :width "100%" :height "100%" :object-fit "contain" :image-rendering "pixelated"}]
  [:.compass-slot {:position "absolute" :top "12px" :right "12px" :z-index "5" :width "96px" :text-align "center"}]
  [:.cmp-svg {:width "96px" :height "96px" :overflow "visible"}]
  [:.cmp-ring {:fill "rgba(2, 10, 5, .72)" :stroke "#1f5a33" :stroke-width "1.2"}]
  [:.cmp-tick {:stroke "#1f5a33" :stroke-width "1.5"}]
  [:.cmp-tick.on {:stroke "#5dff8a" :stroke-width "2.2"}]
  [:.cmp-lbl {:fill "#1f7a3e" :font-size "10px" :font-weight "bold" :text-anchor "middle" :font-family "inherit" :cursor "default"}]
  [:.cmp-lbl.on {:fill "#8affb0" :cursor "pointer"}]
  [:.cmp-lbl.on:hover {:fill "#ffe14a"}]
  [:.cmp-vert {:display "flex" :justify-content "center" :gap "8px" :margin-top "2px" :font-size "11px"}]
  [:.cmp-vbtn {:background "none" :border "none" :padding "2px 4px" :font "inherit" :color "#1f5a33" :cursor "default"}]
  [:.cmp-vbtn.on {:color "#8affb0" :cursor "pointer"}]
  [:.cmp-vbtn.on:hover {:color "#ffe14a"}]
  [:.console {:min-height "0" :overflow-y "auto" :background "#04140a" :padding "14px 20px 18px" :display "flex" :flex-direction "column" :gap "12px"}]
  [:.room-title {:margin "0 0 6px" :font-size "1.22rem" :color "#7dffa6" :letter-spacing ".08em"}]
  [:.room-line {:margin "0 0 4px" :line-height "1.65" :color "#c4f5d2" :font-size ".96rem"}]
  [:.actions {:display "flex" :flex-wrap "wrap" :gap "8px"}]
  [:.act {:position "relative" :overflow "hidden" :display "inline-flex" :align-items "center" :gap "8px" :padding "8px 14px" :border "1px solid #3fa863" :background "#072011" :color "#d8ffe4" :font "inherit" :font-size ".92rem" :cursor "pointer"}]
  [:.act:hover {:border-color "#7dffa6" :background "#0e381e"}]
  [:.act:disabled {:color "#3b6649" :border-color "#183823" :background "#041209" :cursor "default"}]
  [:.act.item {:border-color "#b89a55" :background "#141106" :color "#ffe59e"}]
  [:.act.item:hover {:border-color "#ffe14a" :background "#211c0a"}]
  [:.cost {:font-size ".76rem" :color "#f0c674" :opacity ".9"}]
  [:.act:disabled .cost {:color "#5a5034"}]
  [:.cool {:position "absolute" :left "0" :top "0" :bottom "0" :background "rgba(93, 255, 138, .18)" :pointer-events "none"}]
  [:.label {:position "relative"}]
  [:.notes-box {:border-top "1px solid #0c2e18" :padding-top "10px"}]
  [:.note {:margin "0 0 5px" :line-height "1.5" :font-size ".88rem" :color "#9fe8b8"}]
  [:.side-col {:min-height "0" :overflow-y "auto" :background "#03100a" :border-left "2px solid #0a3318" :padding "14px 16px" :display "flex" :flex-direction "column" :gap "18px"}]
  [:.panel-head {:display "flex" :align-items "center" :justify-content "space-between" :margin "0 0 10px" :padding-bottom "6px" :border-bottom "1px solid #0c2e18" :color "#5dff8a" :font-size ".82rem" :letter-spacing ".16em"}]
  [:.room-badge {:color "#8affb0" :font-size ".9rem" :font-weight "bold" :margin-bottom "8px"}]
  [:.exits-label {:color "#2f8a4a" :font-size ".72rem" :letter-spacing ".16em" :margin-bottom "6px"}]
  [:.exits-row {:display "flex" :flex-wrap "wrap" :gap "6px" :margin-bottom "10px"}]
  [:.exit-chip {:background "#061b0e" :border "1px solid #1f5a33" :color "#8affb0" :padding "3px 10px" :font "inherit" :font-size ".82rem" :cursor "pointer"}]
  [:.exit-chip:hover {:border-color "#5dff8a" :color "#ffe14a"}]
  [:.map-hint {:color "#3b6e4a" :font-size ".82rem" :margin "4px 0"}]
  [:.automap {:display "block" :width "100%" :height "180px"}]
  [:.row {:display "flex" :justify-content "space-between" :padding "5px 0" :border-bottom "1px dotted #143620" :font-size ".88rem"}]
  [:.value {:color "#ffe14a"}]
  [:.advanced {:margin-top "auto" :padding-top "8px" :color "#3f7550" :font-size ".78rem"}]
  [:summary {:cursor "pointer"}]
  [:.cmd {:width "100%" :margin-top "8px" :padding "8px 10px" :border "1px solid #1f5a33" :background "#020704" :color "#d8ffe4" :font "inherit" :font-size "16px" :outline "none"}])

(def responsive-styles
  (su/create-stylesheet
   "ember-responsive-styles"
   "@media (max-width: 860px) { .shell { height: auto; min-height: 100dvh; overflow: visible; } .layout { display: flex; flex-direction: column; } .main-col { display: flex; flex-direction: column; } .stage { height: clamp(210px, 38vh, 320px); } .console { overflow: visible; padding: 12px 14px 16px; } .side-col { border-left: 0; border-top: 2px solid #0a3318; overflow: visible; } .compass-slot { width: 74px; top: 8px; right: 8px; } .cmp-svg { width: 74px; height: 74px; } .topbar { padding: 8px 12px; gap: 8px; } }"))

(defn- ui-text [key] (get-in story [:ui key]))

(defn- fill [text item]
  (.replace text "{item}" (str item)))

(defn- play! [f]
  (audio/ensure!)
  (f))

(defn- room-lines [state]
  (let [room (get-in story [:rooms (:room state)])]
    (if (and (:dark room) (not (engine/lit? story state)))
      [(get-in story [:messages :dark-warning])]
      (keep (fn [[condition text]] (when (engine/check state condition) text))
            (:desc room)))))

(defc room-view {:style [app-styles responsive-styles]} []
  (fn []
    (let [state (:state @!game)]
      (into [:section
             [:h1.room-title (engine/room-name story state (:room state))]]
            (map (fn [line] [:p.room-line line]) (room-lines state))))))

(defn- visible-actions [state]
  (filter (fn [action]
            (and (:button action)
                 (or (nil? (:room action)) (= (:room action) (:room state)))
                 (engine/check state (:show action))))
          (:actions story)))

(defn- cooldown-percent [state action]
  (let [left (- (get-in state [:cooldowns (:id action)] 0) (:tick state))
        duration (or (:cooldown action) 0)]
    (if (and (> left 0) (> duration 0)) (* 100 (/ left duration)) 0)))

(defn- action-disabled? [state action]
  (or (> (cooldown-percent state action) 0)
      (not (engine/check state (:if action)))))

(defn- action-button [state action]
  (let [cooling (cooldown-percent state action)]
    [:button.act {:disabled (action-disabled? state action)
                  :on-click (fn [_] (play! #(store/press! action)))}
     [:span.cool {:style (str "width:" cooling "%")}]
     [:span.label (:button action)]
     (when (:cost action)
       [:span.cost (str "(" (:cost action) ")")])]))

(defn- item-button [id]
  [:button.act.item {:on-click (fn [_] (play! #(store/submit! (str "take " (name id)))))}
   [:span.label (fill (ui-text :take-label) (get-in story [:items id :name]))]])

(defn- room-items [state]
  (let [room (get-in story [:rooms (:room state)])]
    (if (and (:dark room) (not (engine/lit? story state)))
      []
      (keep (fn [[id location]] (when (= location (:room state)) id))
            (:items state)))))

(defc actions-view {:style [app-styles responsive-styles]} []
  (fn []
    (let [state (:state @!game)]
      (into [:section.actions]
            (concat (map (fn [action] (action-button state action)) (visible-actions state))
                    (map item-button (room-items state)))))))

(defc notes-view {:style [app-styles responsive-styles]} []
  (fn []
    (let [notes (take 6 (reverse (:notes @!game)))]
      (into [:section.notes-box {:aria-live "polite"}]
            (map-indexed
             (fn [index line]
               [:p.note {:style (str "opacity:" (max 0.25 (- 1 (* 0.14 index))))} line])
             notes)))))

(defn- exit-open? [state direction]
  (let [room (get-in story [:rooms (:room state)])
        guard (get-in room [:guards direction])]
    (and (some? (get-in room [:exits direction]))
         (not (and (:hide guard) (not (engine/check state (:if guard))))))))

(def compass-points
  [{:dir :north :cls "cmp-n"}
   {:dir :east  :cls "cmp-e"}
   {:dir :south :cls "cmp-s"}
   {:dir :west  :cls "cmp-w"}])

(defc compass-view {:style [app-styles responsive-styles]} []
  (fn []
    (let [state (:state @!game)
          labels (ui-text :direction-labels)
          up? (exit-open? state :up)
          down? (exit-open? state :down)]
      [:div
       (into
        [:nav.cmp-rose {:aria-label (ui-text :scene-label)}
         [:span.cmp-hub "◆"]]
        (map
         (fn [{:keys [dir cls]}]
           (let [on? (exit-open? state dir)]
             [:button {:class (str "cmp-btn " cls (when on? " on"))
                       :disabled (not on?)
                       :on-click (fn [_] (when on? (play! #(store/submit! (name dir)))))}
              (get labels dir)]))
         compass-points))
       [:div.cmp-vert
        [:button {:class (if up? "cmp-vbtn on" "cmp-vbtn")
                  :disabled (not up?)
                  :on-click (fn [_] (when up? (play! #(store/submit! "up"))))}
         (str "↑ " (get labels :up))]
        [:button {:class (if down? "cmp-vbtn on" "cmp-vbtn")
                  :disabled (not down?)
                  :on-click (fn [_] (when down? (play! #(store/submit! "down"))))}
         (str "↓ " (get labels :down))]]])))

(defn- open-exits [state]
  (let [exits (get-in story [:rooms (:room state) :exits])]
    (keep (fn [[direction _]]
            (when (exit-open? state direction) direction))
          exits)))

(defc map-view {:style [app-styles responsive-styles]} []
  (fn []
    (let [state (:state @!game)
          exits (open-exits state)
          labels (ui-text :direction-labels)]
      [:section
       [:div.panel-head [:span (ui-text :map-title)]]
       [:div.room-badge (str "► " (engine/room-name story state (:room state)))]
       (when (seq exits)
         [:div
          [:div.exits-label (ui-text :exits-title)]
          (into [:div.exits-row]
                (map (fn [dir]
                       [:button.exit-chip
                        {:on-click (fn [_] (play! #(store/submit! (name dir))))}
                        (get labels dir)])
                     exits))])
       (if (get-in state [:unlocked :map])
         (automap/view story state)
         [:p.map-hint (ui-text :map-hint)])])))

(defn- resource-rows [state]
  (into [[:div.row [:span (ui-text :fire-label)]
          [:span.value (nth (ui-text :fire-labels) (:fire state))]]]
        (map (fn [[key value]]
               [:div.row [:span (get-in story [:resource-names key] (name key))]
                [:span.value value]])
             (:resources state))))

(defn- carried [state]
  (keep (fn [[id location]] (when (= location :player) id)) (:items state)))

(defc stores-view {:style [app-styles responsive-styles]} []
  (fn []
    (let [state (:state @!game)
          items (carried state)]
      [:div
       (if (get-in state [:unlocked :resources])
         (into [:section [:div.panel-head [:span (ui-text :stores-title)]]]
               (resource-rows state))
         [:div])
       (if (seq items)
         (into [:section {:style "margin-top:16px"}
                [:div.panel-head [:span (ui-text :carry-title)]]]
               (map (fn [id] [:div.row [:span (get-in story [:items id :name])]]) items))
         [:div])])))

(defc command-input {:style [app-styles responsive-styles]} []
  [:input.cmd
   {:placeholder (ui-text :input-placeholder)
    :aria-label (ui-text :advanced-title)
    :on-keydown
    (fn [event]
      (when (= (.-key event) "Enter")
        (let [element (.-target event)
              value (.trim (.-value element))]
          (when (not= value "")
            (play! #(store/submit! value)))
          (set! (.-value element) ""))))}])

(defc ember-app {:style [host-styles app-styles responsive-styles]} []
  (fn []
    (let [state (:state @!game)]
      [:div.shell
       [:header.topbar
        [:div.brand (:title story)]
        [:div.where (engine/room-name story state (:room state))]
        [:button.tool {:on-click (fn [_] (play! #(store/submit! "clue")))} (ui-text :clue-label)]
        [:button.tool {:on-click (fn [_] (play! store/restart!))} (ui-text :restart-label)]
        [:button.tool {:on-click (fn [_] (audio/toggle-mute! story))} (ui-text :mute-label)]]
       [:div.layout
        [:div.main-col
         [:section.stage
          [:canvas.scene {:id "scene" :width "512" :height "320"
                          :aria-label (ui-text :scene-label)}]
          [:div.compass-slot [::compass-view]]]
         [:main.console
          [::room-view]
          [::actions-view]
          [::notes-view]]]
        [:aside.side-col
         [::map-view]
         [::stores-view]
         [:details.advanced
          [:summary (ui-text :advanced-title)]
          [::command-input]]]]])))
