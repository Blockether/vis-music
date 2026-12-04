;; Generate vis-extension.json from a Vis checkout:
;; clojure -X com.blockether.vis.internal.extension.implementation/print-manifest!
;; Add :directory with the package path as an EDN string, and write stdout to vis-extension.json.

(ns vis-music.extension
  (:require [vis-music.core :as core]))

(defn- check
  "Compile a track and list its layers, tempo and unknown sounds.

Raises MusicError with the compiler's message when the code is wrong."
  [track]
  (core/check track))

(defn- save
  "Check a track, then write it to a file. A track that does not compile
is not written: MusicError says why."
  [path code opts]
  (core/save path code opts))

(defn- play
  "Play a track live on the speakers, and return at once.

The sound goes on until the stop tool. A second play replaces the
playing track on the next beat without a gap, so call it again after each
change, or with other `layers` to hear one part alone. Visual methods
draw nothing; `.midi()`, OSC and the microphone do not play."
  [track opts]
  (core/play track opts))

(defn- stop
  "Stop the sound."
  [opts]
  (core/stop opts))

(defn- status
  "What plays now: the layers, the cycle and the warnings."
  []
  (core/status))

(defn- events
  "The notes that a track plays from cycle `begin` to `end`, to read a
pattern without listening."
  [track opts]
  (core/events track opts))

(defn- export
  "Render a track offline, faster than real time, to an audio file.

Samples download once into the cache. The Python implementation can use lameenc for MP3. All other compressed formats need FFmpeg. The Babashka implementation needs FFmpeg for all compressed formats."
  [track out opts]
  (core/export track out opts))

(defn- sounds
  "Sounds a track can name with `s`, as `name:files`, and the drum
machine banks for `.bank(...)`.

superdough, the engine of strudel.cc, plays every synth, effect,
soundfont (`gm_*`) and ZZFX sound."
  [opts]
  (core/sounds opts))

{:vis/extension
 {:name "vis-music"
  :version "0.3.0"
  :description "Compose music as Strudel code, play it live layer by layer, and export WAV, MP3 or stems."
  :category :tools
  :alias :music
  :prompts {:python "music surface active — a track is Strudel code; each tool takes a track file path or the code:
  music.check(track) -> TrackInfo
  music.save(path, code, *, overwrite=True) -> TrackInfo
  music.play(track, *, layers=(), cps=0) -> Playback
  music.stop(*, shutdown=False) -> Playback
  music.status() -> Playback
  music.events(track, *, layers=(), begin=0, end=1, limit=200) -> Events
  music.export(track, out, *, layers=(), cycles=0, seconds=0, tail=2, stems=False, bitrate=192) -> Export
  music.sounds(filter='', *, refresh=False, limit=300) -> SoundList
Write a track as named layers, one pattern each: `setcpm(120/4)`, `drums: s(\"bd*4, hh*8\").bank(\"RolandTR909\")`, `bass: note(\"c2 eb2 g1\").s(\"sawtooth\")`. A label that starts or ends with `_` is muted; one that starts with `S` plays solo.
Run `music.check` after each change; it names unknown sounds. `music.play` returns at once: play again to change the sound, and `music.stop()` ends it.
`music.export` writes wav, mp3, flac, ogg, opus or m4a. `music.sounds(\"piano|bd\")` finds sample names and banks."
            :babashka "A track is Strudel code. Tools with a track argument accept a file path or the code. Give options in one map:
  (music/check track) returns TrackInfo.
  (music/save path code {:overwrite true}) returns TrackInfo.
  (music/play track {:layers [] :cps 0}) returns Playback.
  (music/stop {:shutdown false}) returns Playback.
  (music/status) returns Playback.
  (music/events track {:layers [] :begin 0 :end 1 :limit 200}) returns Events.
  (music/export track out {:layers [] :cycles 0 :seconds 0 :tail 2 :stems false :bitrate 192}) returns Export.
  (music/sounds {:filter \"\" :refresh false :limit 300}) returns SoundList.
Write a track as named layers, one pattern each: `setcpm(120/4)`, `drums: s(\"bd*4, hh*8\").bank(\"RolandTR909\")`, `bass: note(\"c2 eb2 g1\").s(\"sawtooth\")`. A label that starts or ends with `_` is muted; one that starts with `S` plays solo.
Run `(music/check track)` after each change. The result lists unknown sounds. `(music/play track)` returns at once. Call it again to change the sound. `(music/stop)` stops it.
`(music/export track out)` writes WAV, MP3, FLAC, Ogg, Opus, M4A, or AAC. `(music/sounds {:filter \"piano|bd\"})` finds sample names and banks."}
  :settings []
  :env ["VIS_MUSIC_CACHE"
        "VIS_MUSIC_WEBAUDIO"
        "VIS_MUSIC_OFFLINE"
        "VIS_MUSIC_NO_AUDIO"
        "VIS_MUSIC_DEBUG"
        "XDG_CACHE_HOME"]
  :skills []
  :implementations {:python {:entry "extension.py"}}
  :tools [{:id :check
           :fn #'check
           :tag :observation
           :parameters [{:name :track
                         :type :string
                         :required true
                         :doc "Track file path, or the Strudel code itself."}]
           :result {:type "object"
                    :description "What a track contains, after it compiled."
                    :properties {:source {:type "string"
                                          :description "Track file, or `code` for code given inline."}
                                 :cps {:type "number"
                                       :description "Cycles per second."}
                                 :layers {:type "array"
                                          :items {:type "object"
                                                  :description "One named part of a track, such as `drums:` or `$:`."
                                                  :properties {:name {:type "string"
                                                                      :description "Label of the layer; `$0`, `$1` for unnamed `$:` blocks."}
                                                               :is_muted {:type "boolean"
                                                                          :description "The label starts or ends with `_`."}
                                                               :is_solo {:type "boolean"
                                                                         :description "The label starts with `S`."}
                                                               :is_playing {:type "boolean"
                                                                            :description "The engine plays this layer now."}}
                                                  :required ["name"
                                                             "is_muted"
                                                             "is_solo"
                                                             "is_playing"]
                                                  :additionalProperties false}
                                          :description "Layers in the order of the code."}
                                 :events_in_4_cycles {:type "integer"
                                                      :description "Notes that the first four cycles play."}
                                 :warnings {:type "array"
                                            :items {:type "string"}
                                            :description "Sounds that are unknown or cannot play."}
                                 :is_saved {:type "boolean"
                                            :description "The call wrote the track file."}}
                    :required ["source"
                               "cps"
                               "layers"
                               "events_in_4_cycles"
                               "warnings"
                               "is_saved"]
                    :additionalProperties false}}
          {:id :save
           :fn #'save
           :tag :mutation
           :parameters [{:name :path
                         :type :string
                         :required true
                         :doc "Track file to write. A path without a suffix gets `.strudel`."}
                        {:name :code
                         :type :string
                         :required true
                         :doc "Strudel code of the track."}
                        {:name :overwrite
                         :type :boolean
                         :required false
                         :doc "Replace a file that exists."
                         :default true}]
           :result {:type "object"
                    :description "What a track contains, after it compiled."
                    :properties {:source {:type "string"
                                          :description "Track file, or `code` for code given inline."}
                                 :cps {:type "number"
                                       :description "Cycles per second."}
                                 :layers {:type "array"
                                          :items {:type "object"
                                                  :description "One named part of a track, such as `drums:` or `$:`."
                                                  :properties {:name {:type "string"
                                                                      :description "Label of the layer; `$0`, `$1` for unnamed `$:` blocks."}
                                                               :is_muted {:type "boolean"
                                                                          :description "The label starts or ends with `_`."}
                                                               :is_solo {:type "boolean"
                                                                         :description "The label starts with `S`."}
                                                               :is_playing {:type "boolean"
                                                                            :description "The engine plays this layer now."}}
                                                  :required ["name"
                                                             "is_muted"
                                                             "is_solo"
                                                             "is_playing"]
                                                  :additionalProperties false}
                                          :description "Layers in the order of the code."}
                                 :events_in_4_cycles {:type "integer"
                                                      :description "Notes that the first four cycles play."}
                                 :warnings {:type "array"
                                            :items {:type "string"}
                                            :description "Sounds that are unknown or cannot play."}
                                 :is_saved {:type "boolean"
                                            :description "The call wrote the track file."}}
                    :required ["source"
                               "cps"
                               "layers"
                               "events_in_4_cycles"
                               "warnings"
                               "is_saved"]
                    :additionalProperties false}}
          {:id :play
           :fn #'play
           :tag :mutation
           :parameters [{:name :track
                         :type :string
                         :required true
                         :doc "Track file path, or the Strudel code itself."}
                        {:name :layers
                         :type [:array :string :null]
                         :required false
                         :doc "Layers to use, by label. An empty list uses the layers Strudel plays."
                         :default []}
                        {:name :cps
                         :type :number
                         :required false
                         :doc "Tempo in cycles per second; 0 keeps the track's own."
                         :default 0}]
           :result {:type "object"
                    :description "What the engine plays."
                    :properties {:is_playing {:type "boolean"}
                                 :cycle {:type ["number" "null"]
                                         :description "Current cycle, or None when silent."}
                                 :cps {:type ["number" "null"]
                                       :description "Cycles per second of the playing track."}
                                 :layers {:type "array"
                                          :items {:type "object"
                                                  :description "One named part of a track, such as `drums:` or `$:`."
                                                  :properties {:name {:type "string"
                                                                      :description "Label of the layer; `$0`, `$1` for unnamed `$:` blocks."}
                                                               :is_muted {:type "boolean"
                                                                          :description "The label starts or ends with `_`."}
                                                               :is_solo {:type "boolean"
                                                                         :description "The label starts with `S`."}
                                                               :is_playing {:type "boolean"
                                                                            :description "The engine plays this layer now."}}
                                                  :required ["name"
                                                             "is_muted"
                                                             "is_solo"
                                                             "is_playing"]
                                                  :additionalProperties false}}
                                 :events_sent {:type "integer"
                                               :description "Notes sent to the synthesizer since play."}
                                 :output {:type "string"
                                          :description "Audio backend that plays, such as Core Audio; empty when silent."}
                                 :warnings {:type "array" :items {:type "string"}}
                                 :source {:type "string"
                                          :description "Track file or `code`; empty when unknown."}
                                 :is_changed {:type "boolean"
                                              :description "The call replaced a playing track without a gap."}}
                    :required ["is_playing"
                               "cycle"
                               "cps"
                               "layers"
                               "events_sent"
                               "output"
                               "warnings"
                               "source"
                               "is_changed"]
                    :additionalProperties false}}
          {:id :stop
           :fn #'stop
           :tag :mutation
           :parameters [{:name :shutdown
                         :type :boolean
                         :required false
                         :doc "Also end the engine process; the next call starts it again."
                         :default false}]
           :result {:type "object"
                    :description "What the engine plays."
                    :properties {:is_playing {:type "boolean"}
                                 :cycle {:type ["number" "null"]
                                         :description "Current cycle, or None when silent."}
                                 :cps {:type ["number" "null"]
                                       :description "Cycles per second of the playing track."}
                                 :layers {:type "array"
                                          :items {:type "object"
                                                  :description "One named part of a track, such as `drums:` or `$:`."
                                                  :properties {:name {:type "string"
                                                                      :description "Label of the layer; `$0`, `$1` for unnamed `$:` blocks."}
                                                               :is_muted {:type "boolean"
                                                                          :description "The label starts or ends with `_`."}
                                                               :is_solo {:type "boolean"
                                                                         :description "The label starts with `S`."}
                                                               :is_playing {:type "boolean"
                                                                            :description "The engine plays this layer now."}}
                                                  :required ["name"
                                                             "is_muted"
                                                             "is_solo"
                                                             "is_playing"]
                                                  :additionalProperties false}}
                                 :events_sent {:type "integer"
                                               :description "Notes sent to the synthesizer since play."}
                                 :output {:type "string"
                                          :description "Audio backend that plays, such as Core Audio; empty when silent."}
                                 :warnings {:type "array" :items {:type "string"}}
                                 :source {:type "string"
                                          :description "Track file or `code`; empty when unknown."}
                                 :is_changed {:type "boolean"
                                              :description "The call replaced a playing track without a gap."}}
                    :required ["is_playing"
                               "cycle"
                               "cps"
                               "layers"
                               "events_sent"
                               "output"
                               "warnings"
                               "source"
                               "is_changed"]
                    :additionalProperties false}}
          {:id :status
           :fn #'status
           :tag :observation
           :parameters []
           :result {:type "object"
                    :description "What the engine plays."
                    :properties {:is_playing {:type "boolean"}
                                 :cycle {:type ["number" "null"]
                                         :description "Current cycle, or None when silent."}
                                 :cps {:type ["number" "null"]
                                       :description "Cycles per second of the playing track."}
                                 :layers {:type "array"
                                          :items {:type "object"
                                                  :description "One named part of a track, such as `drums:` or `$:`."
                                                  :properties {:name {:type "string"
                                                                      :description "Label of the layer; `$0`, `$1` for unnamed `$:` blocks."}
                                                               :is_muted {:type "boolean"
                                                                          :description "The label starts or ends with `_`."}
                                                               :is_solo {:type "boolean"
                                                                         :description "The label starts with `S`."}
                                                               :is_playing {:type "boolean"
                                                                            :description "The engine plays this layer now."}}
                                                  :required ["name"
                                                             "is_muted"
                                                             "is_solo"
                                                             "is_playing"]
                                                  :additionalProperties false}}
                                 :events_sent {:type "integer"
                                               :description "Notes sent to the synthesizer since play."}
                                 :output {:type "string"
                                          :description "Audio backend that plays, such as Core Audio; empty when silent."}
                                 :warnings {:type "array" :items {:type "string"}}
                                 :source {:type "string"
                                          :description "Track file or `code`; empty when unknown."}
                                 :is_changed {:type "boolean"
                                              :description "The call replaced a playing track without a gap."}}
                    :required ["is_playing"
                               "cycle"
                               "cps"
                               "layers"
                               "events_sent"
                               "output"
                               "warnings"
                               "source"
                               "is_changed"]
                    :additionalProperties false}}
          {:id :events
           :fn #'events
           :tag :observation
           :parameters [{:name :track
                         :type :string
                         :required true
                         :doc "Track file path, or the Strudel code itself."}
                        {:name :layers
                         :type [:array :string :null]
                         :required false
                         :doc "Layers to use, by label. An empty list uses the layers Strudel plays."
                         :default []}
                        {:name :begin
                         :type :number
                         :required false
                         :doc "First cycle."
                         :default 0}
                        {:name :end
                         :type :number
                         :required false
                         :doc "Cycle after the last one."
                         :default 1}
                        {:name :limit
                         :type :integer
                         :required false
                         :doc "Most notes to return."
                         :default 200}]
           :result {:type "object"
                    :description "The notes of a time span of a track."
                    :properties {:cps {:type "number"}
                                 :layers {:type "array" :items {:type "string"}}
                                 :total {:type "integer"
                                         :description "Notes in the span; `events` holds at most `limit`."}
                                 :events {:type "array"
                                          :items {:type "object"
                                                  :description "One note of a track."
                                                  :properties {:layer {:type ["string"
                                                                              "null"]}
                                                               :cycle {:type "number"}
                                                               :time {:type "number"
                                                                      :description "Seconds from the start."}
                                                               :duration {:type "number"
                                                                          :description "Seconds the note sounds."}
                                                               :value {:type "object"
                                                                       :description "Controls of the note, such as s, note, gain."}}
                                                  :required ["layer"
                                                             "cycle"
                                                             "time"
                                                             "duration"
                                                             "value"]
                                                  :additionalProperties false}}
                                 :warnings {:type "array" :items {:type "string"}}}
                    :required ["cps" "layers" "total" "events" "warnings"]
                    :additionalProperties false}}
          {:id :export
           :fn #'export
           :tag :mutation
           :parameters [{:name :track
                         :type :string
                         :required true
                         :doc "Track file path, or the Strudel code itself."}
                        {:name :out
                         :type :string
                         :required true
                         :doc "Audio file to write: .wav, .mp3, .flac, .ogg, .opus, .m4a, .aac."}
                        {:name :layers
                         :type [:array :string :null]
                         :required false
                         :doc "Layers to use, by label. An empty list uses the layers Strudel plays."
                         :default []}
                        {:name :cycles
                         :type :number
                         :required false
                         :doc "Cycles to render; 0 uses seconds, else 8 cycles."
                         :default 0}
                        {:name :seconds
                         :type :number
                         :required false
                         :doc "Seconds to render, when cycles is 0."
                         :default 0}
                        {:name :tail
                         :type :number
                         :required false
                         :doc "Seconds after the last cycle, for releases and reverb."
                         :default 2}
                        {:name :stems
                         :type :boolean
                         :required false
                         :doc "Write one file for each layer, named `<out>.<layer>.<ext>`."
                         :default false}
                        {:name :bitrate
                         :type :integer
                         :required false
                         :doc "Kilobits per second for MP3, Ogg, Opus and AAC."
                         :default 192}]
           :result {:type "object"
                    :description "The audio files of one export."
                    :properties {:source {:type "string"}
                                 :cps {:type "number"}
                                 :cycles {:type "number"}
                                 :files {:type "array"
                                         :items {:type "object"
                                                 :description "One written audio file."
                                                 :properties {:path {:type "string"}
                                                              :layer {:type ["string"
                                                                             "null"]
                                                                      :description "The stem's layer, or None for the mix."}
                                                              :seconds {:type "number"}
                                                              :events {:type "integer"
                                                                       :description "Notes rendered."}
                                                              :peak {:type "number"
                                                                     :description "Highest sample, 0 to 1; near 1 can clip."}
                                                              :rms {:type "number"
                                                                    :description "Average loudness, 0 to 1."}
                                                              :size_bytes {:type "integer"}
                                                              :attachment_id {:type "string"
                                                                              :description "Vis attachment that plays the file; empty outside Vis."}}
                                                 :required ["path"
                                                            "layer"
                                                            "seconds"
                                                            "events"
                                                            "peak"
                                                            "rms"
                                                            "size_bytes"
                                                            "attachment_id"]
                                                 :additionalProperties false}}
                                 :warnings {:type "array" :items {:type "string"}}}
                    :required ["source" "cps" "cycles" "files" "warnings"]
                    :additionalProperties false}}
          {:id :sounds
           :fn #'sounds
           :tag :observation
           :parameters [{:name :filter
                         :type :string
                         :required false
                         :doc "Regular expression on the sound name, such as `bd|sd` or `piano`."
                         :default ""}
                        {:name :refresh
                         :type :boolean
                         :required false
                         :doc "Download the sample maps again."
                         :default false}
                        {:name :limit
                         :type :integer
                         :required false
                         :doc "Most names to return."
                         :default 300}]
           :result {:type "object"
                    :description "Sounds that tracks can name with `s`."
                    :properties {:total {:type "integer"}
                                 :sounds {:type "array" :items {:type "string"}}
                                 :banks {:type "array" :items {:type "string"}}
                                 :synths {:type "array"
                                          :items {:type "string"}
                                          :description "Built-in oscillators, which need no samples."}
                                 :errors {:type "array" :items {:type "string"}}}
                    :required ["total" "sounds" "banks" "synths" "errors"]
                    :additionalProperties false}}]}}
