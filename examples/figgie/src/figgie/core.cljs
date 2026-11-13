(ns figgie.core
  (:require [figgie.app :as app]))

;; This Kiso version ignores string :require specs; only asset imports need js*.
(js* "import css from '../style.css?inline';
import report from '../../research-results/forecast.json';
import example from '../../research-results/example-book.json';")

(app/start js/report js/example)

;; su components use a shadow root, so keep the stylesheet local to the app.
(let [element (js/document.querySelector "lob-app")
      root (when element (.-shadowRoot element))]
  (when root
    (let [style (js/document.createElement "style")]
      (set! (.-textContent style) js/css)
      (.prepend root style))))

(set! (.-margin (.-style (.-body js/document))) "0")
(set! (.-background (.-style (.-body js/document))) "#f6f5ee")
