(ns vis-music.extension
  (:require [vis-music.core :as core]))

(defn- check
  [track]
  (core/check track))

(defn- save
  [path code opts]
  (core/save path code opts))

(defn- play
  [track opts]
  (core/play track opts))

(defn- stop
  [opts]
  (core/stop opts))

(defn- status
  []
  (core/status))

(defn- events
  [track opts]
  (core/events track opts))

(defn- export
  [track out opts]
  (core/export track out opts))

(defn- sounds
  [opts]
  (core/sounds opts))
