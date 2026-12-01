# Vis music examples

Ten tracks in `examples/`. Play one with `await music.play("examples/house.strudel")`.

| Track | Style | Layers |
| --- | --- | --- |
| `acid.strudel` | Acid techno, 128 BPM | TR-909 drums, sawtooth bass under a moving filter, square stabs |
| `house.strudel` | Classic house, 124 BPM | TR-909 drums, organ chords, sawtooth bass |
| `lofi.strudel` | Lo-fi hip hop, 78 BPM | TR-808 drums, piano chords, triangle bass, vibraphone |
| `jazz.strudel` | Jazz waltz | rim and hi-hat, walking bass, piano comping, saxophone |
| `ambient.strudel` | Ambient, 60 BPM | sine pads, kalimba arpeggio, triangle shimmer |
| `chiptune.strudel` | 8-bit, 150 BPM | square lead, pulse bass, noise hats, triangle kick |
| `techno.strudel` | Minimal techno, 130 BPM | Euclidean 909 rhythms, `jux(rev)` hats, FM bells with delay, sine sub |
| `breakbeat.strudel` | Breakbeat, 170 BPM | amen break slices from Dirt-Samples, detuned reese bass, pads |
| `synthwave.strudel` | Synthwave, 100 BPM | LinnDrum, octave bass, gated chords with chorus, lead with `off` echoes |
| `song.strudel` | A song in sections, 122 BPM | `arrange()` of intro, verse, drop and outro over 16 bars |

A track is a file path or the code itself. Layers are Strudel labels: `drums:`
or `$:`. A label that starts or ends with `_` is muted; one that starts with `S`
plays solo.

Each track is Strudel code. `await music.check("examples/<name>.strudel")` lists its layers, tempo and unknown sounds before you play it.
