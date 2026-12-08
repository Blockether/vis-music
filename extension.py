"""Vis entrypoint. The tools themselves live in vis_music."""

import os

from blockether import vis
from blockether.vis.activity import (
    ActivityAudio,
    ActivityMarkdown,
    ActivityPresentation,
    ActivitySection,
    ActivityTable,
    ActivityText,
)
from vis_lang_interface import presentation

from vis_music.engine import cache_dir
from vis_music.results import size_text
from vis_music.tools import MusicTools

MAX_ROWS = 40


def _layer_rows(layers):
    def state(layer):
        marks = [
            m for m, on in (("playing", layer.is_playing), ("solo", layer.is_solo), ("muted", layer.is_muted)) if on
        ]
        return ", ".join(marks) or "-"

    return ActivityTable(("Layer", "State"), tuple((layer.name, state(layer)) for layer in layers))


def _warnings(warnings):
    if not warnings:
        return ()
    shown = "\n".join(f"- {w}" for w in warnings[:MAX_ROWS])
    return (ActivitySection("Warnings", f"{len(warnings)} warning(s)", (ActivityMarkdown(shown),)),)


def _names(layers):
    return ", ".join(layer.name for layer in layers) or "no layers"


def _track(label, info):
    where = os.path.basename(info.source) if info.source != "code" else "inline code"
    summary = f"{where} · {len(info.layers)} layers · {info.cps:.3g} cps · {info.events_in_4_cycles} notes in 4 cycles"
    return ActivityPresentation(
        label, summary, (_layer_rows(info.layers),), _warnings(info.warnings), outcome=_names(info.layers)
    )


def _playback(label, playback):
    if not playback.is_playing:
        return ActivityPresentation(label, "silent", outcome="silent")
    playing = [layer for layer in playback.layers if layer.is_playing]
    summary = f"playing {_names(playing)} · {playback.cps:.3g} cps · cycle {playback.cycle:.1f}"
    if playback.is_changed:
        summary += " · replaced without a gap"
    return ActivityPresentation(
        label,
        summary,
        (_layer_rows(playback.layers),),
        _warnings(playback.warnings),
        outcome=f"playing {_names(playing)}",
    )


def _events(label, result):
    rows = tuple(
        (e.layer or "", f"{e.cycle:g}", f"{e.time:.3f}", " ".join(f"{k}={v}" for k, v in e.value.items()))
        for e in result.events[:MAX_ROWS]
    )
    summary = f"{result.total} notes · layers {', '.join(result.layers) or 'none'}"
    return ActivityPresentation(
        label, summary, (ActivityTable(("Layer", "Cycle", "Second", "Value"), rows),), _warnings(result.warnings)
    )


def _export(label, result):
    content = []
    for f in result.files:
        name = os.path.basename(f.path)
        if f.attachment_id:
            content.append(ActivityAudio(f.attachment_id, name))
    content.append(
        ActivityTable(
            ("File", "Layer", "Seconds", "Peak", "RMS", "Size"),
            tuple(
                (
                    os.path.basename(f.path),
                    f.layer or "mix",
                    f"{f.seconds:.1f}",
                    f"{f.peak:.2f}",
                    f"{f.rms:.3f}",
                    size_text(f.size_bytes),
                )
                for f in result.files
            ),
            tuple(f.path for f in result.files),
        )
    )
    first = result.files[0]
    summary = f"{len(result.files)} file(s) · {first.seconds:.1f} s · {result.cycles:g} cycles"
    if any(f.peak >= 0.99 for f in result.files):
        summary += " · peak at 1.0: lower the gain"
    return ActivityPresentation(
        label, summary, tuple(content), _warnings(result.warnings), outcome=os.path.basename(first.path)
    )


def _sounds(label, result):
    text = ", ".join(result.sounds[:200])
    sections = [ActivitySection("Banks", f"{len(result.banks)} banks", (ActivityText(", ".join(result.banks)),))]
    return ActivityPresentation(
        label,
        f"{result.total} sounds · {len(result.synths)} synths · {len(result.banks)} banks",
        (ActivityText(text or "no match"),),
        tuple(sections) + _warnings(result.errors),
    )


extension = vis.Extension()


def _bind(method, label, build, *, code=False):
    extension.method(
        method,
        activity=presentation.activity(
            label,
            lambda result: build(label, result),
            describe=presentation.code_argument("javascript") if code else None,
        ),
    )


_bind(MusicTools.check, "Check track", _track, code=True)
_bind(MusicTools.save, "Save track", _track)
_bind(MusicTools.play, "Play track", _playback, code=True)
_bind(MusicTools.stop, "Stop music", _playback)
_bind(MusicTools.status, "Music status", _playback)
_bind(MusicTools.events, "Track notes", _events, code=True)
_bind(MusicTools.export, "Export track", _export)
_bind(MusicTools.sounds, "List sounds", _sounds)

_cache = cache_dir()
_cache.mkdir(parents=True, exist_ok=True)
extension.grant(_cache, "read_write", reason="Keep downloaded samples and renders.")

extension.expose(MusicTools(workspace_root=vis.context.workspace_root, attach=vis.Attachment.publish), name="music")
