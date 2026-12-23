(ns jax.numpy.fft
  "FFT operations from jax-js.numpy.fft.

  Real-to-complex results are JS objects converted to Kiso maps with :real and
  :imag array values. Complex inputs and outputs therefore remain pytrees;
  disposing the returned map disposes both component arrays. Wrapped calls
  retain their inputs. Arguments and shape/axis vectors are converted to the
  JS forms expected by jax-js."
  (:require [jax.runtime :as rt]))

(def raw rt/raw-fft)
(def call rt/call-fft)

(defn fft [& args] (apply rt/call-fft "fft" args))
(defn fft2 [& args] (apply rt/call-fft "fft2" args))
(defn fftn [& args] (apply rt/call-fft "fftn" args))
(defn ifft [& args] (apply rt/call-fft "ifft" args))
(defn ifft2 [& args] (apply rt/call-fft "ifft2" args))
(defn ifftn [& args] (apply rt/call-fft "ifftn" args))
(defn rfft [& args] (apply rt/call-fft "rfft" args))
(defn rfft2 [& args] (apply rt/call-fft "rfft2" args))
(defn rfftn [& args] (apply rt/call-fft "rfftn" args))
(defn irfft [& args] (apply rt/call-fft "irfft" args))
(defn irfft2 [& args] (apply rt/call-fft "irfft2" args))
(defn irfftn [& args] (apply rt/call-fft "irfftn" args))
(defn fftshift [& args] (apply rt/call-fft "fftshift" args))
(defn ifftshift [& args] (apply rt/call-fft "ifftshift" args))
(defn fftfreq [& args] (apply rt/call-fft "fftfreq" args))
(defn rfftfreq [& args] (apply rt/call-fft "rfftfreq" args))
