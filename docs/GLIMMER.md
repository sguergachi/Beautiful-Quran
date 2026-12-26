# Fresh-ink glimmer

The Nightfall and Royal Green readers give newly formed words a brief
white-gold glimmer. It should feel as though the ink catches light while it is
still wet: a restrained luminous tint inside the glyphs and a soft halo
immediately outside their outline. This is not a spotlight, radial bloom, or
rectangular glow layer.

This document is the canonical behavior and rendering specification for the
glimmer on Android and web. Repeat-chain timing and orange ink are documented
in [REPEAT_HIGHLIGHTING.md](REPEAT_HIGHLIGHTING.md); the shared word-state and
motion policy lives in [INK_ENGINE.md](INK_ENGINE.md).

## Paper ink experiment — Al-Fatihah 1:1–3

Settings → Developer → **Paper ink study** opens a native Android 13+ test
sheet for three verses. The existing Al-Shatri audio queue plays **1 → 2 →
2 → 3**: Media3 repeats the middle item once, then resumes the queue. The
normal reader wash is unchanged; this is an isolated visual experiment.

**Arabic / English** switches the three verses without restarting audio or
changing the dials. Arabic uses Hafs; English uses the bundled Junicode face
and the canonical Saheeh International verse translation, wrapped into centred
lines. Text stays in its normal reading order. **Letter starts and words** progress
right-to-left in Arabic and left-to-right in English, matching each script's
reading order. The continuous wash never skips an earlier word.

**Inside out / Flowing ink** switches the ink spread without restarting
playback or changing the other controls. Both use the swelling-channel spread.
A front moves along the baseline in reading order (right to left in Arabic,
left to right in English) and lays a fine wet line down the core of every
stroke it passes. Each stroke then swells from that line out to both edges,
like ink pooling into a channel, with a crisp liquid boundary rather than a
fading wipe edge. Swell depth is normalized by the local stroke half-width,
so bowls and hairlines fill out in the same time.

- **No climbing.** The front feeds whole stroke heights at once, so upright
  alif and lam strokes never fill bottom-up. Leaning stems are fed from the
  baseline foot they stand on (a vertical-preferring ink path), so a slant
  does not fill diagonally either. Shallow strokes keep their own position.
- **One continuing flow.** A detached letter begins only once the previous
  one is mostly inked; only its finest hairlines may still be swelling.
- **Letter pacing.** Each letter gets an equal time slot, the slots
  `TajweedPacing` already assumes, so holds land on the letter being voiced;
  a Gaussian over the slot map (0.45 letter widths) keeps speed smooth.

Inside out (default) swells over 1.6 letter slots with a fuller profile;
Flowing ink is the cleaner, quicker swell (1 slot). This keeps the earlier
merging-pools look, where ink appears inside a letter and grows outward,
without the rejected versions' faults: separate starts in one stroke, the
geodesic wave's bottom-up lam, and the straight baseline wipe. The moving
meniscus highlight is tempered on steep fronts so a swelling channel keeps
a gentle bulge instead of ridged stripes. The existing Arabic tajweed pacing
maps the front to the word's media clock; English uses its linear clock.

**Lead fade** feathers the edge: the letter ahead of the wet ink fades in
from the faint unread tone toward fresh black (60%) before the liquid
arrives. The default 50% is one letter slot; 100% is two, 0 disables it. An
upcoming word's first letter starts fading in while the previous word's last
letter is voiced (`PaperInkClock.ahead`). The orange repeat skips the fade:
its text is already dry charcoal, and tinting that toward orange turns muddy.

HarfBuzz shaping, with a second measurement run without contextual/ligature
substitutions, still counts the letters in each word to keep the existing
feather duration and word window. The original shaped font always supplies
the printed contour. The arrival field is defined on paper too, so wet spread
beyond the contour shares its column's arrival. All travel is baked into the
maps, adding no shader work or runtime sampling.

This is a geometry-guided approximation of liquid spread, not a fluid solver
or an inferred pen route. There is no pen or animated random noise.

The wash is based on media time, so pausing freezes filling and changing
playback speed scales it with the recitation. Before its turn, a word remains
visible beneath the paper.

Wet ink is optically fuller than dry ink, with a rounded liquid film across
the stroke interior and localized window reflections. Fresh carbon pigment
is a near-black `#060708`; it settles to the page's own scripture ink
(`#1C1B18`) as it dries. Pooling can deepen the wet pigment further, while the
localized reflection still catches light. The wet orange repeat accent
(`#C25F3B`, a warm orange terracotta)
dries to a slightly paler, less saturated terracotta (about `#CA8164`)
while its chain is held, then releases to dry charcoal with the chain. The
surface keeps curving through broad strokes rather than flattening behind a
thick outline. The just-deposited film is a little fuller and more reflective;
it levels behind the advancing front while retaining its dark pigment. The
existing word-level dry-down then settles it to charcoal. A controlled light pass follows
the word's media progress and dry-down; it needs no phone movement or sensor.
Both gloss and the optical expansion settle over the existing
`InkEngine.tuning.glintFadeMs`. Hafs has no variable weight axis. No glow,
pixel noise, or surrounding shadow is added.

First and repeat passes deposit the same liquid layer through the same
arrival field and soft front, including expansion, the rounded meniscus and
reflection. The repeat's stronger retained dry underprint preserves legibility;
it does not replace the liquid fill with an early-saturating color reveal.
English surface depth, height and smoothing are scaled to its 80 px font
raster, matching Arabic's 160 px material units. This keeps the smaller
Junicode strokes from receiving a shallow, over-smoothed film. Printed contours,
letter timing and dial values are unchanged.

**Reflection** adjusts the window reflection's strength from 0–100%, default
50%. **Softness** changes its spread from a focused, antialiased reflection
to a broad soft light, default 0%. Both work during timed playback and Hold
fill without changing the fill amount, pooling, or clock. Surface normals
are smoothed independently of the printed contour; even the focused light
retains a soft edge to avoid pixel-scale sparkle. A rounded moving
meniscus follows the advancing ink front; its normal comes from smooth
arrival-field gradients sampled at a scale-aware radius. The light blends
with the pigment rather than adding unbounded brightness, preserving the
orange repeat at high settings. Fully dry text is unaffected by either dial.

The **Ink pooling** dial changes wet spread and liquid depth live, including
in Hold fill. Its 0–100% range corresponds to 0–3.5 font pixels of optical
expansion; the default is 25% (0.875 pixels), down from the previous fixed
2.6 pixels. Zero keeps a thin wet film with no expansion. Dry ink always
returns to the original font contour, at every dial setting. The dial does
not change timing or restart playback.
The **Font size** dial scales the fitted sample from 50% to 100%, centred on
the same three verse groups, default 91%. It changes only drawing scale,
keeping playback and the pooling setting intact. All dials reset when the study is reopened.

When verse 2 repeats, its entire previously read black base stays visible.
Any first-pass wet ink keeps drying on its original clock beneath the new
orange front, retaining its width and reflection until the front reaches it.
The wash brings in the wet terracotta orange (`#C25F3B`)
together with the fuller wet shape and reflection. Every reached word holds
orange with the chain, softening to the paler dry orange as its individual
wet film dries. Both passes
gain the same stroke weight while wet and return to the regular weight during
the same per-word dry-down. The pooling dial sets the amount on both passes,
scaled to the actual font size with gentle relief for smaller type. The study
uses the same rule as the reader, including its smaller English face.
Only the color is held by the chain; weight and reflection follow wetness. Later words
stay black until their turn. Pausing retains the reached orange prefix while
the sheen settles. Only when playback leaves verse 2 does the complete chain
dissolve together to charcoal over `InkEngine.tuning.repeatFadeOutMs` (900 ms).
The repeat film evaporates softly from thin edges into the fuller stroke
interiors, revealing the complete charcoal underprint. Any remaining wet
spread and reflection recede with that film; there is no loss of recited ink.
The tint envelope is independent of wetness, so earlier words do not become
brown or black while later words repeat. Carbon pooling does not darken orange;
its pigment travels through the same feathered liquid fill as the first pass.
**Again** restarts the three-verse demonstration and rearms its one repeat.
The repeat mode is cleared when the study stops.

**Inspect fill** scrubs a paused, fully wet material preview from 0–100%.
It starts at 100%, showing the completed wet material; lower values expose
the organic front and its wet reflection. Touching it pauses audio, and
**Hold fill** restores that inspected phase. **Dry ink** shows complete dry
text. **Follow voice**, Play or Again returns to timed filling. Controls
keep their fixed slots. Normal and half-speed playback are available.

English uses the reader's existing continuous semantic wash bands when
word glosses are available. Each band is divided into adjacent printed-word
clocks; English follows linear media time without Arabic tajweed pacing.
Without cached word glosses, the sample uses continuous proportional verse
time, an approximation rather than claimed word-level translation timing.
Both languages' clocks stay warm across a toggle, including pause/dry-down
and the one orange middle repeat.

Cached native AGSL shaders draw ten Arabic and 27 English word instances.
Committed 4× contour maps preserve the font; smooth surface maps supply normal XY and film
depth. There is no per-frame shaping, rasterization, or bitmap upload. The
material maps are generated from the font outlines, without stroke inference.
Field R carries the Inside out arrival phase, G the Flowing ink
phase, and B the unchanged contour distance. The manifest supplies letter
duration once at shader creation. The surface map carries normal XY and film depth. The
sweep is solved only in the generator. The shader uses the same cached textures,
with two additional field samples for the moving meniscus:

```bash
# Python environment: numpy, scipy, uharfbuzz, Pillow with RAQM
python3 tools/build_paper_ink_study.py
python3 tools/test_paper_ink_study.py
adb shell am start -n com.beautifulquran/.ui.reader.PaperInkStudyActivity
```

The study verifies the generated maps against the app's canonical text when loading;
it changes no database. `PaperInkClockTest` covers application, handoff, pause/resume, dry-down and
backward reset.
It also checks that a completed, dried word receives the identical wet/dry
cycle when repeated. `tools/test_paper_ink_shader.py` is an optional direct
Skia render gate (requires `skia-python` and `numpy`): it checks equal wet
stroke weight on both passes in both scripts and spread modes, plus narrowing
back to the regular contour while the repeat remains fully orange, and that
the lead fade darkens only about a letter ahead and leaves the repeat clean.
`PaperInkSequenceTest` covers the one middle repeat and restarting the study.
`PaperInkRepeatChainTest` checks holding orange across word handoffs and pause,
releasing only after the repeated verse, and clearing the chain on Again.
`PaperInkEnglishWindowsTest` checks reordered meaning, continuous word clocks,
proportional fallback and finishing before a repeat.
The generator's geometry regressions check that an upright stroke fills
together rather than rising, that a leaning stem is fed from its foot, that
strokes swell symmetrically from the core (more in Inside out), equal letter
time slots, that the pictured Arabic forms' core lines arrive in reading
order, reproducible builds, that detached marks arrive with the body beneath
them and that detached letters continue in reading order.
They also cover unchanged contours across modes, full-word completion,
ligature letter counts and equivalent film depth and curvature at half-size
font rasterization.
The controlled reflection is identical in recordings and on a still phone;
physical-device performance and reading comfort still need evaluation.

[Pentiment's font designers](https://lettermatic.com/custom/pentiment) are a
material reference for ink bleed and small stroke overlaps. Their animation
uses authored stroke-order diagrams and individually cut strokes. This study
borrows deposition and settling cues while retaining voice-paced interior
filling; it does not reconstruct their pen animation.

The material target is carbon calligraphy ink on smooth, sized paper,
settling to a matte finish. It is an art-directed approximation compressed
into the existing highlight duration, not a fluid simulation or a universal
claim about ink: some formulations and papers retain gloss after drying.
Research references and their roles:

- [Calligraphy Qalam: tools and materials](https://www.calligraphyqalam.com/process/tools/):
  soot/gum/water ink, controlled qalam loading and smooth, less absorbent ahar paper.
- [Sumi wet/dry product photograph](https://store.shopping.yahoo.co.jp/bungle/1515902.html):
  a dark stroke with localized liquid reflections, settling to matte without a large silhouette change.
- [Togawa paper comparison](https://www.togawaseishi.com/SHOP/10003100.html):
  both examples are dry; the retained shine differs with the paper.
- [Iwai, Hamada and Sumi, 1966](https://doi.org/10.11413/nig1958.9.2):
  printing-ink penetration increases surface micro-roughness and reduces gloss.
  This supports the direction of the optical change, not a measured timing for qalam ink.
- [PBRT: specular reflection](https://www.pbr-book.org/4ed/Reflection_Models/Specular_Reflection_and_Transmission):
  the surface reflects the lit surroundings according to its normal and the viewing direction.
- [Kim et al., Hydrodynamics of Writing with Ink, 2011](https://doi.org/10.1103/PhysRevLett.107.264501):
  moving ink supply, speed and substrate properties govern the trail and its
  advancing front. The study uses a model capillary pen and micropillar paper;
  it motivates these deposition cues without calibrating this qalam rendering.

## When it appears

The word half of the gate is:

```text
state == Active
```

The theme half requires the white-gold glimmer accent (`glintInk`: `#FFF0C7`
on Nightfall, `#FFF4D5` on Royal Green) provided by those two themes. Paper does not define that accent, so it does not
glimmer; on Paper the same wet/dry clock drives the paper ink instead
([PAPER_INK.md](PAPER_INK.md)).

This produces three deliberate cases:

| Event | Glimmer? | Reason |
|---|---:|---|
| A genuinely new word becomes active | Yes | Fresh ink is forming for the first time. |
| A word becomes active because the reciter repeats it | Yes, every repeat event | The repeated utterance is a new performance event even though its base ink is already revealed. |
| A previously recited word becomes active after a seek / word tap | Yes | Replay re-runs the ink wash; the sheen rides that wash so the word reads as being recited again. |

There is no seek/replay suppression: tapping a word must restart the directional
ink animation, so being Active *is* the whole word-side gate. (Android once had a
`startRevealed(previous, current)` predicate for this; it had degenerated to a
constant `false` — sampling jitter is filtered upstream by `HighlightClock` — and
was removed along with its Compose wrapper. Web matches that collapse:
`glinting(state) = state == Active`.)

## Motion and layer order

The glimmer has no independent sweep. It rides the active word's existing
directional wash, with the same duration, easing, direction, and feather:

1. The normal base ink remains the source of legibility.
2. During a repeat, the glimmer's base hue is the dark terracotta repeat ink;
   white gold is the base hue of first-pass words.
3. A glyph-shaped white-gold halo forms behind the visible ink **on the same
   directional wash as the tint** — during the bloom, not only after it.
4. A restrained white-gold tint forms inside the glyphs above the other ink,
   also wash-masked letter by letter.
5. Tint and halo peak together when the wash completes; tarjīʿ may already be
   pulsing the revealed portion mid-hold while the wash is still open.
6. When the voice moves on, the extra glimmer recedes over `glintFadeMs` while
   the identical terracotta repeat ink remains intact underneath.

For shaped text, the tint and halo use the same padded word boxes as the
paper-cover wash to measure directional travel. The halo’s blur radius expands
only the area the mask paints; it must not lengthen the sweep. Using halo bleed
in the travel box made the glint much fainter than the underlying revealed ink
early in a long hold. The mask still reaches the full halo so no unmapped
fringe survives outside the word box. The feather profile stays unchanged.

The glimmer's base colour is latched when it forms and held for its full rendered
lifetime. Chain release may change a repeat word back to a normal recited state
while its glimmer is still fading; that state change must not recolour the
drying shimmer white-gold. Conversely, when a single word moves directly from
its first utterance into a repeat, its formed white-gold glimmer must not snap
to terracotta or disappear. It recedes with the incoming directional repeat
wash, so the orange ink visibly replaces the drying gold. A repeat word whose
glimmer forms as a separate event starts terracotta as usual. Once replaced,
the first-pass glimmer stays suppressed through chain release; it must not
reappear above and hide the orange ink's `repeatFadeOutMs` dry-down.

The result should read as light forming with the word, peaking when the word is
complete, then drying away. It must never replace the soft leading edge of the
karaoke wash or turn the word into a whole-opacity pop.

### Tarjīʿ resonance

**Tarjīʿ (ترجيع)** is the repeated reverberation of the voice on a single
held note — the pulsing a reciter carries into a long madd or waqf sustain.
The ḥadīth of Ibn Mughaffal (Bukhārī 5048) describes the Prophet's ﷺ
recitation with exactly this word: يُرَجِّعُ — "his voice reverberated".

> **Tuning it:** the [Tarjīʿ Lab](TARJI_LAB.md) (developer mode, word
> long-press) loops captured PCM and replays this reciter’s detector as you
> adjust its knobs. Export preserves the capture, loop, and displayed tuning.
> **Glint brightness** scales the sheen and halo from 0–200% and saves per
> reciter. It also scales the crest's white blend: at 200%, a half-strength
> accepted crest can reach full white. 100% keeps the shipped look; it does not change detection, the
> pulse’s phase, the wash, or the halo’s radius.


The glint **listens for it directly**. `VoiceTapAudioProcessor` mirrors the
player's own PCM (no mic permission, no Visualizer — which also means it
works on every output route and emulator), and `playback/Tarji` — a pure,
unit-tested DSP core — tracks a **single held note** (voiced, pitch-stable
≥ ~0.3 s) and scans both intensity and fundamental-frequency movement for a
periodic oscillation in the tarjīʿ band (~1.5–10 Hz, tunable downward via the
Ink Lab's **Tarjīʿ max rate**). The pulse only answers on words carrying a **strong
tajweed hold of their own** — a long madd, a ghunnah (the shadda نّ of
ٱلنَّارِ), or the verse-closing waqf (`TajweedPacing.Curve.hasStrongHold`;
a wasl entry alone sustains the previous word's nūn and never qualifies) —
and starts the moment the reverberation is detected there.

Acoustic eligibility is derived from the Arabic word independently of visual
letter pacing. Turning off the paced wash or viewing English prose must not
disable a detected hold. All reader paint paths, including the English mushaf,
use the same crest colour. Applying a Tarjīʿ Lab profile enables the full pulse
auditioned in the lab; the Ink Lab can still disable it afterwards.

The **wet-ink glint always rides the wash** for the whole Active word —
mid-bloom and long waqf parks included.

**The glow is a light's falloff, in three glyph-shaped layers** (widest
first; never a radial field):

| Layer | Blur | Shipped strength | Role |
|---|---|---|---|
| Veil | 4.5 × the halo's | 0.6, warmed halfway to `#FFC98A` | the eye's own wide scatter — reads as light in the air |
| Halo | `glintGlowRadius`, 5 dp | 0.45 | the body of the glow |
| Bloom | 0.28 × the halo's | 0.75 | hugs the letters, so the glyph edge is lit, not outlined |

The blur is in **dp in every reading mode**. The word-by-word path once passed
the same number as px, so on a Pixel its glow was 2.6 × tighter than the
mushaf's and one tuning could not suit both.

The three are weighted so their sum falls away from the ink roughly as 1/r²
from under 1 dp to about 24 dp — measured, within a factor of two. The first
cut (10 dp, 0.6 / 0.5 / 0.16) had a flat shoulder out to 5 dp that read as
smudge and fattened the letters, and a veil of four to six 8-bit steps that
could not be seen. The veil's mask carries a fixed grain (`ditherAlphaMask`)
so those few steps do not show as contours on a dark OLED; the word-by-word
path draws its veil as a text shadow and has no such grain.

One blur read as an outline. Glare in the eye is a sharp core with a long
soft tail (Spencer et al., *Physically-based glare effects for digital
images*, SIGGRAPH 95), and a glow like that is what makes a thing look bright
at all (Yoshida et al., *Brightness of the glare illusion*, 2008).

**Tarjīʿ is that light getting a little brighter and slightly dimmer** with
the voice (`GlintColor.kt`). Brightness only; the hue never changes.

- One number, the **level**: 1 at rest, `1 + rise` (0.30) on a crest,
  `1 − fall` (0.11) in a trough, at full scale. The fall is less than the rise so the light
  seems to lift with the voice rather than drop out between pulses.
- The glyph tint is scaled by the level **in linear light**, so its
  chromaticity holds; its cover does not change. It rests at 0.886 of the glint
  colour (`glintRestLight`) and is never scaled past the colour itself: a
  light already at full can only go white, and the first cut's crests did
  (`#FFF0C7` → `#FFFAD0`).
- Every glow layer's **light** swings `gain` (8.67) times as far.
  Glare is linear in the light that causes it, and the glow is where the eye
  reads brightness, so it carries more of the swing than the glyphs can.
  Stacked over one another the layers measure less than that beside the ink,
  fading to nothing by 10 dp. A first cut at +4 % / −3 % and gain 3.5 measured
  13–19 % from trough to crest and was too faint to notice on the phone.

**The shipped numbers were tuned by eye on a Pixel 10** (Ink Lab export,
2026-10-04, Hani Ar-Rifai 2:14) and work as a pair: the swing is large on
paper, but 139 ms of smoothing passes only about a fifth of a 6 Hz pulse, so
what reaches the eye is a soft swell of a few percent in the glyphs and a
clearly breathing glow. Raise one without the other and it is a strobe again.

**Finding the words that can pulse.** **Mark candidates** on the same tab
draws a green sparkline under every word `InkEngine.tarjiEligible` admits — a
long madd, a ghunnah or the verse's closing hold on its own letters. The line
is **the Tarjīʿ Lab's green graph for that word**: the detector's pulse at the
ear times its gain (`tarjiAcceptedPulseWave`), over the span the lab shows
(300 ms before the word's first mark to a second after its last), advancing
in the ink wipe's direction — right to left under Arabic. It is worked out
before the verse plays: the audio is decoded from the
playback cache and run through the reader's own detector and ear pulse
(`TarjiVersePulse`). Unlike the light itself it is not held to one event per
word, exactly as the lab's graph is not.

A flat line is a candidate that does not pulse in this recitation; a dashed
rule is a verse still being worked out, or one that could not be (the tab says
why, and reports the last verse it did). The line is translucent; while the
word is recited the part already heard turns opaque, placed by the ear's own
position on the media clock so it moves with the light. Manual output lag and
Tarjīʿ ear delay move both the pulse and this cursor, scaled by playback speed.
Pause holds the cursor; an unavailable live clock leaves it unset. A verse's audio is
decoded once and kept, so retuning reruns only the detector; a dial being
dragged cancels the work it has made stale, and paint dials ask for none.
Lines are kept by surah, verse and word position. It is a lab mark,
session-only, and is not drawn on the English mushaf's prose.

**Telling paint from detection.** The Tarjīʿ tab has a **Word** line saying
whether the lit word is eligible, waiting, or pulsing and by how much; a word
that is eligible but never pulses is a detector matter (`docs/TARJI.md`), not
a paint one.
- **Alpha is not light.** The page is composited in gamma space, where a
  layer's luminance goes as its alpha to the 2.2: scaling alpha by 1.2 is half
  again as much light. `glintGlowAlpha` converts, so the swing is the one
  stated. The first cut scaled alpha directly; its "ten percent" pulse measured
  +63–75 % in the glow, and two to three times that on a 200 % reciter.
- The motion is a plain low-pass (`GlintLight`, 139 ms), the same up as down,
  and the voice's curve is not sharpened into beats. Its lag is read ahead of
  the ear (the tap leads the speaker), so smoothing costs no sync. The lag is
  the filter's phase delay at the pulse's own rate (`glintLightLagMs`): 37 ms
  for a 6 Hz pulse through 139 ms, not 139 — reading the whole constant ahead
  showed each crest a tenth of a second before it was heard.

**It is meant to be barely there.** The eye is most sensitive to flicker at
exactly the rates tarjīʿ lives at — under 1 % of modulation is visible around
8 Hz (de Lange) — so earlier cuts that swung from a dark ember to white, or
changed hue, were a strobe that took the eye off the verse. The per-reciter
brightness above 100 % scales the swing only, at half weight (200 % is one
and a half times); it never raises the resting glow. All of this is live on the Ink Lab's **Tarjīʿ** tab.

Both shaped and layered readers sample the level at draw time, inside the same
soft directional mask, and the lab preview runs the same light.

When a phone differs from a simulator, Developer → Record performance profile
includes `tarji tap` samples (PCM hops, live gain, sink/ear delay, enabled/depth/
brightness) and `tarji word` samples (word/event ownership, admitted crest,
the light asked for and its smoothed glow). These are captured only during the requested local profile. Replay
the affected word during its ten-second window and share the text report to
distinguish a missing PCM feed, rejected event, and paint signal.

The shimmer is the **build to the climax**: it engages as the hold's
reverberation starts (the hold gate is short, ~300 ms, and the minimum
analysis window only ~320 ms, so the build-up shows before the peak)
and rides the whole crescent, its on/off depth ramping in over the
event's first second so the crescendo opens soft instead of blinking on
at full strength. A linear trend is removed
before periodicity is measured, and alternating crossings must prove the
residual actually oscillates; a plain crescendo or sub-band swell cannot
masquerade as tarjīʿ. A **deep-AM fallback** keeps an already acquired event
locked through the irregular crescendo: real builds
(Alafasy 1:7) pulse unevenly and their envelope autocorrelation collapses
to ~0.1–0.3 at the loudest point, so a strong amplitude modulation
(≥ ~6% at an in-band rate, ceiling-cheat guard applied) is treated as
self-evidently vibrating. Evidence readiness is derived from the slowest
configured period. During the first second of a confirmed event's buildup,
the evidence gap allows two tracked cycles (at least ten hops); a fixed
200 ms timeout could end Hani's slow hold inside a single cycle, turning
the same recording's wave into a tiny ripple on a different decoder hop grid.
After the buildup, ten hops without coherent pulse evidence end the event.
The fallback cannot carry Alafasy's ḍād event onward through the
later lām/nūn merely because their envelope or room echo is uneven.
The pulse rate is **tracked with lag hysteresis** for event evidence. It does
not generate or rotate the visible phase: rate bins can jump across a broad
autocorrelation peak on echo-heavy recordings. A
new note scans only lags backed by its own samples; stale bins from the prior
note are never eligible.

Pitch vibrato and amplitude tremolo are separate evidence channels. The
established 80 ms pitch tracker still owns hold identity, while a short,
sub-lag YIN track detects periodic F0 motion without shifting any event or word
boundary. Either channel may acquire tarjīʿ; when both exist, intensity owns
the visual polarity because its swell/trough direction is what the listener
hears directly. The loudness-step guard applies only to AM: coherent pitch
vibrato may still acquire after an echo-heavy attack, and unsafe AM evidence
cannot capture that FM event's visual polarity. Pitch alone drives the shimmer
when safe AM is absent. The chosen phase channel remains fixed while it is
coherent, preventing a near-threshold AM track from flipping an FM-driven
glint by one frame.

The effect stops when the voice releases. The detector tracks the
hold's envelope with a fast level EMA. Its peak reference starts when the
reverberation is detected, not at the preceding consonant attack; this keeps
Hani 1:7's echo-heavy, faster sustain from being misread as a release. A
sustained fall below ~0.52 of that event peak ends the climax. The same pulse
continuing at a quieter stable level re-normalizes the peak while the rolling
analysis window catches up; a large cadence change does not. After a steady
gap, a distinct acoustic event may begin on the same pitch, while the visual
word gate still admits only the first event for that utterance. A repeat
transition creates a fresh gate. The
shimmer **settles with the voice**: its strength follows the envelope's
remaining intensity — full while the swell is strong (≥ 0.75 of the
detected event's peak) and fading as the voice dies toward the gate — so the word's
end reads as the effect drying, never as a full-strength pulse past the
climax. It also **builds with the voice**: the on/off depth ramps in over
the event's own first second, so the first pulses of a waqf hold are soft
and the full magnitude is reached only as the swell approaches its crest —
never a full-depth blink from the first detected hop. The dry-down uses a 50 ms time constant and the pulse signal is
gain-damped, falling below the visual gate in about 200 ms, so the
decaying tail after a waqf hold never flickers, and a deep vibrato never
trips its own gate (the troughs stay above the gate). Mid-hold detection
lulls are bridged by the slower release so the hold breathes without
blinking.

**Tarjīʿ** is that **light**. Event detection uses the long detrended
tracks, but the visible pulse is not the detector's: it is the voice's own
flutter around its local level, read at the ear's instant with audio on both
sides of it (`TarjiEarPulse`; see *The pulse the eye sees* in `docs/TARJI.md`).
Intensity drives it when the hold pulses in loudness, the folded pitch when
only the pitch moves. Positive is the audible swell (or higher F0), negative
its trough. Never take `abs(tremolo)`: that makes the quiet trough bright and doubles the
visual rate relative to the voice. Depth scales the swing (Ink Lab **Pulse
depth**).
Idle / no detection → peak 0, full ordinary sheen (no tell that a pulse is coming).
First-pass white-gold and **repeat terracotta** both take the same gate. A
per-frame sampler on the Active strong-hold word keeps the pulse updating
after the wash park freezes its Animatable. Each utterance admits one acoustic
event: inherited release gain is ignored, and after the event settles a later
consonant or echo pulse cannot relight the word. A repeated utterance gets a
fresh gate with its terracotta wash.

The pulse reads **the reader's presentation clock**. The sink wrapper retains
the first PCM buffer's source PTS after a flush and samples the sink's actual
output-corrected position on the audio thread. Their difference gives the
source content currently heard, which `TarjiEarClock` maps to `positionMs` at
the same wall instant. Neither a decoded burst nor the AudioTrack's capacity
can establish that source origin. Bluetooth and Sonic are already included
in the sink position; no second preset or buffer estimate is subtracted.

Manual output lag and the Ink Lab's **Ear delay ms** are extra wall-time
trims, multiplied by playback speed and applied equally to the history read
and graph cursor. Event ownership keeps its original source timestamp.
`GlintLight` compensation uses the pulse's wall-time frequency and converts
its phase lead back to content time; the graph excludes that paint-only lead.
The display lead uses the observed frame interval and also scales by speed.
Pause and buffering hold the cursor and close the light without consuming the
word's acoustic event. The stale-feed guard lets already queued audio finish.
Reusable gapless and speed processor flushes keep the queued history; a seek
or new PCM format clears it.
The history read is fractional, so device latency is not rounded to 20 ms.
One analysis hop stays at ~20 ms of
*content* at any source rate (44.1 kHz decimates to 8820 Hz → 176
samples); its clock uses the exact 19.955 ms duration, pitch lags scale with
that effective rate, and `VoiceEnergy`
publishes after every hop. Do not
batch the renderer handoff: the old 2,048-sample accumulator exposed only
about four states per second and necessarily undersampled a 5–10 Hz shimmer.
The delay, rate read, and live phase are therefore all in true content time.
The live detector readout reports the applied total
(`ear +N ms`) for diagnosis.

**No reverberation, no pulse**: a steady hold without an audible pulse —
even a long verse-closing waqf — keeps still gold. The gate also hard-closes
at handoff: the dry-down dissolve after the voice moves on is never
modulated.

The modulation changes **ink colour and sheen strength** — the reveal edge never moves mid-animation,
so the bloom can never appear to restart. The halo forms only with the
directional wash (`smootherstep(glintProgress)`); there is no whole-word
formation floor when resonance engages.

## Visual target

The halo is a slight, realistically blurred extension of the glyph silhouette:

- white gold, not saturated yellow or white;
- visible against Nightfall, but subordinate to the text;
- free to spill under neighbouring words and fade out there — never clipped to the word's own box (the veil reaches its full blur extent);
- soft at the outside edge, with no hard stroke;
- strongest only at the completed-word peak;
- fully receded with the glimmer fade.

Do not implement the glimmer with a radial gradient, ellipse, background,
rounded rectangle, box shadow, or a blurred rectangular element. Those
techniques create a spotlight or reveal the word's layout bounds during the
glint. The blur must originate from the glyph shape itself.

## Android rendering

Android has two text paths, and both preserve their existing shaping strategy.

### Per-word text

`HighlightLayeredText` renders a duplicate `Text` behind the ink with a
glyph-derived `Shadow`, nearly transparent fill, and the configured halo color,
strength, and blur. The shared per-word `InkMotion` owns glimmer formation and
dry-down; `layeredGlintHalo` applies its alpha at draw time. A second duplicate
above the normal/repeat ink carries the
directionally masked white-gold tint.

Each duplicate keeps its natural text measurement inside a match-parent wrapper.
Do not force the duplicate `Text` itself to `matchParentSize`: exact constraints
can reshape or place Arabic a pixel differently from the base and can clip
overhanging marks while the wash mask is active. The wrapper is layout-neutral,
so mounting or removing a glimmer cannot move the word or its neighbours. Base
and duplicate words use single-line `TextOverflow.Visible`, and glimmer alpha is
applied in an expanded draw layer instead of a word-sized `graphicsLayer`; both
are required for terminal strokes that extend past their advance width.

The halo is drawn inside an offscreen layer expanded by 14 dp on every side.
That bleed is intentional: the shadow may paint outside the word's measured
bounds, and restricting the layer to those bounds creates a visible box edge.

### Shaped Arabic and English lines

`ShapedWordBloom.ColorReveal` keeps the paragraph's existing shaping and line
breaks. `addShapedInkMotionBlooms` maps the same `InkMotion` used by layered
words onto the English/Hafs ranges; it owns no clocks or release logic.
Compose's range path encloses a selection; it is not the outline of
the glyphs and must never be painted as the halo. The renderer clips the
already-laid-out paragraph to that range, extracts its glyph alpha into a
small cached mask, and blurs that mask. The crisp tint still uses the existing
directional color-reveal mask.

The shaped tint and all three glow layers dry as one offscreen layer, with
`InkMotion.glintLayerAlpha` applied once when that layer is composited. Applying
the fade to the glow paint and again to the tint's `SrcIn` source faded the
halo inside the selection twice while its outer fringe faded once. The shared
layer alpha keeps the light's shape intact as it recedes to zero.

The cache is local to the laid-out line and keeps only the most recent masks,
so a draw frame only recolours one small bitmap while the glimmer animates.
The extracted mask includes the blur's own expansion, preventing the halo from
clipping into a rectangle even at the Ink Lab's maximum radius.

The selection clip is what holds one word's light off the word beside it, and
it is correct only where words share a line's layout. On the **mushaf leaf**
each word is its own node, and a QCF glyph inks past its advance — a tail
sweeping under the word before it, a mark riding high. The selection stops at
that advance, so masking the halo with it cut the tail and the mark out of the
light and left a straight edge down the side of the glow: the box edge this
document forbids. Per-word nodes therefore pass no clip path, and the mask is
the node's own drawing widened for its overhang. It is the same fence the tint
already follows (`clipTintToRange`), for the same reason.

Never replace the shaped path with a word-sized radial field or alpha-dim the
Hafs glyphs. Arabic glyphs stay opaque; the established paper-cover wash remains
responsible for reveal fidelity.

## Web rendering

English `WordUnit` mounts two temporary duplicates while a glimmer is active:

- the crisp `.word-glint-overlay`, revealed by the same directional mask as
  the ink wash;
- `.word-glint-halo`, containing the same text with transparent fill and
  `text-shadow` blurs that follow the glyph silhouette.

Arabic `WordUnit` and `HafsWord` mount only the transparent-fill halo. Chromium
can rasterize a second Hafs fill differently at an overhanging terminal, making
the original ink look trimmed until that tint fades. The base Arabic glyph is
therefore the only filled glyph on web. `runGlintWashIn` grows the halo opacity
with the wash; English also masks in its crisp overlay. `runGlintFadeOut`
recedes the mounted layers over `glintFadeMs` and the component unmounts them
when finished.

The halo element deliberately has no `background` or `box-shadow`; its only
`filter` is the pulse's `brightness`.
The Arabic halo is an enlarged wrapper containing an unmasked glyph child.
Equal negative inset and padding keep the child aligned with the base word
while giving Hafs marks and left-terminal strokes room to paint beyond their
layout advance. It remains beneath the existing paper cover and fades up as
that proven ink wash reveals it. English keeps the glimmer mask because its ink
reveal masks the glyph directly rather than using an Arabic paper cover. The
halo is three `text-shadow` blurs (bloom 1.4 px, halo 5 px, veil 22.5 px) with
the shipped alphas, lit by the measured tarjīʿ. No ancestor clips or masks an
Arabic halo, so its light fades out under the neighbouring words by itself. The
live controls below tune the Android renderer only.

### Web Hafs clipping: what to trust

Matching `getBoundingClientRect()` values prove layout alignment, not identical
font paint. Hafs terminals and marks can extend beyond their advance width, and
Chromium may rasterize the same Arabic text differently once a duplicate is
masked, faded, or placed on its own compositing surface. Increasing the
duplicate's padding can hide one example without making that second fill safe.

A decisive diagnostic is the lifetime of the defect: if the missing terminal
returns exactly when the glimmer layer unmounts, the base glyph is intact and
the temporary layer is the problem. Inspect the real failing word while the
effect is active; do not infer glyph paint bounds from a synthetic box or a
resting frame.

The web contract is therefore:

- Arabic has one authoritative filled glyph—the base ink layer.
- Glimmer may duplicate its shape only with transparent fill and `text-shadow`.
- The halo wrapper may be oversized, but it must not own an Arabic reveal mask.
- The existing paper-cover wash remains the only directional Arabic boundary.
- Hover rules must target the direct base child so they cannot recolor the halo.

For regression review, use overhanging left terminals such as `رَبِّ` and
`مَٰلِكِ`. Compare formation, peak, fade, and the frame after unmount; confirm
there is no filled `.hafs-glint-overlay`, no box edge, and no shift or missing
ink at any point.

## Ink Lab controls

Enable developer mode in Settings, open **Ink Lab** from the playbar, and start
a Nightfall recitation. These controls are Android-only
auditioning values that persist on device until **Reset** (so multi-session
tuning does not start from zero each launch). **Reset** restores the shipped
defaults and **Copy values** puts a paste-ready `InkEngine.Tuning(…)` constructor
on the clipboard (also written to Logcat under tag `InkLab`). Turn **Focus** off
(next to Copy values) to freeze auto-home and word-band follow while you pan
and inspect ink; the toggle is session-only and not part of `Tuning`.

For the Paper theme's visual controls, use **Ink**: pooling, reflection,
Arabic lead fade, and **Dry-down ms**. Dry-down is another label for
the same saved value as Sweep's Glitter time. See [Paper ink tuning](PAPER_INK.md#tuning).

| Slider | `InkEngine.Tuning` | Shipped value | Range | Effect |
|---|---|---:|---:|---|
| Repeat ink | `repeatInkAlpha` | 1.0 | 0.2–1 | Peak strength of the orange repeat overlay (and search-hit flash). Hue stays theme-owned (`QuranAccents.repeatInk`). |
| Glitter time ms | `glintFadeMs` | 1000 ms | 100–2400 ms | How long tint and halo recede after the word stops glimmering. |
| Glint tint | `glintTintAlpha` | 0.88 | 0–1 | Always-on wet-ink tint (must read over parchment mid-wash). |
| Halo strength | `glintGlowAlpha` | 0.4 | 0–1 | Always-on halo, the middle of three glow layers. |
| Halo blur | `glintGlowRadius` | 5 | 0–10 | Blur radius in dp around the glyph outline; bloom and veil are fixed multiples of it. It is not a word-relative radial size. |
| Tarjīʿ (Tajweed tab) | `glintResonance` | on | toggle | Turns the wet-ink glimmer on and off with detected tarjīʿ (first-pass gold and repeat terracotta). |
| Pulse depth (Tajweed tab) | `glintResonanceDepth` | 1.0 | 0–1 | Scales the whole swing of the tarjīʿ light (1 = full). |
| Ear delay ms (Tajweed tab) | `tarjiEarDelayMs` | 0 | 0–200 | Extra wall-time trim of both pulse and graph cursor, on top of the presentation clock. |

The scalar maps to Compose `Shadow.blurRadius` for per-word text and to dp for
the shaped-path `BlurMaskFilter`; use the visual result, not physical units, as
the tuning contract.

Tune strength before blur. A large blur can look like ambient fog even at low
opacity; a small blur at high opacity can look like a hard outline. Judge the
peak and the fade, not only a paused frame.

## Review and visual verification

Check a real Arabic word in Nightfall at three points:

| Moment | What to verify |
|---|---|
| Formation, about 35% | Light is beginning to follow the formed glyphs; unrevealed space has no rectangular or radial field. |
| Peak, 100% | The halo is visible but soft, the tint is white gold, and the light fades out under neighbouring words with no box edge around the lit word. |
| Fade, about 20% remaining | Tint and halo recede together without a lingering box edge or sudden cutoff. |

Also verify a first-pass word, a multi-word repeat chain, a same-word repeat,
Arabic + gloss, English lyric, and Arabic-only Hafs rendering. Inspect the web
halo's computed styles: `background`, `box-shadow`, and `filter` must remain
absent. On Android, test the maximum Ink Lab blur as an artifact stress case,
then return to the shipped defaults for aesthetic review.

Run the normal gates after a change:

```bash
./gradlew testDebugUnitTest
cd web
npm test -- --run
npm run build
```

The automated engine tests prove the first-pass/repeat/seek policy. They do not
prove paint quality; screenshots at formation, peak, and fade remain required
for any halo rendering change.
