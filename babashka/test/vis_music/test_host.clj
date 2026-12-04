(ns vis-music.test-host
  "A local SDK substitute for tests only. Never put this path on the installed classpath."
  (:require [babashka.fs :as fs]
            [babashka.process :as proc]
            [cheshire.core :as json]
            [clojure.java.io :as io]
            [clojure.string :as str]
            [vis.extension :as vis]
            [vis-music.engine :as engine]))

(defn- snapshot [id {:keys [job]}]
  (if (realized? job)
    (let [{:keys [exit out]} @job]
      {"id" id "status" "exited" "exit" exit "out" out})
    {"id" id "status" "running" "exit" nil "out" ""}))

(defn- shell-host [runs]
  (fn [op arg]
    (case op
      :shell (let [[command {:keys [cwd env shell-id]}] arg
                   p (proc/process ["/bin/sh" "-c" command] {:dir cwd :extra-env env
                                                                 :in "" :out :string :err :string})
                   id (or shell-id (str (random-uuid)))
                   row {:process (:proc p) :job (future @p)}]
               (swap! runs assoc id row)
               (snapshot id row))
      :shell-wait (let [[id seconds] arg
                        row (get @runs id)]
                    (when row
                      (deref (:job row) (long (* 1000.0 (double seconds))) nil)
                      (snapshot id row)))
      :shell-attach (when-let [row (get @runs arg)] (snapshot arg row))
      :shell-cancel (when-let [row (get @runs arg)]
                      (.destroyForcibly ^Process (:process row))
                      true)
      (throw (ex-info (str "Unknown test service: " op) {})))))

(defn with-host [root f]
  (let [env (merge {"VIS_MUSIC_OFFLINE" "1" "VIS_MUSIC_NO_AUDIO" "1"}
                   (when-let [audio (System/getenv "VIS_MUSIC_WEBAUDIO")] {"VIS_MUSIC_WEBAUDIO" audio}))
        state (str (io/file root "state"))
        scratch (str (io/file root "scratch"))
        runs (atom {})
        shell-service (shell-host runs)]
    (doseq [path [state scratch]] (.mkdirs (io/file path)))
    (binding [vis/*host-call* (fn [op arg]
                               (case op
                                 :state-dir state
                                 :workspace-root root
                                 :temp-dir scratch
                                 :env (get env arg)
                                 :attach {"id" "music-test-audio"}
                                 (shell-service op arg)))]
      (try (f)
           (finally
             (try (engine/shutdown!)
                  (finally
                    (doseq [{:keys [process]} (vals @runs)] (.destroyForcibly ^Process process)))))))))

(defn wire [result]
  (cond (map? result) (into {} (map (fn [[k v]] [(if (keyword? k) (str/replace (name k) "-" "_") k) (wire v)])) result)
        (sequential? result) (mapv wire result)
        :else result))

(defn fixtures []
  (json/parse-string (slurp (io/file "../tests/fixtures/music-parity.json"))))

(defn- with-call [f]
  (let [service vis/*host-call*
        scratch (service :temp-dir nil)
        dir (fs/create-temp-dir {:dir scratch :prefix "call-"})]
    (try
      (binding [vis/*host-call* (fn [op arg] (if (= :temp-dir op) (str dir) (service op arg)))]
        (f))
      (finally (fs/delete-tree dir)))))

(defn- declared-tools []
  (let [contract (json/parse-string (slurp "../vis-extension.json" :encoding "UTF-8") true)
        [entry ns-name] (str/split (get-in contract [:implementations :babashka]) #"#" 2)]
    (load-file (str "../" entry))
    (into {}
          (for [{:keys [namespace methods]} (:groups contract)
                 {:keys [id]} methods
                :let [id (str/replace id "_" "-")
                      handler-var (ns-resolve (symbol ns-name) (symbol (str namespace "--" id)))]]
            [(keyword id) handler-var]))))

(defn replay [{:strs [track calls]}]
  (let [tools (declared-tools)]
    (mapv (fn [{:strs [id args options error]}]
            (let [call (get tools (keyword id))
                  values (mapv #(if (= % "$track") track %) args)
                  args (cond-> values options (conj (update-keys options keyword)))]
              (try (wire (with-call #(apply call args)))
                   (catch Exception e
                     (if (and error (str/includes? (str/lower-case (ex-message e)) error))
                       {"error" error}
                       (throw e))))))
          calls)))
