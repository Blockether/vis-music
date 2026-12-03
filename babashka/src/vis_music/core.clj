(ns vis-music.core
  (:require [clojure.java.io :as io]
            [clojure.string :as str]
            [vis.extension :as vis]
            [vis-lang-interface.project :as project]
            [vis-music.engine :as engine]))

(def ^:private track-suffixes #{".strudel" ".str" ".js" ".mjs" ".txt"})
(def ^:private formats [".wav" ".mp3" ".flac" ".ogg" ".opus" ".m4a" ".aac"])
(defonce ^:private playing (atom ""))

(defn- path [name] (.toFile ^java.nio.file.Path (project/absolute-path name)))

(defn- suffix [^java.io.File file]
  (let [name (.getName file) n (.lastIndexOf name ".")]
    (if (< 0 n (dec (count name))) (subs name n) "")))

(defn- stem [^java.io.File file]
  (let [name (.getName file)] (subs name 0 (- (count name) (count (suffix file))))))

(defn- source [track]
  (when (str/blank? track) (engine/fail "give a track: a file path or Strudel code"))
  (if (and (not (str/includes? track "\n")) (< (count track) 1024))
    (let [file (path track)
          code (engine/file! "read" {:path (str file)})]
      (cond (some? code) [code (str file)]
            (and (track-suffixes (str/lower-case (suffix file))) (not (str/includes? track " ")))
            (engine/fail (str "no track file " file))
            :else [track "code"]))
    [track "code"]))

(defn- layer [row]
  {:name (get row "name") :is-muted (boolean (get row "muted"))
   :is-solo (boolean (get row "solo")) :is-playing (boolean (get row "playing"))})

(defn- playback [answer where]
  {:is-playing (boolean (get answer "playing")) :cycle (get answer "cycle")
   :cps (get answer "cps") :layers (mapv layer (get answer "layers"))
   :events-sent (long (get answer "events_sent" 0)) :output (str (get answer "output"))
   :warnings (vec (get answer "warnings")) :source where :is-changed (boolean (get answer "changed"))})

(defn check [track]
  (let [[code where] (source track)
        result (engine/request! "check" 120 {:code code})]
    {:source where :cps (get result "cps")
     :layers (mapv #(assoc (layer %) :is-playing false) (get result "layers"))
     :events-in-4-cycles (long (get result "events_in_4_cycles" 0))
     :warnings (vec (get result "warnings")) :is-saved false}))

(defn save [name code {:keys [overwrite] :or {overwrite true}}]
  (let [file (path name)
        target (str file (when (= "" (suffix file)) ".strudel"))
        exists #(engine/fail (str target " exists. Set :overwrite to true to replace it."))]
    (when (and (not overwrite) (engine/file! "exists" {:path target})) (exists))
    (let [info (check code)]
      (try (engine/file! "write" {:path target :overwrite overwrite
                                  :code (if (str/ends-with? code "\n") code (str code "\n"))})
           (catch Exception e
             (if (= "EEXIST" (:code (ex-data e))) (exists) (throw e))))
      (assoc info :source target :is-saved true))))

(defn play [track {:keys [layers cps] :or {cps 0}}]
  (let [[code where] (source track)
        result (engine/request! "play" 300 {:code code :layers (project/string-list layers) :cps cps})]
    (reset! playing where)
    (playback result where)))

(defn stop [{:keys [shutdown]}]
  (let [result (engine/request! "stop" 120 {})]
    (reset! playing "")
    (when shutdown (engine/shutdown!))
    (playback result "")))

(defn status []
  (let [result (engine/request! "status" 120 {})]
    (playback result (if (get result "playing") @playing ""))))

(defn events [track {:keys [layers begin end limit] :or {begin 0 end 1 limit 200}}]
  (let [[code] (source track)
        result (engine/request! "events" 120 {:code code :layers (project/string-list layers)
                                               :begin begin :end end :limit (long limit)})]
    {:cps (get result "cps") :layers (vec (get result "layers")) :total (long (get result "total" 0))
     :events (mapv (fn [row] (-> (select-keys row ["layer" "cycle" "time" "duration" "value"])
                               (update "value" #(or % {}))))
                   (get result "events"))
     :warnings (vec (get result "warnings"))}))

(defn- remove! [path]
  (try (engine/file! "remove" {:path path}) (catch Exception _ nil)))

(defn- encode! [wav ^java.io.File out bitrate]
  (let [dir (engine/file! "encode-dir" {:path (str out)})
        ext (str/lower-case (suffix out))
        partial (str (io/file dir (str (stem out) ext)))]
    (try
      (if (= ".wav" ext)
        (engine/file! "copy" {:from wav :path partial})
        (engine/process! ["ffmpeg" "-hide_banner" "-loglevel" "error" "-y"
                          "-i" wav "-b:a" (str (long bitrate) "k") partial] {:timeout-secs 600}))
      (engine/file! "replace" {:from partial :path (str out)})
      (finally (remove! dir)))))

(defn- attachment [out]
  (try (let [result (vis/attach-file! (str out) {:audience "user"})]
         (str (or (get result "id") (:id result))))
       (catch Exception _ "")))

(defn- rounded [digit value]
  ;; Python round uses ties-to-even on the exact binary value of its float.
  (.doubleValue (.setScale (java.math.BigDecimal. (double (or value 0))) (int digit)
                          java.math.RoundingMode/HALF_EVEN)))

(defn- audio-file [file ^java.io.File out bitrate]
  (let [wav (get file "path")
        layer (get file "layer")
        target (if (nil? layer) out
                   (let [[_ safe] (str/split (stem (io/file wav)) #"\." 2)]
                     (io/file (.getParentFile out) (str (stem out) "." safe (suffix out)))))
        size (encode! wav target bitrate)]
    {:path (str target) :layer layer :seconds (rounded 3 (get file "seconds"))
     :events (long (get file "events" 0)) :peak (rounded 4 (get file "peak"))
     :rms (rounded 4 (get file "rms")) :size-bytes size :attachment-id (attachment target)}))

(defn export [track out {:keys [layers cycles seconds tail stems bitrate]
                         :or {cycles 0 seconds 0 tail 2 stems false bitrate 192}}]
  (let [[code where] (source track)
        target (path out)
        ext (suffix target)]
    (when-not (some #{(str/lower-case ext)} formats)
      (engine/fail (str "cannot write " (or (not-empty ext) "a file without a suffix")
                        ": use one of " (str/join ", " formats))))
    (let [work (engine/file! "render-dir" {:path (vis/state-dir)})]
      (try
        (let [result (engine/request! "render" 1800 {:code code :out (str (io/file work "track.wav"))
                                                       :layers (project/string-list layers) :cycles cycles
                                                       :seconds seconds :tail tail :stems stems})]
          {:source where :cps (get result "cps") :cycles (get result "cycles")
           :files (mapv #(audio-file % target bitrate) (get result "files"))
           :warnings (vec (get result "warnings"))})
        (finally (remove! work))))))

(defn sounds [{:keys [filter refresh limit] :or {filter "" refresh false limit 300}}]
  (let [result (engine/request! "sounds" 300 {:filter filter :refresh refresh :limit (long limit)})]
    {:total (long (get result "total" 0))
     :sounds (mapv #(str (get % "name") ":" (if (get % "pitched") "pitched" (or (get % "files") "None")))
                   (get result "sounds"))
     :banks (vec (get result "banks")) :synths (vec (get result "synths"))
     :errors (mapv str (get result "errors"))}))
