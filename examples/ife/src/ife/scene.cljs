(ns ife.scene
  (:require [ife.engine :as e]))

(defn start! [canvas story !game theme]
  (let [width (:width theme)
        height (:height theme)
        buffer (js/document.createElement "canvas")
        _ (set! (.-width buffer) width)
        _ (set! (.-height buffer) height)
        buffer-context (.getContext buffer "2d")
        image (.createImageData buffer-context width height)
        output (.getContext canvas "2d")
        !last-frame (atom 0)]
    (set! (.-imageSmoothingEnabled buffer-context) false)
    (set! (.-imageSmoothingEnabled output) false)
    (js/requestAnimationFrame
     (fn frame [time]
       (when (> (- time @!last-frame) (:frame-ms theme))
         (reset! !last-frame time)
         (let [state (:state @!game)
               room (get-in story [:rooms (:room state)])
               dark? (and (:dark room) (not (e/lit? story state)))
               scene-key (if dark? :dark (:scene room))
               draw (get (:renderers theme) scene-key
                         (get (:renderers theme) :dark))
               data (.-data image)]
           (.clearRect buffer-context 0 0 width height)
           (.clearRect output 0 0 (.-width canvas) (.-height canvas))
           (when draw
             (draw data width height state time))
           (when-let [after-render (:after-render theme)]
             (after-render data width height story state))
           (.putImageData buffer-context image 0 0)
           (.drawImage output buffer 0 0
                       (.-width canvas) (.-height canvas))))
       (js/requestAnimationFrame frame)))))
