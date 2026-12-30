# Tarjīʿ resonance — implementation notes

This is the build log for the tarjīʿ shimmer (PRs #664–#675). The shipped
feature is small — one slider, one detector, one draw-phase multiplier — but
the path to it hit every layer of the reader. This file keeps that context
so the next change does not reopen a closed trap.

## 1. The term

**Tarjīʿ (ترجيع)** — the repeated reverberation of the voice on a single
held note. The pulsing a reciter carries into a long madd or waqf sustain.

The word comes from the ḥadīth of ʿAbdullāh ibn Mughaffal al-Muzanī: he saw the
Prophet ﷺ on his camel on the Day of the Conquest of Makkah reciting Sūrat
al-Fatḥ, *yurajjiʿu* — his voice reverberating on the held vowels (al-Bukhārī
5048, Muslim 793). That is exactly the acoustic event the detector looks for
and the shimmer rides.

## 2. Architecture — the recording, read ahead

**The reader does not listen while it plays.** A verse's own MP3 is read once,
before its words are said, by the C engine in `native/quiet`: pitch, loudness
and pauses in one pass, about 30 ms of one little core a minute
(`VerseReading` → `QuietLevels.read`, `qs_hops`). `VoiceJudge.judge` runs
the detector's rules over that and keeps a `VerseVoice`; `lightGraph` turns it
into each word's light ([LIGHT_INK.md](LIGHT_INK.md)). What the Tarjīʿ Lab
captures is measured by `Tarji` itself, and `VoiceHopsParityTest` with
`tools/test_voice_hops.py` holds the two measurements to one another.

It used to decode the verse with MediaCodec (about a second of CPU a minute),
measure it in Kotlin, and *also* run the detector live on the audio thread,
because decoded audio was trusted for decisions but not for phase: its samples
could not be placed on the player's clock without matching them to the tap. The
engine reads the player's own bytes and the encoder delay the player trims, so
its hops are on that clock already. The match, the live detector, its history
and the per-frame sampler are gone. Before that change the light waited on the
match for more than half of a verse; now it is ready when the verse is.

The web reads the same bytes with the same C, built to WebAssembly, and judges
them with the same Kotlin ([WEB.md, The voice](WEB.md#the-voice)).

The tap below is still there for the Tarjīʿ Lab's recorder, and only counts
samples unless a capture is armed.

### Why a PCM tap, not a Visualizer

The #665 attempt used `android.media.audiofx.Visualizer` on the player's
audio session. It requires `RECORD_AUDIO`, which the app did not declare.
The constructor throws `SecurityException` (swallowed by `catch
(RuntimeException)`) on every device — and a `Visualizer` on an emulator
or on several Bluetooth routes never fires anyway. Only the free-running
sine ever ran during field testing.

The replacement taps the app's **own PCM** before it reaches the output:
`VoiceTapAudioProcessor`, a pass-through `BaseAudioProcessor`, sits in the
player's sink (`PlaybackService.tarjiRenderersFactory` → `DefaultAudioSink`
with the processor prepended). It mirrors the PCM the listener hears — any
route, any speed, no permission.

### The byte-order bug that shipped with the tap

`AudioProcessor` byte buffers are little-endian PCM16, but `ByteBuffer` defaults
to big-endian. Reading `buf.short` with the wrong order kept full energy but
killed all periodicity. On-device logs showed healthy RMS with `hold=0`
forever — the same "full energy, zero pitch" signature. The fix is one line:

```kotlin
val buf = buffer.asReadOnlyBuffer().order(ByteOrder.LITTLE_ENDIAN)
```

Pin this: every new processor must.

## 3. The detector (`playback/Tarji`)

Pure, no Android imports, hop-count time only. Unit tests synthesize waves
at 8 kHz directly. It takes one ~20 ms content hop at a time, measured by the
engine or by itself from samples.
The original 2,048-sample handoff updated the renderer only every ~232–256 ms:
four visible states per second cannot express a 5–10 Hz vocal pulse.

### Developer detector experiments

**Recording is the default for now** (`TarjiDetectorMode.DEFAULT`): it keeps
only the dramatic moments. `InkEngine.tarjiDetectorMode` selects one method
globally for the session; it is not a reciter profile or an exported sample
setting. A restart, or turning developer mode off, returns to the default.

* **Cycles** checks substantial alternating extrema and neighboring periods.

* **Spectrum** compares weighted trend-only and trend-plus-sinusoid fits,
  requiring compatible evidence in both half-windows.
* **Recording** hears the whole verse at once ([below](#recording-the-whole-verse-at-once)).

All three take the same measured hops, with no second reading.
Cycles and Spectrum evidence uses 1-2-1 blurred 20 ms log-amplitude and valid-only blurred cents F0;
an invalid pitch centre remains invalid and never contributes carried F0.
Their measured floors are at least 3.5% AM and 10 cents FM. The same sensitivity
setting therefore differs from Current's 80 ms evidence. In those two a small
`TarjiEventStage` retains hold, level-step, climax/tail and channel policy;
Recording keeps only dramatic events (`TarjiDrama`, Tarjīʿ Lab **Drama**,
shipped 0.5): sustained pulses on long holds the reciter lifts, judged against
the verse's own loudness and pitch — the whole recording is in hand.

Current's lifecycle is unchanged. Cycles allows at most 1% interpolation
uncertainty at cycle-rate band edges, clamping only accepted estimates;
Spectrum's fitting bands remain strict.

Recording raises noise floors conservatively, and distinguishes acoustic onset
from admitted event start. It once waited for a decoded-to-tap RMS match before
it could show anything; the engine's hops are on the player's clock, so there
is nothing left to match (§2).

Every method is judged by the same `TarjiVersePulse.judge`, and paints the same
measured voice: a method decides whether there is a tremble, never its phase.
Switching judges the verse again. These are experiments in acoustic modulation, not a religious
classification or established all-reciter accuracy. See the
[research report](tarji-detection/methods.md) and the actual
[Claude Opus 5.5 review](tarji-detection/opus-review.md).

### Recording: the whole verse at once

Judging hop by hop asks each 20 ms to decide alone, so where the hops happened
to fall decided what trembled: moved by 5 ms, the detector this replaced kept
barely half of its own findings. With the recording in hand two questions are
asked of all of it, and each is answered by one path (Viterbi). A third then
asks whether what trembles is one sound.

1. **Which pitch?** (`qs_hops`, `native/quiet`, after Boersma 1993.) Every hop
   offers the lags its sound repeats at, 60 to 600 Hz, or none; leaping between
   notes, and starting or stopping, costs. An octave taken for a moment does not
   pay for its two leaps. Loudness is tapered over 40 ms: a hop cut square
   shimmers with the periods of a low voice that happen to fall in it.
2. **Does it tremble, and how fast?** (`VoiceTremble`.) Around every hop, at
   every rate allowed, a slow curve (flat, slope, bend) and one sinusoid are
   fitted to loudness and to pitch. The evidence is how much of what the curve
   leaves the sinusoid explains, for a swing of a size worth seeing.
3. **Is it one vowel?** (`qs_hops` and `TarjiRecordingDetector`.) Loudness and
   pitch cannot tell a tarjīʿ from one syllable after another: through *nūn*,
   *ʿayn*, *lām* and *hāʾ* the voice never stops, and their beat is 2 to 4 a
   second (AbdulBaset, 2:88 لَّعَنَهُمُ, which flickered). The sound's colour can.
   Each hop carries how far the shape of the spectrum, apart from its loudness,
   differs 60 ms either side (`QS_CHANGE`, in dB). Under 4 dB it is the same
   sound. A tremble lights only where it returns two and a half times on one
   vowel, counted at the rate it has at each hop. A break of up to 200 ms is a
   catch in the voice: dark, but one tremble still, scored as one and measured
   against one height. The light is out at once where another sound follows,
   and fades as ever where only silence does.

What is not a tremble, though it moves as fast:

- **Syllables.** Five a second is ordinary recitation. They swing by more
  (`MOST_LEVEL`, `MOST_CENTS`), and have consonants between them: a dip of
  `DIP` under the voice around it is not the note, and a window missing a
  quarter of its note says nothing. This was most of what glinted wrongly.
  Soft consonants do not dip, and are caught by their colour (3, above).
- **A turn of the melody.** Fewer than two returns are not a tarjīʿ.
- **Slower or faster movement.** Rates just past both ends of the band are
  weighed too, and what only spills in from them is taken away.

Then the knobs: *Shortest note* is the length of the note it is on, all of it
(not how long the note had lasted so far: a tremble lights from where it
begins), *Quietest voice* the floor, *Drama* the bar.

Measured with 24 recitations made to order, whose pitch and trembles are known
exactly, and not used in choosing any constant; 42 real verses by six reciters;
and against Praat and SwiftF0 where those two agree:

| | Before | Now |
|---|---|---|
| Pitch more than 50 cents off | 4.8 % | 0.3 % |
| Trembles found | 73 % | 85 % |
| Found where there is none | 55 % | 22 % |
| Same answer 5 ms on, made to order | 67 % | 93 % |
| Same answer 5 ms on, real verses | 53 % | 80 % |
| Trembles lit in the 42 verses | 63 (87 s) | 69 (93 s) |

The drama weights are as they were fitted: Hani lights 19 of 60 verses taken at
random, 22 before.

The table was measured before the vowel rule. That was chosen on 100 random
verses from each of eight reciters, with each tremble sorted by a measure the
detector does not use (how much a mel cepstrum moves across it) and spectrograms
read by eye: shimmer over one held vowel kept 93 % of its time, shimmer over
runs of syllables 21 %, and all shimmer fell from 1071 s to 647 s. 4 dB, not the
3.5 the measure preferred, because Al-Dosari's own sample (37:8 جَانِبٖ) pulses
through a catch that reaches 4.6.

### Current signal chain

1.  **Frame → RMS.** An 80 ms rolling frame (4 hops) yields one RMS value
    every 20 ms, pushed into a 64-hop (≈1.3 s) evidence ring. `PEAK_DECAY`
     tracks the noise floor the hold gate uses. The newest 20 ms hop also gets
     its own RMS; it is the live intensity phase, never the event classifier.
     The acquired event start travels in the same history clock as the
     reverberation flag, so ownership never mixes raw detection with delayed
     gain.

2.  **Pitch.** The established 80 ms normalized-autocorrelation tracker over
    the reciter range 70–350 Hz remains the hold-identity clock.
    The lag range and Hz conversion scale with the decimated samples per hop
    (lags 22..114 at 8 kHz, wider for the 176-sample 44.1 kHz path). The
    shortest lag within 5 % of the best wins (otherwise lag *L* vs *2L* flips
    hop-to-hop and resets every hold).

    **Octave folding on the hold check.** Autocorrelation flips freely between
    a period and its double on real voice. `samePitch(a, b)` folds ratios by
    powers of 2 within ±8 % — so 156.9 Hz and 320 Hz are the same note. The
    running hold pitch is tracked *in the anchor's octave* so a one-hop flip
    never drags it.

    A separate 40 ms YIN-style difference tracker supplies the modulation
    path. Its sub-sample lag interpolation can see small periodic F0 movement
    that the whole-lag hold tracker quantizes away. This separation is
    intentional: better vibrato sensitivity must not move any existing hold,
    word, climax, or echo-tail boundary.

3.  **Hold.** A hold is a voiced, pitch-stable single note. `clarity ≥ 0.5`
    and `rms ≥ floor(MAX_FLOOR, 0.15·peak)` marks voiced; the pitch gate above
    keeps it one note. `holdMs += 20` while voiced+same-note; 6 hops of
    grace (`MAX_MISSES`) on estimation glitches; a pitch step restarts the hold.
    `HOLD_MIN_MS = 300` before reverberation is considered.

    Windows for the envelope scan start **at the hold onset**
    (`holdStartEnvCount`), not at "now" — otherwise the syllable attack ramp
    poisons the depth estimate for ~1 s.

4.  **Modulation scan.** Over the within-hold window (20..64 hops), a linear
    trend is removed independently from the RMS and F0 tracks. This matters:
    a plain crescendo or pitch glide is strongly autocorrelated but is not
    reverberation. Alternating residual crossings first prove that the shape
    oscillates; autocorrelation then measures its period.

    *   depth = `√2 · rms(residual) / mean` — the shipped
        tarjīʿ band is 1.5–10 Hz (`Tarji.maxTremoloHz`).
    *   rate = envelope autocorrelation peak. Lags `ceil(minLag(maxTremoloHz))`..33
        (1.5 Hz floor) with a **ceiling-only harmonic guard**: a true period
        above the scan floor still correlates at double its lag — without the
        guard a 5.5 Hz vibrato reads as 2.8 Hz under a 4 Hz ceiling. Guard
        rejects only when an *out-of-band* short peak is an exact submultiple
        of the in-band pick. The old in-band half-lag veto also killed real
        tarjīʿ on Alafasy/Hani 1:7 (slow swell + ~10–25 Hz texture). A new
        note scans only lags for which it has enough current samples; stale
        long-period bins from the preceding note must never seed its rate.
    *   acquisition needs alternating residual crossings, `bestC ≥ 0.4`, and
        a rate in band. For **AM acquisition**, the leading/trailing quarters
        of the window must also be within ~3× level: a sharp loud-to-quiet
        step can leave a curved detrended residual that resembles a fast pulse,
        and must not consume the word before the quieter real sustain arrives.
        This level guard does not veto coherent YIN pitch motion or let unsafe
        AM own an FM event's visual phase. A raw-envelope correlation view is
        used only to bridge a level transition after detrended evidence has
        already acquired the event.
    *   coherent amplitude modulation **or** coherent pitch modulation may
        acquire the event. About ten cents of periodic F0 excursion clears
        the pitch-depth floor. Pitch depth alone can never acquire or bridge:
        note transitions and octave errors can be deep, so the pitch channel
        must retain repeated-cycle evidence. Mixed AM+FM naturally passes;
        amplitude is the preferred visual polarity when both acquire together.
        The acquired phase channel stays fixed while it remains coherent, so
        a near-threshold AM track cannot flip an FM-driven glint by one frame.

    **Band limits and hop rate.** The envelope is sampled at 50 Hz (20 ms hops).
    Its mathematical Nyquist limit is 25 Hz, but the rolling 80 ms RMS window
    has its first null at 12.5 Hz and phase-inverts the lobe above it. Runtime
    controls and detector inputs therefore stop at the 10 Hz product band.
    The live 20 ms phase path no longer inverts there, but the long evidence
    envelope is still the wrong classifier above its first null.

    Hysteresis: stricter to switch *on* than to stay on (`DEPTH_OFF_RATIO`
    0.7, band widened by 1 Hz) — no flapping when the reverberation breathes.
    `tremoloGain` ramps 250 ms attack / 800 ms release. Evidence readiness is
    derived from the configured slowest period and the minimum correlation
    pairs, rather than a hard-coded timeout. A confirmed event's first-second
    buildup allows two tracked cycles without coherent evidence (at least ten
    hops), so a short analysis lull cannot end a slow pulse inside one cycle.
    After the buildup, ten hops without coherent evidence end the event; deep
    AM can bridge a brief irregular climax only after a genuine period has
    been acquired. The Hani 2:14 fixture in `TarjiVersePulseTest` checks 40 hop
    alignments with the Pixel's 6% voice threshold, including alignments that
    previously reduced a full wave to a 0.12 ripple.

    **False starts.** Depth alone may open an event, but the event is
    *unconfirmed* — its gain held at zero — until a coherent pulse arrives.
    An unconfirmed event that runs out those ten hops is retired, not ended:
    the hold stays open, and its next acquisition must come with coherent
    evidence. Before this, a five-hop blip on a syllable attack spent the
    whole hold (and the reader's one event per word), so the waqf
    reverberation that followed stayed dark — Hani 2:14 `مُسْتَهْزِءُونَ`,
    on 31 of 40 hop phases. `TarjiTest` replays that stream on every phase.

    The level peak begins when tarjīʿ is first detected—not at the consonant
    attack—so Hani's room echo cannot make the sustain look like a dying tail.
    A sustained fall below 0.52 of that peak ends the event. If the same pulse
    cadence continues at a quieter stable level, the detector re-normalizes the
    peak and grants only enough time for the rolling window to replace the old
    level. A large cadence change is a new articulation and is allowed to end.
    After a genuinely steady gap, a second acoustic event may be acquired even
    on the same pitch. The released effect uses a 50 ms time constant and
    falls below the visual event gate in about 200 ms.

5.  **Modulation signal.** Detection and visualization have different
    clocks. The long detrended tracks decide whether a periodic held-note
    event exists; they never synthesize its phase. For AM, `tremolo` is the
    current 20 ms RMS relative to a linearly extrapolated local baseline. Its
    slope is measured across complete modulation cycles, which cancels the
    pulse itself while removing a crescendo. For pitch-only vibrato, it is the
    current short-YIN F0 residual against the same trend model. The selected
    YIN lag determines the analysis support centre (about 0.5–0.8 hop behind
    the live RMS centre); a three-sample local projection follows the F0
    curvature to the current hop. Neither path rotates phase from the noisy
    modulation-rate bin. `tremolo` is zero-centred, ~−1.5..1.5.

6.  **The hop clock.** Hop *h* begins at `originMs + h·hopMs` on the player's
    gapless clock. What the detector decides is known at a hop's end; what was
    measured of it stands at its centre. The first three hops, before the 80 ms
    frame is full, say nothing but still count: omitting them moved every
    decision 60 ms.

### What the real recordings taught us

*   Alafasy 1:7's ḍād sustain produces one coherent event at ~7.68–9.74 s.
    The later lām/nūn energy remains loud and uneven, but loses the original
    pulse's coherence and must not inherit its deep-AM fallback.
*   Hani 1:7 carries an echo-heavy, high-F0 attack followed by a sustain around
    ~8.5–10.4 s. Its audible AM fundamental is near 5 Hz, while the long-window
    autocorrelation can jump among slow trend, harmonic, and 10 Hz bins. Rate
    remains useful evidence, but it no longer rotates the visible phase.
    Referencing the detected sustain instead of the much louder attack keeps
    that event alive. Later consonant and echo pulses can still be real
    acoustic events; the per-word event gate prevents them from visually
    relighting the same active word.
*   A plain-periodicity scan locked on a 2 Hz swell reads it at ~16 Hz
    (lag 3 wins on a smooth decay) — the band floor **and** the low-pass
    interact. The autocorrelation scan plus the 1.5 Hz floor are both needed.
*   Both full EveryAyah recordings are committed as 8 kHz regression fixtures.
    Besides event/tail topology, the tests require the shimmer's flicker
    changes to correlate with live 20 ms RMS changes above 0.85 at zero hop
    and beat either adjacent hop. Synthetic fixtures independently pin
    AM-only, FM-only, mixed, crescendo, pitch-glide, loud-onset, and
    high-carrier/10 Hz edge cases.

## 4. When the glimmer is allowed to pulse

Four gates, all pure alpha (never positional — the reveal edge never moves
mid-animation, so the bloom can never appear to restart):

1.  **A held note, by ear.** The voice says whether a word holds, never its
    spelling: *Shortest note* and *Drama* judge the note itself. Until
    December 2026 a word also had to be written with a long madd or a ghunnah,
    or close the verse: a stand-in from when the detector
    lit ordinary syllables ("shimmer on words with no holds"). Reciters hold
    what tajweed only lets them, and stop mid-verse (Alafasy, 2:45
    وَٱلصَّلَوٰةِۚ), so the Tarjīʿ Lab drew a pulse the reader then withheld. Over
    226 verses by nine reciters, 69 % of the words the lab showed trembling
    for 0.6 s or more were dark in the reader on the shipped dials; now 2 %.
2.  **Audible reverberation:** the detector's gain over 0.01. No detection → still gold, even on the longest
    steady waqf. This is the product law the last round established.
3.  **Active word:** `isActive` — first-pass white-gold **and** repeat
    terracotta. The gate hard-closes at handoff: the dry-down dissolve is
    never modulated. With light ink on ([LIGHT_INK.md](LIGHT_INK.md)) it
    follows the voice to the end instead: the ink leads the voice, and a lamp
    that froze while he was still holding the note was visibly wrong.
4.  **One acoustic event per utterance** (`eventsOf`): a tremble is the word's
    it is said in for longest. Another word has a share only if more than
    600 ms of it is said there, and only from that word's own mark: less may
    be the word before still ringing past an inexact mark. A share does not
    spend the word. It may be caught up to
    **600 ms before** that word's timing mark, which is not that exact; further
    back it belongs to the word before. Once a tremble that reached gain 0.3
    has settled the word is **spent**: a later consonant or the room's echo
    cannot relight it. A brief, weak one, often the syllable's own attack,
    does not spend it (Minshawi 1:7: 0.16 → 1.0), and one that runs straight
    on into the next counts as the same.

When all four pass, tarjīʿ **makes the word's light flicker** with the voice
(`docs/GLIMMER.md` has the paint). The sign is acoustic phase: positive is a
vocal swell and negative is its trough.

```
swing    = soft-knee(tremolo)                 // −1..1, the voice's own curve
presence = min(1, 4·g)·depth                  // g = tremoloGain
light    = presence·swing
glow     = low-pass(light, forward and back)   // as soft as one 139 ms pass, and never late
level    = 1 + scale(brightness)·(rise·glow⁺ − fall·glow⁻)   // 1.30 … 0.89 at full scale
```

`level` scales the glyph tint in linear light and, 8.67 times as far, the light
of every glow layer (`docs/GLIMMER.md`; alpha is converted through the display
gamma, and brightness past 100 % counts half). Never use `abs(tremolo)`: it brightens on
both the loud crest and quiet trough, doubling the visual pulse rate. At
`g = 0` the level is exactly 1 — **no tell** before the voice actually reverberates. The halo forms only with the directional
wash (`smootherstep(glintProgress)`); there is no whole-word formation floor
when resonance engages.

### The pulse the eye sees

The detector's `tremolo` answers "is there a periodic reverberation on this
hold" from a causal 1.3 s window. What it leaves after removing that window's
trend is mostly the hold's slow swell — on Hani 1:7 one flare 400 ms long where
the ear hears five ripples. `TarjiEarPulse` looks both ways instead:

```
pulse(h) = (series(h) − mean over one pulse period centred on h)
           ÷ the flutter's own amplitude over the period before h
```

`series` is the 20 ms hop RMS (1-2-1 blurred, to take out the pitch-period
beat) or, for a pitch-only vibrato, the folded pitch. A mean over exactly one
period (the detector's rate, held to 3–8 Hz) contains none of the pulse, so the
swell drops out and the ripple stays, **in phase**: a centred window has no lag
to correct. The amplitude is floored (3 % of level, ~5 cents of pitch) so a
steady note's noise is not blown up into a flicker. Gain and event identity are
still the detector's.

The Tarjīʿ Lab's replay computes the same pulse (`TarjiEarPulse.series`), so
its graph and preview show what the reader paints.

The free-running sine that used to run inside the waqf window on steady holds
is gone — steady holds keep still gold.

**Known limit.** Whether a borderline hold counts as a tremble depends on where
the 20 ms hops fall. Moving them 5 ms changes about half of all verdicts on 42
real verses, before and after the engine; four in five of the ones found at
every phase are found by both.

### Ink Lab

In the **Tarjīʿ** tab, **Cycles / Spectrum / Recording** are mutually exclusive
toggles; turn all three off for **Current**. Replay the held word after each
switch so fresh evidence can acquire. The shared choice also appears as four
labels in Tarjīʿ Lab.

*   **Tarjīʿ** toggle (`glintResonance`), **Pulse depth**
    (`glintResonanceDepth` 0–1, shipped 1), **rate band**
    (`tarjiMinHz` / `glintResonanceMaxHz`), **Hold before tarjīʿ ms**,
    **Min depth**, **Min periodicity**, **Pitch drift**, **Attack / Release
    ms**. A change judges the verse again from what was already read. The
    panel shows a **Voice** line under the toggle: how bright the word being
    said is now and at most, or that its voice has nothing to answer.

## 5. The sweep that must never restart — and the clock that kept restarting it

The bug that replayed a word's bloom (word 2/3 of an ayah, consistently)
**has nothing to do with the shimmer path.** The word has no pacing curve
(أَنۡعَمۡتَ's marked sukūn nūn is iẓhār → `curve()` returns null), so no glint
code can run on it, and the tap maps frames 1:1 without moving the playhead.
The mechanism is the one `HighlightClock`'s own KDoc has documented since #271:

> At a media-item handoff the controller's position estimate creeps forward
> believably (≤100 ms/poll passes the step cap), lighting word 2/3 early,
> then snaps back — and if that snap-back lands *after* the settle window
> it is accepted as a genuine seek and the word's wash replays.

### What the clock does

*   `MediaController.currentPosition` is an extrapolated estimate — small
    backward steps (~40 ms) are jitter; after a seek or item handoff the
    estimate can be hundreds of ms wrong.
*   Within one `key` (the playing `NowPlaying` item) the clock holds every
    small regression (`< SEEK_THRESHOLD_MS 250`) — that is the jitter gate.
*   After a seek/handoff/key change the clock enters a **settle** window.
    During settle every backward step is held and implausible forward jumps
    (`> MAX_SETTLE_STEP_MS 100`) are ignored — a post-seek correction cannot
    bounce the word. Before this work settle was a fixed 12 polls (~400 ms)
    then 36 polls (~1.2 s).

### Why fast-forward broke longer verses

After an FF midpoint seek, a creeping wrong estimate rode the clock **ahead**
of the voice for the whole verse: during settle the clock accepted up to
3× realtime steps verbatim, so the highlight ran ahead of the reciter for
seconds until playback caught up.

Settle is now **convergence-based**: it ends only when the estimate has
tracked realtime playback for `STABLE_POLLS_NEEDED = 4` consecutive polls
(`advance ∈ [0, BELIEVABLE_STEP_MS 66]` ≈ 2× realtime), never less than the
old 12-poll minimum, hard-capped at 45 polls (~1.5 s). While never-converged
*every* regression is held — a late snap-back cannot read as a seek. During
settle forward steps are **clamped to 66 ms/poll** — the clock may trail,
never lead, so the correction residue stays tiny and rejoining is fast.
Normal playback converges in ~130 ms; a creeping estimate never converges
until real tracking resumes. `lastRawMs` feeds the believable check — clamping
cannot fake convergence.

### Pinning the law

`WashResetTest` is the regression suite for the product law
("no mid-animation wash reset; hard-restart only when invisible"):

*   `sweepEntryAction` arms **only** on a rising edge or a genuine activation
    bump, never mid-word (100-frame soak).
*   `residualSweepAnchor` never rewinds a wash that already moved; only the
    untouched idle ceiling may rewind to 0.
*   `continuedSweepProgress` is monotonic as the wash advances.
*   `HighlightClock` never steps backward through a handoff creep-and-snap-back,
    a mid-verse seek wobble, or an FF-seek creep — and the FF scenario
    rejoins the true position exactly.

These live where the reset actually lives: the pure entry/residual helpers and
the clock, not the glint paint adapters. A new shimmer knob must keep the
contract `gain = 0 ⇒ multiplier ≡ 1` so a not-yet-reverberating word stays
pixel-identical to a plain word. Do not reintroduce a whole-word halo
formation floor keyed on detection gain — that lit the entire glyph slightly
ahead of the directional reveal.

## 6. Tajweed nuance: the holds that are written

These shape the ink's pacing, and no longer say which words may tremble (§4).

*   The holds tajweed asks for wear their orthography: a long madd (counts ≥
    `MADD_MUTTASIL`), a mushaddad ن/م **ghunnah** (`counts ≥ GHUNNAH &&
    isGhunnah`), or the verse-closing **waqf**. A wasl-entry hold (idghām of a
    previous nūn) sustains the *previous* word.
*   The tokenizer's QPC distinction matters: voiced sukūn is `ۡ` (U+06E1);
    `ْ` (U+0652) is the *silent* mark (أُوْلَٰٓئِكَ, أَنَا۠ …). Getting it wrong
    made the wasl test `curve()` return null and blocked the suite — with no
    clue beyond "Required value was null."

## 7. How to audition and verify

*   Nightfall/Royal Green, 1×, Hani Ar-Rifai 2:16's closer or 4:145's
    ghunnah hum are the canonical ear cases — open the Ink Lab Tarjīʿ tab
    and watch the **Detector** line. A steady hold without an audible pulse
    stays `holding … — no tarjīʿ yet` and still gold by design; a pulsing
    hold flips to `tarjīʿ` within ~0.6 s of the reverberation's onset and the
    gold rides it.
*   **Tarjīʿ max rate** tops out at the 10 Hz product band. The
    harmonic guard keeps 5.5 Hz vibrato from masquerading at 2.8 Hz under a
    lower ceiling. A reciter's higher vocal pitch is handled separately by the
    70–350 Hz pitch tracker; it is not a reason to admit high-rate envelope
    texture.
*   Verify the no-reset law with

    ```bash
    ./gradlew testDebugUnitTest --tests "com.beautifulquran.domain.HighlightClockTest" \
                                --tests "com.beautifulquran.ui.reader.WashResetTest"
    ./gradlew assembleDebug
    ```

    The automated engine tests prove the policy; screenshots at formation/peak/
    fade remain required for paint quality (see [GLIMMER.md](GLIMMER.md)).

The experiment change passes the full JVM suite (1,270 tests, 145 suites) and
debug assembly. The reproducible [recording audit](../tools/tarji_samples/detector-audit.md)
checks all four methods on 26 unlabeled clips and preserves frozen Current
digests. It does not label acoustic events, apply the reader gate, or measure
Pixel/Bluetooth latency. Listener labels across additional recordings and
reciters, plus device listening/visual checks, remain required before choosing
a replacement for Current.

## 8. Known sharp edges

*   The Detector line is lab-only. The app ships no `android.permission.RECORD_AUDIO`.
*   Float PCM input (when `enableFloatOutput` is true) leaves the tap idle — the
    16-bit path is the exercised one for everyayah MP3s. A float packet would
    silently become "no shimmer" on a device that prefers it.
*   Very short ayah-item handoffs to a 1 s ayah on single-ayah repeat can
    freeze the highlight at the old clock value until the raw catches up if the
    estimate never converges — bounded to ≤ ~0.8 s of highlight-early residue by
    the clamped settle and the 45-poll cap. The alternative (replaying the wash)
    is worse.
*   `docs/ornaments.css` and `docs/ornaments/*.svg` are generated (web ornament
    pipeline) — do not hand-edit. `npm run build:ornaments` from `web/` rewrites
    them and a different seed grows a different composition.
