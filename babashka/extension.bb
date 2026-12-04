(ns vis-music.extension
  (:require [vis-music.core :as core]))

(defn- music--check
  [track]
  (core/check track))

(defn- music--save
  [path code opts]
  (core/save path code opts))

(defn- music--play
  [track opts]
  (core/play track opts))

(defn- music--stop
  [opts]
  (core/stop opts))

(defn- music--status
  []
  (core/status))

(defn- music--events
  [track opts]
  (core/events track opts))

(defn- music--export
  [track out opts]
  (core/export track out opts))

(defn- music--sounds
  [opts]
  (core/sounds opts))
