(ns vis-music.parity
  (:require [cheshire.core :as json]
            [vis-music.core]
            [vis-music.test-host :as host]))

(defn -main [root]
  (let [results (host/with-host root #(host/replay (host/fixtures)))]
    (println (json/generate-string results))
    (shutdown-agents)))
