(ns vis-music.core-test
  (:require [clojure.java.io :as io]
            [clojure.test :refer [deftest is run-tests]]
            [vis.extension :as vis]
            [vis-lang-interface.runtime :as runtime]
            [vis-music.core :as music]
            [vis-music.test-host :as host]))

(defn- temp-root []
  (str (java.nio.file.Files/createTempDirectory "vis-music-test-" (make-array java.nio.file.attribute.FileAttribute 0))))

(defn- cleanup [root]
  (doseq [file (reverse (file-seq (io/file root)))] (io/delete-file file true)))

(deftest standalone-node-tools
  (let [root (temp-root)
        fixture (host/fixtures)]
    (try
      (let [results (host/with-host root #(host/replay fixture))]
        (is (= "code" (get-in results [0 "source"])))
        (is (= 16 (get-in results [0 "events_in_4_cycles"])))
        (is (true? (get-in results [1 "is_saved"])))
        (is (= (str (io/file root "songs/demo.strudel")) (get-in results [2 "source"])))
        (is (= ["c3" "e3"] (mapv #(get-in % ["value" "note"]) (get-in results [3 "events"]))))
        (is (= "lead" (get-in results [4 "files" 0 "layer"])))
        (is (= "music-test-audio" (get-in results [4 "files" 0 "attachment_id"])))
        (is (pos? (get-in results [4 "files" 0 "size_bytes"])))
        (is (some #{"sine"} (get-in results [5 "synths"])))
        (is (false? (get-in results [6 "is_playing"])))
        (is (false? (get-in results [8 "is_playing"])))
        (doseq [[call result] (map vector (get fixture "calls") results)
                :when (get call "error")]
          (is (= {"error" (get call "error")} result)))
        (is (not-any? #(.startsWith (.getName %) "music-render-") (.listFiles (io/file root "state")))))
      (finally (cleanup root)))))

(deftest compressed-export
  (let [root (temp-root)
        track (get (host/fixtures) "track")]
    (try
      (host/with-host root
        #(let [result (music/export track "out/demo.mp3" {:cycles 1 :tail 0})
               file (first (:files result))]
           (is (= (str (io/file root "out/demo.mp3")) (:path file)))
           (is (> (:size-bytes file) 1000))))
      (finally (cleanup root)))))

(deftest live-replacement-and-worker-failure
  (let [root (temp-root)
        request (atom nil)
        next-reply (atom nil)
        shutdowns (atom 0)
        track (get (host/fixtures) "track")]
    (try
      (with-redefs [vis/getenv (fn [key] (when (= key "VIS_MUSIC_WEBAUDIO") "/unused"))
                    runtime/start (fn [argv _opts] (is (= "node" (first argv))) :handle)
                    runtime/request (fn [handle payload _seconds opts]
                                      (is (= :handle handle))
                                      (is (= (:id payload) (:wants opts)))
                                      (reset! request payload)
                                      (or @next-reply (throw (ex-info "The engine stopped." {}))))
                    runtime/running? (constantly true)
                    runtime/stop (fn [_] (swap! shutdowns inc))]
        (host/with-host root
          #(do
             (reset! next-reply {"ok" true "playing" true "cycle" 0 "cps" 1 "events_sent" 1
                                 "output" "test" "layers" [{"name" "lead" "playing" true}]})
             (is (true? (:is-playing (music/play track {:layers "lead"}))))
             (is (= ["lead"] (:layers @request)))
             (swap! next-reply assoc "changed" true)
             (is (true? (:is-changed (music/play track {}))))
             (is (= "code" (:source (music/status))))
             (reset! next-reply {"ok" false "error" "cannot stop"})
             (is (thrown-with-msg? Exception #"cannot stop" (music/stop {})))
             (reset! next-reply {"ok" true "playing" false "cps" 1})
             (is (false? (:is-playing (music/stop {:shutdown true}))))
             (is (= 1 @shutdowns))
             (reset! next-reply nil)
             (is (thrown-with-msg? Exception #"engine stopped" (music/status)))
             (is (= 2 @shutdowns)))))
      (finally (cleanup root)))))

(deftest unsupported-sdk-fails-closed
  (binding [vis/*host-call* (fn [op _arg]
                            (case op
                              :workspace-root "/unused"
                              :state-dir "/unused"
                              :temp-dir (System/getProperty "java.io.tmpdir")
                              :env nil
                              :shell (throw (ex-info "The session jail is not available." {}))))]
    (is (thrown-with-msg? Exception #"session jail is not available"
                          (music/check (get (host/fixtures) "track"))))))

(defn -main []
  (let [{:keys [fail error]} (run-tests 'vis-music.core-test)]
    (shutdown-agents)
    (when (or (pos? (long fail)) (pos? (long error))) (System/exit 1))))
