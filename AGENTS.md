# vis-music guidance

- `extension.py` is the Vis entrypoint. The tools are in `src/vis_music/tools.py`.
- `src/vis_music/engine/engine.mjs` is generated. Change `js/`, then run
  `python scripts/build.py` (npm needs `env -u NODE_OPTIONS`). Commit the bundle
  with its source.
- Do not import `superdough/superdoughoutput.mjs` in `js/`: a second module copy
  makes "connect nodes from different contexts" errors.
- Do not put "strudel" or "tidal" in a package or project name; the Strudel
  authors ask for this.
- A release is the tag `vVERSION`. Change `version` in `pyproject.toml` and
  `vis-extension.json` together. Vis installs only `requirements.lock` and the
  wheels in `wheelhouse/`. Change them when the vis-lang-interface pin changes. The Vis Extension Center accepts at most
  two `keywords`.
- Tests: `uv run pytest`. They are offline. On a machine without an audio
  device, set `VIS_MUSIC_NO_AUDIO=1`: the play test then checks the error.
- Tracks are Strudel code. Keep Strudel behavior: labels, `_` mute, `S` solo,
  `setcps`/`setcpm`.
- `VIS_MUSIC_DEBUG=1` makes the engine print the stack of a failed request to its log.
