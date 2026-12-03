(ns vis-music.engine
  (:require [cheshire.core :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [vis.extension :as vis]
            [vis-lang-interface.process :as process]
            [vis-lang-interface.project :as project]
            [vis-lang-interface.runtime :as runtime]))

(defn fail [message] (throw (ex-info message {})))

(defn- package-file [name]
  (let [url (io/resource name)]
    (when-not (and url (= "file" (.getProtocol url)))
      (fail (str "The vis-music package is missing " name ". Reinstall the extension.")))
    (str (io/file url))))

(defn process! [argv opts]
  (let [{:keys [out err exit-code is-ok]} (process/run argv opts)]
    (when-not is-ok
      (fail (str "Cannot run " (first argv) ": "
                 (or (not-empty (str/trim (str err)))
                     (not-empty (str/trim (str out)))
                     (str "exit " exit-code)))))
    out))

(defn- state-grant [] [(vis/state-dir)])

(defn file! [op args]
  (let [text (process! ["node" (package-file "vis_music/host.mjs")]
                       {:stdin (json/generate-string (assoc args :op op))
                        :read-write (state-grant)
                        :timeout-s (if (= "webaudio" op) 400 120)})
        result (try (json/parse-string text)
                    (catch Exception _ (fail "Node.js 22 or newer and Vis process stdin support are required.")))]
    (if-let [error (get result "error")]
      (throw (ex-info error {:code (get result "code")}))
      (get result "value"))))

(defn- command [cache]
  (let [webaudio (if-let [override (not-empty (vis/getenv "VIS_MUSIC_WEBAUDIO"))]
                   (str (project/absolute-path override))
                   (file! "webaudio" {:path cache}))]
    (cond-> ["node" (package-file "vis_music/engine/engine.mjs")
             "--webaudio" webaudio "--cache" (str (io/file cache "sounds"))]
      (not-empty (vis/getenv "VIS_MUSIC_OFFLINE")) (conj "--offline"))))

(defonce ^:private live (atom nil))
(defonce ^:private owner (Object.))

(defn- start! []
  (or @live
      (let [state (vis/state-dir)
            cache (str (project/absolute-path
                         (or (not-empty (vis/getenv "VIS_MUSIC_CACHE"))
                             (when-let [base (not-empty (vis/getenv "XDG_CACHE_HOME"))]
                               (str (io/file base "vis-music")))
                             state)))
            env (into {} (keep (fn [key] (when-let [v (vis/getenv key)] [key v])))
                      ["VIS_MUSIC_DEBUG" "VIS_MUSIC_NO_AUDIO"])]
        (reset! live (runtime/start (command cache)
                                   {:name "vis-music" :env env :idle-s 0 :read-write [state]
                                    :cwd (str (project/absolute-path "."))})))))

(defn shutdown! []
  (locking owner
    (when-let [handle (first (reset-vals! live nil))]
      (runtime/stop handle))))

(defn request! [op seconds fields]
  (locking owner
    (when (and @live (not (runtime/running? @live))) (shutdown!))
    (let [handle (start!)
          id (str (random-uuid))
          answer (try (runtime/request handle (assoc fields :id id :op op) seconds {:wants id})
                      (catch Exception e
                        (try (shutdown!) (catch Exception _ nil))
                        (throw e)))]
      (if (get answer "ok")
        answer
        (fail (or (get answer "error") "The music engine failed."))))))
