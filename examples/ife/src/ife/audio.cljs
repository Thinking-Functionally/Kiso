(ns ife.audio)

(def !context (atom nil))
(def !drone (atom nil))
(def !heart (atom nil))
(def !muted (atom false))

(defn ensure! []
  (when-not @!context
    (let [Constructor (or (.-AudioContext js/window)
                          (.-webkitAudioContext js/window))]
      (when Constructor
        (reset! !context (js/Reflect.construct Constructor #js [])))))
  @!context)

(defn- noise-buffer [context]
  (let [length (* 2 (.-sampleRate context))
        buffer (.createBuffer context 1 length (.-sampleRate context))
        data (.getChannelData buffer 0)]
    (dotimes [index length]
      (aset data index (- (* 2 (js/Math.random)) 1)))
    buffer))

(defn- make-drone [context {:keys [freq cut]}]
  (let [gain (.createGain context)
        oscillator-one (.createOscillator context)
        oscillator-two (.createOscillator context)
        noise (.createBufferSource context)
        filter-node (.createBiquadFilter context)
        now (.-currentTime context)]
    (set! (.. oscillator-one -frequency -value) freq)
    (set! (.. oscillator-two -frequency -value) (* 2.003 freq))
    (set! (.-buffer noise) (noise-buffer context))
    (set! (.-loop noise) true)
    (set! (.-type filter-node) "lowpass")
    (set! (.. filter-node -frequency -value) cut)
    (.connect oscillator-one gain)
    (.connect oscillator-two gain)
    (.connect noise filter-node)
    (.connect filter-node gain)
    (.connect gain (.-destination context))
    (.setValueAtTime (.-gain gain) 0 now)
    (.linearRampToValueAtTime (.-gain gain) 0.05 (+ now 3))
    (.start oscillator-one)
    (.start oscillator-two)
    (.start noise)
    {:gain gain :nodes [oscillator-one oscillator-two noise]}))

(defn- fade-out! [context {:keys [gain nodes]}]
  (let [now (.-currentTime context)]
    (.linearRampToValueAtTime (.-gain gain) 0 (+ now 2.5))
    (doseq [node nodes]
      (.stop node (+ now 2.6)))))

(defn drone! [moods region]
  (when (and @!context (not @!muted))
    (let [context @!context]
      (when @!drone
        (fade-out! context @!drone))
      (reset! !drone
              (make-drone context
                          (get moods region (get moods :default)))))))

(defn- thump! []
  (when @!context
    (let [context @!context
          oscillator (.createOscillator context)
          gain (.createGain context)
          now (.-currentTime context)]
      (set! (.. oscillator -frequency -value) 52)
      (.connect oscillator gain)
      (.connect gain (.-destination context))
      (.setValueAtTime (.-gain gain) 0.25 now)
      (.exponentialRampToValueAtTime (.-gain gain) 0.001 (+ now 0.25))
      (.start oscillator)
      (.stop oscillator (+ now 0.3)))))

(defn heartbeat! [on?]
  (if (and on? @!context (not @!muted) (not @!heart))
    (reset! !heart
            (js/setInterval
             (fn []
               (thump!)
               (js/setTimeout thump! 220))
             1100))
    (when (and (not on?) @!heart)
      (js/clearInterval @!heart)
      (reset! !heart nil))))

(defn observer [story]
  (fn [event state]
    (case (first event)
      :entered (drone! (:audio story)
                       (get-in story [:rooms (:room state) :region]))
      :dark (heartbeat! (second event))
      nil)))

(defn toggle-mute! [story]
  (swap! !muted not)
  (if @!muted
    (do
      (heartbeat! false)
      (when @!drone
        (fade-out! @!context @!drone)
        (reset! !drone nil)))
    (when @!context
      (drone! (:audio story)
              (get-in story [:rooms :dark-room :region])))))
