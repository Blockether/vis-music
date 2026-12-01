# Limitations

## Sound engine

- superdough, the Web Audio engine of strudel.cc, plays the sound on
  [node-web-audio-api](https://github.com/ircam-ismm/node-web-audio-api). All its
  synths, effects, samples, soundfonts (`gm_*`), ZZFX and `loopAt`/`fit` play as on
  strudel.cc. A sound or chord that Strudel does not know gives a warning in
  `music.check`.
- A visual method (`pianoroll`, `punchcard`, `scope`), `.midi()`, OSC and microphone
  input produce no sound and no image.
- Sample packs download on first use into `~/.cache/vis-music`, or `$VIS_MUSIC_CACHE`.

## Export

- `music.export` writes WAV, MP3, FLAC, Ogg, Opus, M4A and AAC. FLAC, Ogg, Opus, M4A
  and AAC need `ffmpeg` on PATH; MP3 needs `lameenc` or `ffmpeg`.
- One export renders in a new Node process on an `OfflineAudioContext`, faster than
  real time. Stems render in parallel.

## How it works

- `src/vis_music/engine/engine.mjs` is one Node process (bundled from `js/`). It
  compiles Strudel code, schedules the notes on superdough and loads samples into
  a disk cache (`~/.cache/vis-music`, or `$VIS_MUSIC_CACHE`).
- Live playback uses one `AudioContext` on the default output device. Each export
  renders in a new Node process on an `OfflineAudioContext`; stems render in
  parallel.
- The engine is a kept runtime: the sound goes on across sandbox restarts.
- The engine renders sound. A visual method (`pianoroll`, `punchcard`, `scope`),
  `.midi()`, OSC and microphone input produce no sound and no image.
