;; Edit this file while `npm run demo` is running to see the result update.
(ns demo.main
  (:require [stats.core :as s]))

(def csv "weight,mpg
2.620,21.0
2.875,21.0
2.320,22.8
3.215,21.4
3.440,18.7
3.460,18.1
3.570,14.3
3.190,24.4
3.150,22.8
3.440,19.2
NA,17.8
4.070,16.4
5.250,10.4
2.200,32.4
1.615,30.4
1.835,33.9")

(def cars (s/read-csv csv))
(def model (s/lm cars "mpg ~ weight"))

(defn- show [id property content]
  (aset (js/document.getElementById id) property content))

(show "plot" "innerHTML"
      (-> (s/scatter cars :weight :mpg {:title "Fuel economy by weight"
                                        :x-label "Weight (1000 lb)"
                                        :y-label "Miles per gallon"})
          (s/add-fit model)
          (s/render-svg)))

(show "output" "textContent"
      (str "mpg ~ weight\n\n"
           (apply str (map (fn [c]
                             (str (:term c)
                                  ": estimate " (.toFixed (:estimate c) 4)
                                  ", std. error " (.toFixed (:std-error c) 4)
                                  ", p " (.toExponential (:p c) 3) "\n"))
                           (:coefficients model)))
           "\nR-squared " (.toFixed (:r-squared model) 4)
           "\n" (:n model) " rows used, " (:n-omitted model) " omitted (NA)"))
