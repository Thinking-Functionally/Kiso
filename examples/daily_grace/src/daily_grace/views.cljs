(ns daily-grace.views
  (:require [su.core :as su :refer [defc defstyle]]
            [daily-grace.i18n :as i18n :refer [t]]
            [daily-grace.model :as model]
            [daily-grace.plan :as plan]
            [daily-grace.store :as store]))

(defn emit [event] (store/emit event))

;; -- Styles --

(defstyle app-styles
  [:host {:display "block" :height "100%"}]
  [:.app {:--bg "#faf6ef" :--surface "#ffffff" :--ink "#2b2622" :--muted "#7a7066"
          :--line "#e6dfd2" :--accent "#3f7d5c" :--accent-ink "#ffffff" :--hl "#f6e3b4"
          :--danger "#b3412f"
          :display "flex" :flex-direction "column" :height "100%" :position "relative"
          :background "var(--bg)" :color "var(--ink)"
          :font-family "-apple-system, 'Helvetica Neue', Roboto, sans-serif"}]
  [:.app.dark {:--bg "#14120f" :--surface "#1e1b17" :--ink "#ece5d8" :--muted "#9a9082"
               :--line "#322d26" :--accent "#6cb58c" :--accent-ink "#10150f" :--hl "#4a3d1d"
               :--danger "#e07a66"}]
  [:.top-pad {:height "max(env(safe-area-inset-top), var(--safe-area-inset-top, 0px))"
              :flex "none"}]
  [:.content {:flex "1" :overflow-y "auto" :-webkit-overflow-scrolling "touch"}]
  [:.bottom-pad {:height "max(env(safe-area-inset-bottom), var(--safe-area-inset-bottom, 0px))"
                 :flex "none" :background "var(--surface)"}]
  [:.serif {:font-family "Georgia, 'Noto Serif', 'Noto Serif CJK TC', 'PingFang TC', serif"}]
  ;; header
  [:.bar {:display "flex" :align-items "center" :gap "8px" :padding "10px 16px"
          :border-bottom "1px solid var(--line)" :background "var(--bg)"}]
  [:.bar-title {:flex "1" :font-size "18px" :font-weight "600"}]
  [:.chip-btn {:border "1px solid var(--line)" :background "var(--surface)" :color "var(--ink)"
               :border-radius "18px" :padding "6px 12px" :font-size "14px" :cursor "pointer"}]
  [:.chip-on {:background "var(--accent)" :color "var(--accent-ink)" :border-color "var(--accent)"}]
  [:.passage-btn {:font-size "18px" :font-weight "600" :background "none" :border "none"
                  :color "var(--ink)" :cursor "pointer" :padding "4px 0"}
   [:.serif]]
  ;; reader
  [:.verses {:padding "18px 20px 120px" :max-width "680px" :margin "0 auto"}]
  [:.verse {:padding "4px 6px" :border-radius "6px" :line-height "1.8" :cursor "pointer"}]
  [:.verse.sel {:background "var(--hl)"}]
  [:.vn {:font-size "0.6em" :color "var(--accent)" :font-weight "700" :vertical-align "super"
         :margin-right "4px"}]
  [:.pager {:display "flex" :justify-content "space-between" :padding "16px 0 0"}]
  [:.sel-bar {:position "sticky" :bottom "0" :display "flex" :align-items "center" :gap "8px"
              :padding "10px 16px" :background "var(--surface)" :border-top "1px solid var(--line)"}]
  [:.grow {:flex "1" :font-size "14px" :color "var(--muted)"}]
  [:.primary {:background "var(--accent)" :color "var(--accent-ink)" :border "none"
              :border-radius "20px" :padding "9px 16px" :font-size "14px" :font-weight "600"
              :cursor "pointer"}]
  [:.ghost {:background "none" :border "none" :color "var(--muted)" :font-size "14px"
            :cursor "pointer" :padding "8px"}]
  [:.danger {:color "var(--danger)"}]
  ;; picker
  [:.sheet {:position "absolute" :inset "0" :background "var(--bg)" :z-index "5"
            :display "flex" :flex-direction "column"}]
  [:.sheet-body {:flex "1" :overflow-y "auto" :padding "8px 16px 32px"}]
  [:.group {:font-size "12px" :letter-spacing "1px" :text-transform "uppercase"
            :color "var(--muted)" :padding "16px 0 6px"}]
  [:.book-grid {:display "grid" :grid-template-columns "repeat(2, 1fr)" :gap "6px"}]
  [:.book {:text-align "left" :padding "10px 12px" :border "1px solid var(--line)"
           :background "var(--surface)" :color "var(--ink)" :border-radius "10px" :font-size "15px"
           :cursor "pointer"}]
  [:.chap-grid {:display "grid" :grid-template-columns "repeat(5, 1fr)" :gap "8px" :padding-top "12px"}]
  [:.chap {:padding "12px 0" :text-align "center" :border "1px solid var(--line)"
           :background "var(--surface)" :color "var(--ink)" :border-radius "10px" :font-size "16px"
           :cursor "pointer"}]
  ;; journal
  [:.entries {:padding "12px 16px 24px" :display "flex" :flex-direction "column" :gap "10px"}]
  [:.entry {:text-align "left" :border "1px solid var(--line)" :background "var(--surface)"
            :color "var(--ink)" :border-radius "12px" :padding "12px 14px" :cursor "pointer"}]
  [:.entry-ref {:font-size "16px" :font-weight "600" :margin-bottom "2px"}]
  [:.entry-date {:font-size "12px" :color "var(--muted)" :margin-bottom "6px"}]
  [:.entry-snip {:font-size "14px" :color "var(--muted)" :line-height "1.4"
                 :display "-webkit-box" :-webkit-line-clamp "2" :-webkit-box-orient "vertical"
                 :overflow "hidden"}]
  [:.empty {:padding "48px 28px" :text-align "center" :color "var(--muted)" :line-height "1.5"}]
  [:.plan {:margin "12px 16px 0" :padding "10px 12px" :background "var(--surface)"
           :border "1px solid var(--line)" :border-radius "12px"}]
  [:.plan-head {:display "flex" :justify-content "space-between" :align-items "baseline"
                :margin-bottom "4px"}]
  [:.plan-title {:font-weight "700" :font-size "14px"}]
  [:.plan-day {:font-size "12px" :color "var(--muted)"}]
  [:.plan-row {:display "flex" :align-items "center" :gap "12px" :padding "6px 0"}]
  [:.plan-chk {:width "28px" :height "28px" :border-radius "50%" :flex "none"
               :border "2px solid var(--line)" :background "transparent" :color "var(--accent-ink)"
               :font-size "16px" :line-height "1" :padding "0"}]
  [:.plan-chk.on {:background "var(--accent)" :border-color "var(--accent)"}]
  [:.plan-lbl {:flex "1" :display "flex" :flex-direction "column" :align-items "flex-start"
               :background "transparent" :border "none" :padding "0" :color "var(--ink)"
               :text-align "left" :font-size "16px"}]
  [:.plan-slot {:font-size "11px" :color "var(--muted)" :text-transform "uppercase"
                :letter-spacing "0.06em"}]
  [:.plan-ref {:font-size "17px"}]
  [:.strike {:opacity "0.55" :text-decoration "line-through"}]
  [:.time {:font-size "16px" :padding "6px 10px" :border "1px solid var(--line)"
           :border-radius "10px" :background "var(--surface)" :color "var(--ink)"}]
  [:.quick {:width "100%" :margin-top "6px"}]
  [:.row.stack {:flex-direction "column" :align-items "stretch" :gap "8px"}]
  [:.langs {:display "flex" :flex-wrap "wrap" :gap "8px"}]
  [:.url {:flex "1" :min-width "0" :font-size "15px" :padding "8px 10px" :border "1px solid var(--line)"
          :border-radius "10px" :background "var(--surface)" :color "var(--ink)"}]
  [:.note {:font-size "13px" :color "var(--muted)"}]
  [:.note.bad {:color "var(--danger)"}]
  [:.memo {:padding "24px 20px" :display "flex" :flex-direction "column" :gap "16px"}]
  [:.memo-ref {:font-size "22px" :font-weight "700"}]
  [:.memo-text {:font-size "20px" :line-height "1.7" :white-space "pre-wrap"}]
  [:.memo-btns {:display "flex" :flex-wrap "wrap" :gap "8px"}]
  [:.pane {:display "flex" :flex-direction "column" :min-height "100%"}]
  [:.editor {:flex "1 0 auto" :padding "14px 16px 32px" :display "flex" :flex-direction "column" :gap "14px"}]
  [:.label {:font-size "12px" :letter-spacing "1px" :text-transform "uppercase" :font-weight "700"
            :color "var(--accent)" :margin-bottom "4px"}]
  [:.field {:width "100%" :min-height "96px" :resize "vertical" :padding "10px 12px"
            :border "1px solid var(--line)" :border-radius "10px" :background "var(--surface)"
            :color "var(--ink)" :font-size "16px" :line-height "1.5" :font-family "inherit"
            :outline "none" :box-sizing "border-box" :display "block"}]
  [:.field:focus {:border-color "var(--accent)"}]
  [:.field.big {:min-height "120px"}]
  [:.ref-input {:box-sizing "border-box" :width "100%" :padding "10px 12px" :border "1px solid var(--line)"
                :border-radius "10px" :background "var(--surface)" :color "var(--ink)"
                :font-size "17px" :font-weight "600" :outline "none"}]
  [:.status {:font-size "12px" :color "var(--muted)"}]
  [:.confirm {:display "flex" :align-items "center" :gap "8px" :padding "8px 0"}]
  ;; settings
  [:.settings {:padding "8px 16px 32px"}]
  [:.row {:display "flex" :align-items "center" :justify-content "space-between" :gap "12px"
          :padding "14px 0" :border-bottom "1px solid var(--line)"}]
  [:.row-label {:font-size "16px"}]
  [:.seg {:display "flex" :gap "6px"}]
  [:.about {:padding "18px 0" :font-size "13px" :color "var(--muted)" :line-height "1.5"}]
  ;; editor blocks
  [:.blk {:border-left "4px solid var(--c)" :background "var(--cbg)" :border-radius "10px"
          :padding "10px 12px"}]
  [:.blk-label {:font-size "12px" :letter-spacing "1px" :text-transform "uppercase"
                :font-weight "700" :color "var(--c)" :margin-bottom "4px"}]
  [:.field.in {:background "transparent" :border "none" :padding "4px 0" :min-height "72px"}]
  [:.blk.s {:--c "#3f7d5c" :--cbg "#eaf3ed"}]
  [:.blk.o {:--c "#b07d12" :--cbg "#fbf1dc"}]
  [:.blk.a {:--c "#3b6ea8" :--cbg "#e6eef8"}]
  [:.blk.p {:--c "#b0546a" :--cbg "#f8e8ec"}]
  [:.blk.s.dk {:--c "#6cb58c" :--cbg "#1d2a22"}]
  [:.blk.o.dk {:--c "#d9a53a" :--cbg "#2c2515"}]
  [:.blk.a.dk {:--c "#7aa6dc" :--cbg "#1b2433"}]
  [:.blk.p.dk {:--c "#d98298" :--cbg "#2f1d23"}]
  [:.tools {:position "sticky" :bottom "0" :z-index "2"}]
  [:.fmt {:display "flex" :gap "6px" :padding "8px 12px" :background "var(--surface)"
          :border-top "1px solid var(--line)"}]
  [:.fmt-btn {:min-width "38px" :height "36px" :border "1px solid var(--line)" :border-radius "8px"
              :background "var(--bg)" :color "var(--ink)" :font-size "16px" :cursor "pointer"}]
  [:.fmt-btn.wide {:padding "0 12px" :font-size "13px"}]
  [:.fmt-btn.on {:background "var(--accent)" :color "var(--accent-ink)" :border-color "var(--accent)"}]
  [:.slash {:margin "0 12px 6px" :background "var(--surface)" :border "1px solid var(--line)"
            :border-radius "12px" :overflow "hidden" :box-shadow "0 4px 16px rgba(0,0,0,0.15)"}]
  [:.slash-item {:display "block" :width "100%" :text-align "left" :padding "12px 14px"
                 :background "none" :border "none" :border-bottom "1px solid var(--line)"
                 :color "var(--ink)" :font-size "15px" :cursor "pointer"}]
  [:.slash-none {:padding "12px 14px" :color "var(--muted)" :font-size "14px"}]
  [:.tpl {:display "block" :width "100%" :text-align "left" :padding "14px" :margin-bottom "10px"
          :background "var(--surface)" :border "1px solid var(--line)" :border-radius "12px"
          :color "var(--ink)" :cursor "pointer"}]
  [:.tpl-name {:font-size "17px" :font-weight "600" :margin-bottom "2px"}]
  [:.tpl-desc {:font-size "13px" :color "var(--muted)"}]
  [:.md {:line-height "1.6" :font-size "16px"}]
  [:.md-h {:font-size "19px" :font-weight "700" :margin "4px 0"}]
  [:.md-q {:border-left "3px solid var(--line)" :padding-left "10px" :color "var(--muted)"}]
  [:.md-li {:padding-left "4px"}]
  [:.md-hr {:border-top "1px solid var(--line)" :margin "8px 0"}]
  [:.md-gap {:height "8px"}]
  [:.md-empty {:opacity "0.5" :font-style "italic" :padding "6px 0"}]
  ;; search
  [:.search-input {:box-sizing "border-box" :min-width "0" :flex "1" :padding "10px 12px" :border "1px solid var(--line)"
                   :border-radius "10px" :background "var(--surface)" :color "var(--ink)"
                   :font-size "16px" :outline "none"}]
  [:.subtabs {:display "flex" :gap "20px" :padding "8px 16px 0" :border-bottom "1px solid var(--line)"}]
  [:.subtab {:background "none" :border "none" :border-bottom "2px solid transparent"
             :color "var(--muted)" :padding "6px 0" :font-size "14px" :cursor "pointer"}]
  [:.subtab.on {:color "var(--accent)" :border-bottom-color "var(--accent)" :font-weight "600"}]
  [:.count {:font-size "12px" :color "var(--muted)" :padding "10px 16px 4px"}]
  [:.cloud {:padding "14px 16px 24px"}]
  [:.cloud-head {:display "flex" :justify-content "space-between" :align-items "center" :margin-bottom "10px"}]
  [:.cloud-title {:font-size "13px" :font-weight "700" :color "var(--muted)" :text-transform "uppercase"
                  :letter-spacing "0.06em"}]
  [:.chips {:display "flex" :gap "6px"}]
  [:.chip {:padding "4px 10px" :border "1px solid var(--line)" :border-radius "14px" :background "none"
           :color "var(--muted)" :font-size "12px" :cursor "pointer"}]
  [:.chip.on {:background "var(--accent)" :color "var(--accent-ink)" :border-color "var(--accent)"}]
  [:.cloud-words {:display "flex" :flex-wrap "wrap" :gap "4px 14px" :align-items "baseline" :justify-content "center"}]
  [:.cloud-word {:background "none" :border "none" :padding "4px 2px" :cursor "pointer" :line-height "1.2"
                 :font-family "Georgia, 'Times New Roman', serif"}]
  [:.cloud-word.hi {:color "var(--accent)" :font-weight "700"}]
  [:.cloud-word.mid {:color "var(--ink)"}]
  [:.cloud-word.lo {:color "var(--muted)"}]
  [:.results {:padding-bottom "24px"}]
  [:.result {:display "block" :width "100%" :text-align "left" :background "none" :border "none"
             :border-bottom "1px solid var(--line)" :padding "12px 16px" :color "var(--ink)"
             :cursor "pointer"}]
  [:.result-ref {:font-size "13px" :font-weight "700" :color "var(--accent)" :margin-bottom "2px"}]
  [:.result-text {:font-size "16px" :line-height "1.5"}]
  [:.empty.small {:padding "20px"}]
  ;; diary
  [:.diary {:padding "12px 16px 28px"}]
  [:.stats {:display "flex" :gap "8px" :margin-bottom "14px"}]
  [:.stat {:flex "1" :text-align "center" :padding "10px 4px" :background "var(--surface)"
           :border "1px solid var(--line)" :border-radius "10px"}]
  [:.stat-n {:font-size "22px" :font-weight "700" :color "var(--accent)"}]
  [:.stat-l {:font-size "11px" :color "var(--muted)"}]
  [:.cal {:background "var(--surface)" :border "1px solid var(--line)" :border-radius "12px"
          :padding "10px"}]
  [:.cal-grid {:display "grid" :grid-template-columns "repeat(7, 1fr)" :gap "4px"
               :margin-bottom "4px"}]
  [:.wd {:text-align "center" :font-size "11px" :color "var(--muted)" :padding "4px 0"}]
  [:.day {:height "38px" :border "none" :background "none" :color "var(--ink)" :font-size "14px"
          :border-radius "50%" :cursor "pointer" :position "relative"}]
  [:.day.has {:font-weight "700"}]
  [:.day.has:after {:content "''" :position "absolute" :bottom "3px" :left "50%"
                    :width "5px" :height "5px" :margin-left "-2.5px" :border-radius "50%"
                    :background "var(--accent)"}]
  [:.day.today {:border "1px solid var(--accent)"}]
  [:.day.picked {:background "var(--accent)" :color "var(--accent-ink)"}]
  [:.day-title {:font-size "13px" :color "var(--muted)" :margin "16px 0 8px"}]
  [:.entries.flat {:padding "0"}]
  [:.none {:display "none"}]
  ;; tab bar
  [:.tabs {:display "flex" :background "var(--surface)" :border-top "1px solid var(--line)"
           :flex "none"}]
  [:.tab {:flex "1" :padding "10px 0 8px" :border "none" :background "none" :color "var(--muted)"
          :font-size "12px" :cursor "pointer" :display "flex" :flex-direction "column"
          :align-items "center" :gap "2px"}]
  [:.tab.on {:color "var(--accent)" :font-weight "700"}]
  [:.tab-ico {:font-size "20px" :line-height "1"}]
  [:.center {:flex "1" :display "flex" :align-items "center" :justify-content "center"
            :padding "32px" :text-align "center" :color "var(--muted)"}])

;; -- Reader --

(defn verse-view [selected n v]
  [:div {:class (if (contains? selected n) "verse sel" "verse")
         :on-click (fn [_] (emit [:toggle-verse n]))}
   [:span {:class "vn"} (str n)]
   (:text v)])

(defn picker-view [s]
  (let [p (get-in s [:read :picker])
        tr (get-in s [:settings :translation])
        books (:books s)
        group (fn [title testament]
                [:div
                 [:div {:class "group"} title]
                 [:div {:class "book-grid"}
                  (map (fn [b]
                         [:button {:class "book"
                                   :on-click (fn [_] (emit [:picker {:step :chapter :book (:book_id b)}]))}
                          (if (model/zh? tr) (:name_zh b) (:name_en b))])
                       (filter (fn [b] (= (:testament b) testament)) books))]])]
    [:div {:class "sheet"}
     [:div {:class "bar"}
      [:button {:class "ghost"
                :on-click (fn [_] (emit [:picker (if (= (:step p) :chapter) {:step :book} nil)]))}
       (if (= (:step p) :chapter) (t :back) (t :cancel))]
      [:div {:class "bar-title"}
       (if (= (:step p) :chapter)
         (model/book-name s (:book p) tr)
         (t :choose-book))]]
     [:div {:class "sheet-body"}
      (if (= (:step p) :chapter)
        [:div {:class "chap-grid"}
         (map (fn [c]
                [:button {:class "chap" :on-click (fn [_] (emit [:open-chapter (:book p) c]))}
                 (str c)])
              (range 1 (inc (:chapters (model/book-of s (:book p))))))]
        [:div
         (group (t :old-testament) "OT")
         (group (t :new-testament) "NT")])]]))

(defn plan-row [s slot title chs]
  (let [done? (contains? (:plan-done s) (plan/done-key (model/today-str) slot))
        [b c] (first chs)]
    [:div {:class "plan-row"}
     [:button {:class (if done? "plan-chk on" "plan-chk")
               :on-click (fn [_] (emit [:plan-toggle slot]))} (if done? "\u2713" "")]
     [:button {:class "plan-lbl" :on-click (fn [_] (emit [:open-ref b c]))}
      [:span {:class "plan-slot"} title]
      [:span {:class (if done? "plan-ref serif strike" "plan-ref serif")} (model/plan-label s chs)]]]))

(defn plan-card [s]
  (let [day (plan/plan-day (get-in s [:settings :plan-start]) (model/today-str))
        p (plan/today-plan (:books s) day)]
    (if (nil? p)
      [:div {:class "none"}]
      [:div {:class "plan"}
       [:div {:class "plan-head"}
        [:span {:class "plan-title"} (t :plan-today)]
        [:span {:class "plan-day"} (-> (t :plan-day-fmt) (.replace "{0}" day) (.replace "{1}" plan/plan-days))]]
       (plan-row s :am (t :plan-am) (:am p))
       (plan-row s :pm (t :plan-pm) (:pm p))
       [:button {:class "primary quick" :on-click (fn [_] (emit [:new-entry-quick]))}
        (t :quick-start)]])))

(defn memo-card [s]
  (let [n (count (:cards s))
        due (count (model/due-cards s))]
    (if (= n 0)
      [:div {:class "none"}]
      [:div {:class "plan"}
       [:div {:class "plan-head"}
        [:span {:class "plan-title"} (t :memorize)]
        [:span {:class "plan-day"} (-> (t :memo-due-fmt) (.replace "{0}" due) (.replace "{1}" n))]]
       (if (> due 0)
         [:button {:class "primary quick" :on-click (fn [_] (emit [:review-open]))} (t :memo-review)]
         [:div {:class "note"} (t :memo-done)])])))

(defn review-view [s]
  (let [due (model/due-cards s)
        c (first due)
        shown? (get-in s [:review :shown?])]
    [:div {:class "pane"}
     [:div {:class "bar"}
      [:button {:class "chip-btn" :on-click (fn [_] (emit [:review-close]))} (t :close)]
      [:div {:class "bar-title"} (str (count due) " " (t :memo-left))]]
     (if (nil? c)
       [:div {:class "center"} (t :memo-done)]
       [:div {:class "memo"}
        [:div {:class "serif memo-ref"} (:ref_label c)]
        (if shown?
          [:div {:class "serif memo-text"} (:text c)]
          [:div {:class "note"} (t :memo-hint)])
        (if shown?
          [:div {:class "memo-btns"}
           [:button {:class "ghost" :on-click (fn [_] (emit [:review-grade (:id c) :again]))} (t :memo-again)]
           [:button {:class "chip-btn chip-on" :on-click (fn [_] (emit [:review-grade (:id c) :good]))} (t :memo-good)]
           [:button {:class "chip-btn" :on-click (fn [_] (emit [:review-grade (:id c) :easy]))} (t :memo-easy)]
           [:button {:class "ghost" :on-click (fn [_] (emit [:card-delete (:id c)]))} (t :memo-delete)]]
          [:button {:class "primary quick" :on-click (fn [_] (emit [:review-show]))} (t :memo-show)])])]))

(defn read-view [s]
  (let [r (:read s)
        st (:settings s)
        tr (:translation st)
        selected (:selected r)
        n-sel (count selected)]
    [:div {:class "pane"}
     [:div {:class "bar"}
      [:button {:class "passage-btn serif" :on-click (fn [_] (emit [:picker {:step :book}]))}
       (str (model/book-name s (:book r) tr) " " (:chapter r) " \u25BE")]
      [:div {:class "bar-title"} ""]
      [:button {:class (if (= tr "kjv") "chip-btn chip-on" "chip-btn")
                :on-click (fn [_] (emit [:set-translation "kjv"]))} "KJV"]
      [:button {:class (if (= tr "cuv") "chip-btn chip-on" "chip-btn")
                :on-click (fn [_] (emit [:set-translation "cuv"]))} "\u548C\u5408\u672C"]]
     (plan-card s)
     (memo-card s)
     (if (:loading? r)
       [:div {:class "center"} ""]
       [:div {:class "verses serif" :style {:font-size (str (:font-size st) "px")}}
        (map (fn [v] (verse-view selected (:verse v) v)) (:verses r))
        [:div {:class "pager"}
         [:button {:class "chip-btn" :on-click (fn [_] (emit [:step-chapter -1]))}
          (str "\u2039 " (t :prev))]
         [:button {:class "chip-btn" :on-click (fn [_] (emit [:step-chapter 1]))}
          (str (t :next) " \u203A")]]])
     (if (> n-sel 0)
       [:div {:class "sel-bar"}
        [:div {:class "grow"} (str n-sel " " (t :selected))]
        [:button {:class "ghost" :on-click (fn [_] (emit [:clear-selection]))} (t :clear)]
        [:button {:class "ghost" :on-click (fn [_] (emit [:memo-add]))} (t :memorize)]
        [:button {:class "primary" :on-click (fn [_] (emit [:new-entry-from-selection]))}
         (t :write-soap)]]
       [:div {:class "none"}])]))

;; -- Journal --

(defn snippet [e]
  (let [parts (filter (fn [x] (not= x "")) [(:observation e) (:application e) (:prayer e)])]
    (or (first parts) "")))

(defn entry-card [e]
  [:button {:class "entry" :on-click (fn [_] (emit [:editor-open e]))}
   [:div {:class "entry-ref serif"} (if (= (:ref_label e) "") (t :untitled) (:ref_label e))]
   [:div {:class "entry-date"} (:entry_date e)]
   [:div {:class "entry-snip"} (snippet e)]])

;; -- Editor helpers --
;; Textareas are uncontrolled, so programmatic edits (slash commands, toolbar) write to the element.

(def active-field (atom nil))

(defn set-field! [el text caret]
  (set! (.-value el) text)
  (.focus el)
  (.setSelectionRange el caret caret))

(defn slash-token [el]
  (let [v (.-value el)
        caret (.-selectionStart el)
        m (.match (subs v 0 caret) (js/RegExp. "(^|\\s)/(\\w*)$"))]
    (when m
      (let [q (aget m 2)]
        {:start (- caret (inc (count q))) :end caret :q q}))))

(defn on-field-input [kind ev]
  (let [el (.-target ev)
        tk (slash-token el)]
    (reset! active-field {:el el :kind kind})
    (emit [:editor-set kind (.-value el)])
    (cond
      tk (emit [:slash-set (assoc tk :kind kind)])
      (:slash @store/state) (emit [:slash-close]))))

(defn apply-edit! [f]
  (let [af @active-field]
    (when af
      (let [el (:el af)
            r (f (.-value el) (.-selectionStart el) (.-selectionEnd el))]
        (set-field! el (nth r 0) (nth r 1))
        (emit [:editor-set (:kind af) (nth r 0)])))))

(defn wrap-sel [mark]
  (fn [v a b]
    (let [n (count mark)]
      [(str (subs v 0 a) mark (subs v a b) mark (subs v b))
       (if (= a b) (+ a n) (+ b (* 2 n)))])))

(defn line-prefix [prefix]
  (fn [v a _]
    (let [ls (inc (.lastIndexOf (subs v 0 a) "\n"))]
      [(str (subs v 0 ls) prefix (subs v ls)) (+ a (count prefix))])))

(defn apply-slash! [ins]
  (let [sl (:slash @store/state)
        af @active-field]
    (when (and sl af)
      (let [el (:el af)
            v (.-value el)
            nv (str (subs v 0 (:start sl)) ins (subs v (:end sl)))]
        (set-field! el nv (+ (:start sl) (count ins)))
        (emit [:editor-set (:kind sl) nv])
        (emit [:slash-close])))))

(defn slash-commands [e]
  (let [scripture (str (:scripture e))
        quoted (apply str (interpose "\n" (map (fn [l] (str "> " l)) (vec (.split scripture "\n")))))
        base [{:label (t :cmd-heading) :ins "# "}
              {:label (t :cmd-quote) :ins "> "}
              {:label (t :cmd-list) :ins "- "}
              {:label (t :cmd-divider) :ins "\n---\n"}
              {:label (t :cmd-callout) :ins "> \u2728 "}]]
    (if (= scripture "")
      base
      (concat [{:label (t :cmd-passage) :ins (str "> " (:ref_label e) "\n" quoted "\n")}] base))))

(defn slash-menu [s]
  (let [sl (:slash s)
        open? (and sl (:editor s))
        q (if open? (.toLowerCase (:q sl)) "")
        cmds (if open?
               (filter (fn [c] (>= (.indexOf (.toLowerCase (:label c)) q) 0))
                       (slash-commands (:editor s)))
               [])
        items (if (and open? (empty? cmds))
                [[:div {:class "slash-none"} (t :cmd-none)]]
                (mapv (fn [c] [:button {:class "slash-item" :on-click (fn [_] (apply-slash! (:ins c)))}
                               (:label c)])
                      cmds))]
    (into [:div {:class (if open? "slash" "none")}] items)))

(defn fmt-bar [s]
  [:div {:class "fmt"}
   [:button {:class "fmt-btn" :on-click (fn [_] (apply-edit! (wrap-sel "**")))} "B"]
   [:button {:class "fmt-btn" :on-click (fn [_] (apply-edit! (wrap-sel "*")))} "I"]
   [:button {:class "fmt-btn" :on-click (fn [_] (apply-edit! (line-prefix "# ")))} "H"]
   [:button {:class "fmt-btn" :on-click (fn [_] (apply-edit! (line-prefix "> ")))} "\u275D"]
   [:button {:class "fmt-btn" :on-click (fn [_] (apply-edit! (line-prefix "- ")))} "\u2022"]
   [:div {:class "grow"}]
   [:button {:class (if (:preview? s) "fmt-btn on wide" "fmt-btn wide")
             :on-click (fn [_] (emit [:toggle-preview]))} (t :preview)]])

;; -- Markdown preview --

(defn inline-md [text]
  (into [:span] (map (fn [part]
         (cond
           (and (> (count part) 4) (.startsWith part "**") (.endsWith part "**"))
           [:strong (subs part 2 (- (count part) 2))]
           (and (> (count part) 2) (.startsWith part "*") (.endsWith part "*"))
           [:em (subs part 1 (dec (count part)))]
           :else part))
       (vec (.split text (js/RegExp. "(\\*\\*[^*]+\\*\\*|\\*[^*]+\\*)"))))))

(defn md-line [line]
  (cond
    (.startsWith line "# ") [:div {:class "md-h"} (inline-md (subs line 2))]
    (.startsWith line "> ") [:div {:class "md-q"} (inline-md (subs line 2))]
    (.startsWith line "- ") [:div {:class "md-li"} "\u2022 " (inline-md (subs line 2))]
    (= line "---") [:div {:class "md-hr"}]
    (= line "") [:div {:class "md-gap"}]
    :else [:div {:class "md-p"} (inline-md line)]))

(defn md-view [text]
  (if (= "" (.trim (str text)))
    [:div {:class "md-empty"} (t :preview-empty)]
    [:div {:class "md"} (map md-line (vec (.split (str text) "\n")))]))

;; -- Editor --

(def kinds [[:scripture "s"] [:observation "o"] [:application "a"] [:prayer "p"]])

(defn section [s e idx]
  (let [kind (nth (nth kinds idx) 0)
        cls (nth (nth kinds idx) 1)
        lkey (nth (get model/templates (or (:template e) "soap") (get model/templates "soap")) idx)
        label (t lkey)
        hint (t (keyword (str (name lkey) "-hint")))]
    [:div {:class (str "blk " cls (if (= "dark" (get-in s [:settings :theme])) " dk" ""))}
     [:div {:class "blk-label"} (str (.toUpperCase (subs label 0 1)) " \u00B7 " label)]
     (if (:preview? s)
       (md-view (get e kind))
       [:textarea {:class (if (= kind :scripture) "field in big serif" "field in")
                   :placeholder hint
                   :on-input (fn [ev] (on-field-input kind ev))}
        (get e kind)])]))

(defn editor-view [s]
  (let [e (:editor s)]
    [:div {:class "pane"}
     [:div {:class "bar"}
      [:button {:class "ghost" :on-click (fn [_] (emit [:close-editor]))} (str "\u2039 " (t :back))]
      [:div {:class "bar-title"} ""]
      [:div {:class "status"} (if (= (:save-state s) :saved) (t :saved) (t :saving))]]
     [:div {:class "editor"}
      [:div {:class "status"} (:entry_date e)]
      [:input {:class "ref-input serif" :type "text" :placeholder (t :ref-hint)
               :value (:ref_label e)
               :on-input (fn [ev] (emit [:editor-set :ref_label (.-value (.-target ev))]))}]
      (section s e 0)
      (section s e 1)
      (section s e 2)
      (section s e 3)
      (if (:confirm-delete? s)
        [:div {:class "confirm"}
         [:div {:class "grow"} (t :confirm-delete)]
         [:button {:class "ghost" :on-click (fn [_] (emit [:cancel-delete]))} (t :cancel)]
         [:button {:class "ghost danger" :on-click (fn [_] (emit [:delete-entry]))} (t :delete)]]
        [:button {:class "ghost danger" :on-click (fn [_] (emit [:ask-delete]))} (t :delete)])]
     [:div {:class "tools"}
      (slash-menu s)
      (fmt-bar s)]]))

(defn template-sheet [s]
  (if (:sheet? s)
    [:div {:class "sheet"}
     [:div {:class "bar"}
      [:button {:class "ghost" :on-click (fn [_] (emit [:template-sheet false]))} (t :cancel)]
      [:div {:class "bar-title"} (t :choose-template)]]
     [:div {:class "sheet-body"}
      (map (fn [id]
             [:button {:class "tpl" :on-click (fn [_] (emit [:new-entry id]))}
              [:div {:class "tpl-name"} (t (keyword (str "tpl-" id)))]
              [:div {:class "tpl-desc"} (t (keyword (str "tpl-" id "-desc")))]])
           model/template-order)]]
    [:div {:class "none"}]))

(defn journal-view [s]
  (if (:editor s)
    (editor-view s)
    [:div {:class "pane"}
     [:div {:class "bar"}
      [:div {:class "bar-title serif"} (t :tab-journal)]
      [:button {:class "primary" :on-click (fn [_] (emit [:template-sheet true]))} (str "+ " (t :new-entry))]]
     (if (empty? (:entries s))
       [:div {:class "empty"} (t :journal-empty)]
       [:div {:class "entries"} (map entry-card (:entries s))])
     (template-sheet s)]))

;; -- Settings --

(def url-field (atom ""))

(defn settings-view [s]
  (let [st (:settings s)]
    [:div {:class "pane"}
     [:div {:class "bar"} [:div {:class "bar-title serif"} (t :tab-settings)]]
     [:div {:class "settings"}
      [:div {:class "row"}
       [:div {:class "row-label"} (t :theme)]
       [:div {:class "seg"}
        [:button {:class (if (= (:theme st) "light") "chip-btn chip-on" "chip-btn")
                  :on-click (fn [_] (emit [:set-theme "light"]))} (t :theme-light)]
        [:button {:class (if (= (:theme st) "dark") "chip-btn chip-on" "chip-btn")
                  :on-click (fn [_] (emit [:set-theme "dark"]))} (t :theme-dark)]]]
      [:div {:class "row"}
       [:div {:class "row-label"} (t :font-size)]
       [:div {:class "seg"}
        [:button {:class "chip-btn" :on-click (fn [_] (emit [:font-size -1]))} "A\u2212"]
        [:button {:class "chip-btn" :on-click (fn [_] (emit [:font-size 1]))} "A+"]]]
      [:div {:class "row"}
       [:div {:class "row-label"} (t :translation)]
       [:div {:class "seg"}
        [:button {:class (if (= (:translation st) "kjv") "chip-btn chip-on" "chip-btn")
                  :on-click (fn [_] (emit [:set-translation "kjv"]))} "KJV"]
        [:button {:class (if (= (:translation st) "cuv") "chip-btn chip-on" "chip-btn")
                  :on-click (fn [_] (emit [:set-translation "cuv"]))} "\u548C\u5408\u672C"]]]
      [:div {:class "row stack"}
       [:div {:class "row-label"} (t :language)]
       (into [:div {:class "langs"}]
             (map (fn [[code nm]]
                    [:button {:class (if (= (:lang st) code) "chip-btn chip-on" "chip-btn")
                              :on-click (fn [_] (emit [:lang-set code]))} nm])
                  (i18n/languages)))]
      [:div {:class "row stack"}
       [:div {:class "row-label"} (t :lang-add)]
       [:div {:class "langs"}
        [:input {:class "url" :type "url" :placeholder (t :lang-url)
                 :on-input (fn [ev] (reset! url-field (.-value (.-target ev))))}]
        [:button {:class "chip-btn chip-on"
                  :on-click (fn [_] (emit [:lang-download (or @url-field "")]))}
         (if (= :busy (:lang-status s)) (t :lang-busy) (t :lang-download))]]
       (case (:lang-status s)
         :ok [:div {:class "note"} (t :lang-ok)]
         :failed [:div {:class "note bad"} (t :lang-failed)]
         [:div {:class "none"}])]
      [:div {:class "row"}
       [:div {:class "row-label"} (t :export)]
       [:button {:class "chip-btn chip-on" :on-click (fn [_] (emit [:export]))} (t :export-btn)]]
      [:div {:class "row"}
       [:div {:class "row-label"} (t :reminder)]
       [:div {:class "seg"}
        [:button {:class (if (:reminder-on st) "chip-btn" "chip-btn chip-on")
                  :on-click (fn [_] (emit [:reminder-on false]))} (t :off)]
        [:button {:class (if (:reminder-on st) "chip-btn chip-on" "chip-btn")
                  :on-click (fn [_] (emit [:reminder-on true]))} (t :on)]]]
      (if (:reminder-on st)
        [:div {:class "row"}
         [:div {:class "row-label"} (t :reminder-time)]
         [:input {:class "time" :type "time" :value (:reminder-time st)
                  :on-change (fn [ev] (when (not= "" (.-value (.-target ev)))
                                        (emit [:reminder-time (.-value (.-target ev))])))}]]
        [:div {:class "none"}])
      (if (:reminder-denied? s)
        [:div {:class "about"} (t :reminder-denied)]
        [:div {:class "none"}])
      [:div {:class "about"}
       [:div (t :about-text)]
       [:div {:style {:margin-top "8px"}} (t :licenses)]]]]))

;; -- Search --

(defn contains-ci [hay q] (>= (.indexOf (.toLowerCase (str hay)) (.toLowerCase q)) 0))

(defn entry-matches? [q e]
  (some (fn [k] (contains-ci (get e k) q))
        [:ref_label :scripture :observation :application :prayer]))

(defn bible-result [s tr r]
  [:button {:class "result"
            :on-click (fn [_] (emit [:open-ref (:book_id r) (:chapter r)]))}
   [:div {:class "result-ref"} (model/ref-label s (:book_id r) (:chapter r) [(:verse r)] tr)]
   [:div {:class "result-text serif"} (:text r)]])

(defn pick-word! [ev w]
  (let [root (.getRootNode (.-currentTarget ev))
        input (.querySelector root ".search-input")]
    (when input (set! (.-value input) w))
    (emit [:search-set w])))

(defn cloud-word [mx w]
  (let [word (nth w 0)
        n (nth w 1)
        size (+ 14 (js/Math.round (* 20 (/ n mx))))
        tone (cond (> (/ n mx) 0.66) "hi" (> (/ n mx) 0.33) "mid" :else "lo")]
    [:button {:class (str "cloud-word " tone)
              :style {:font-size (str size "px")}
              :on-click (fn [ev] (pick-word! ev word))}
     word]))

(defn cloud-view [s]
  (let [sr (:search s)
        cl (:cloud sr)
        words (:words cl)
        mx (if (seq words) (apply max (map (fn [w] (nth w 1)) words)) 1)
        scope-btn (fn [k label]
                    [:button {:class (if (= (:cloud-scope sr) k) "chip on" "chip")
                              :on-click (fn [_] (emit [:cloud-scope k]))} label])]
    [:div {:class "cloud"}
     [:div {:class "cloud-head"}
      [:div {:class "cloud-title"} (t :cloud-title)]
      [:div {:class "chips"}
       (scope-btn :all (t :cloud-all))
       (scope-btn :book (t :cloud-book))]]
     (if (:busy? cl)
       [:div {:class "empty"} (t :cloud-busy)]
       [:div {:class "cloud-words"}
        (map (fn [w] (cloud-word mx w)) (sort-by (fn [w] (nth w 0)) words))])]))

(defn search-view [s]
  (let [sr (:search s)
        q (.trim (:query sr))
        scope (:scope sr)
        tr (get-in s [:settings :translation])
        tab-btn (fn [k label]
                  [:button {:class (if (= scope k) "subtab on" "subtab")
                            :on-click (fn [_] (emit [:search-scope k]))} label])
        matches (if (= scope :journal) (filter (fn [e] (entry-matches? q e)) (:entries s)) [])]
    [:div {:class "pane"}
     [:div {:class "bar search-bar"}
      [:input {:class "search-input" :type "search" :placeholder (t :search-hint)
               :value (:query sr)
               :on-input (fn [ev] (emit [:search-set (.-value (.-target ev))]))}]]
     [:div {:class "subtabs"}
      (tab-btn :bible (t :search-bible))
      (tab-btn :journal (t :search-journal))]
     (cond
       (= q "") (if (= scope :journal)
                  [:div {:class "empty"} (t :search-empty)]
                  (cloud-view s))
       (= scope :journal)
       [:div {:class "entries"}
        [:div {:class "count"} (str (count matches) " " (t :results))]
        (map entry-card matches)]
       :else
       [:div {:class "results"}
        [:div {:class "count"} (if (:busy? sr) (t :searching) (str (count (:results sr)) " " (t :results)))]
        (map (fn [r] (bible-result s tr r)) (:results sr))])]))

;; -- Diary --


(defn month-title [m]
  (let [names (.split (t :months) ",")
        year (subs m 0 4)
        name (nth (vec names) (dec (js/parseInt (subs m 5 7) 10)))]
    (if (= (t :weekdays) "Su,Mo,Tu,We,Th,Fr,Sa") (str name " " year) (str year " " name))))

(defn day-cell [m dates today selected d]
  (if (nil? d)
    [:div {:class "day blank"}]
    (let [k (model/day-key m d)
          cls (str "day"
                   (if (= k today) " today" "")
                   (if (= k selected) " picked" "")
                   (if (contains? dates k) " has" ""))]
      [:button {:class cls :on-click (fn [_] (emit [:diary-select k]))}
       (str d)])))

(defn stat-box [n label]
  [:div {:class "stat"}
   [:div {:class "stat-n"} (str n)]
   [:div {:class "stat-l"} label]])

(defn diary-view [s]
  (let [m (get-in s [:diary :month])
        selected (get-in s [:diary :selected])
        today (model/today-str)
        entries (:entries s)
        dates (model/activity-dates s)
        in-month (count (filter (fn [d] (= (model/month-of d) m)) dates))
        pad (model/first-weekday m)
        cells (concat (repeat pad nil) (range 1 (inc (model/days-in-month m))))
        day-entries (filter (fn [e] (= (:entry_date e) selected)) entries)]
    [:div {:class "pane"}
     [:div {:class "bar"}
      [:button {:class "chip-btn" :on-click (fn [_] (emit [:diary-month -1]))} "\u2039"]
      [:div {:class "bar-title serif" :style {:text-align "center"}} (month-title m)]
      [:button {:class "chip-btn" :on-click (fn [_] (emit [:diary-month 1]))} "\u203A"]]
     [:div {:class "diary"}
      [:div {:class "stats"}
       (stat-box in-month (t :stat-month))
       (stat-box (model/streak dates today) (t :stat-streak))
       (stat-box (count entries) (t :stat-total))]
      [:div {:class "cal"}
       [:div {:class "cal-grid"}
        (map (fn [w] [:div {:class "wd"} w]) (vec (.split (t :weekdays) ",")))]
       [:div {:class "cal-grid"}
        (map (fn [d] (day-cell m dates today selected d)) cells)]]
      [:div {:class "day-title"} selected]
      (if (empty? day-entries)
        [:div {:class "empty small"} (t :diary-empty)]
        [:div {:class "entries flat"} (map entry-card day-entries)])]]))

;; -- Shell --

(defn tab-button [s tab icon label]
  [:button {:class (if (= (:tab s) tab) "tab on" "tab")
            :on-click (fn [_] (emit [:nav tab]))}
   [:span {:class "tab-ico"} icon]
   label])

(defn shell-view [s]
  (let [tab (:tab s)]
    [:div {:class "content"}
     (case (if (:review s) :review tab)
       :review (review-view s)
       :read (read-view s)
       :journal (journal-view s)
       :search (search-view s)
       :diary (diary-view s)
       (settings-view s))]))

(defc daily-grace-app
  {:style [app-styles]}
  []
  (fn []
    (let [s @store/state
          _ (i18n/set-lang! (get-in s [:settings :lang]))
          dark? (= "dark" (get-in s [:settings :theme]))
          ready? (:ready? s)]
      [:div {:class (if dark? "app dark" "app")}
       [:div {:class "top-pad"}]
       (cond
         (:error s) [:div {:class "center"}
                     [:div [:div {:class "serif" :style {:font-size "18px"}} (t :error-title)]
                      [:p (:error s)]]]
         (not ready?) [:div {:class "center"} (t :loading)]
         :else (shell-view s))
       (if (and ready? (get-in s [:read :picker]) (= (:tab s) :read))
         (picker-view s)
         [:div {:class "none"}])
       (if ready?
         [:div {:class "tabs"}
          (tab-button s :read "\u2756" (t :tab-read))
          (tab-button s :journal "\u270E" (t :tab-journal))
          (tab-button s :search "\u2315" (t :tab-search))
          (tab-button s :diary "\u25A6" (t :tab-diary))
          (tab-button s :settings "\u2699" (t :tab-settings))]
         [:div {:class "none"}])
       [:div {:class "bottom-pad"}]])))
