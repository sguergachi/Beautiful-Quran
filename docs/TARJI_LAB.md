# Tarjīʿ Lab

The developer workbench for **live algorithm tuning**: loop a real captured
word, change this reciter's detector parameters, and hear and see the result.
The word and scope always show the detector's measured output. There is no
manual envelope or synthesized pulse. Glint brightness scales the visual effect
without changing the measured pulse or detector acceptance.
The preview word runs the reader's own light: a little brighter on each
crest, slightly dimmer in each trough, hue unchanged. The pulse it and the graph show is the reader's
(`TarjiEarPulse`), not the detector's causal estimate.

## Comparing detector experiments

The **Detector** row, under **Fine tuning**, chooses **Recording / Current /
Cycles / Spectrum**. Recording is the reader's default
(`TarjiDetectorMode.DEFAULT`) and leads the row. It shares the reader Ink Lab's
**Tarjīʿ** tab choice: three mutually exclusive experiment toggles, all off
for Current. **Replay the held word after each switch** to compare fresh
evidence. The global choice lasts for this developer session; it is not saved
per reciter, added to profiles/exports, or restored by import. Turning
developer mode off returns to Recording.

Cycles checks successive peaks/troughs; Spectrum fits a periodic curve against
a trend and compares its two halves. Both share a separate experimental
lifecycle. Recording finds the likeliest path through all of it
([TARJI.md](TARJI.md#recording-the-whole-verse-at-once)). Here it says **Capture-local
recording analysis**: lead-in plus captured PCM cannot reproduce a full verse's
noise calibration or all its acoustic context.

Every method takes the capture's loudness and pitch from the C engine
(`QuietLevels.measure`), as the reader takes a verse's. Unit tests cannot load
it, so the samples they judge come with its reading (`.hops`, written by
`tools/test_voice_hops.py --write`).

Experimental amplitude evidence is blurred 20 ms log-RMS; pitch is fresh,
valid-only blurred cents F0, never carried estimates. Measured minimum depth
is 3.5% AM or 10 cents FM, so sensitivity differs from Current. The waveform
and preview always follow measured PCM through the existing clock, with no
fitted oscillator. A switch clears old analysis and pending preview; it does not seek, reset capture time, or alter the audible clock.
Results publish only for the current capture/knobs/mode. These tools compare
acoustic hypotheses; a green trace alone does not establish accuracy or reader
admission. See the [research report](tarji-detection/methods.md) and
[actual Opus 5.5 critique](tarji-detection/opus-review.md).

## Workflow

1. In developer mode, long-press a word → **Tarjīʿ Lab**, or open it from
   Settings → Developer. The ‹ › arrows choose another word in the ayah.
2. The lab captures the word muted at 1×, including 300 ms lead and 1 s tail.
   Capture progress and failures appear on the page; **Retry** repeats capture.
   It starts playing up to 2 s earlier still: that audio is never shown or
   looped, it only warms the detector (see *Detector context* below).
3. The transport is a single row of 48 dp icon targets: **Rewind**, a larger
   **Play/Pause**, **Loop**, **Speed**, **Fit**, and **Help**. Play repeats the whole word.
   Loop isolates a selection with large visible drag handles; toggling Loop
   during playback switches the range without requiring a second Play tap.
   Speed cycles 1× → ½ → ¼. Tapping the waveform pauses at that position;
   pinch zoom and two-finger pan preserve precise inspection.
4. The graph stays pinned while controls scroll. The playback line, loop range,
   and compact elapsed/total clock show where the audible note is. The quiet waveform is audio;
   the **green pulse** is the detector’s accepted output used by the preview glow. There is
   no raw teal trace. The readout shows the accepted
   **Volume / Pitch** channel and its rate in Hz, **Pulse fading**, **No pulse
   here**, or **Updating**; it never invents an accepted pulse.
5. Adjust **Glint brightness**, **Sensitivity**, **Quietest voice**, **Shortest note**,
   **Rhythm tolerance**, or **Pulse speed**. Each
   slider has a thin track, current value, and precise nudge buttons. The **?**
   button beside Fit reveals knob explanations and gesture help;
   guidance is hidden by default to leave room for tuning. Help stays pinned
   beside transport when the explanations expand.
   **− / +** make precise nudges: 1 percentage point on the normalized controls,
   10 ms on durations, 0.1 Hz on rate limits, and 0.01 on note-slide tolerance.
   The wand beside **Pulse speed** is **Match this section**: it measures the
   selected loop, or the whole word when Loop is off, and suggests a speed
   range. It changes only Pulse speed and is one undo step; playback continues.
   If the section is too short or unclear, select a longer, steady portion.
   **Glint brightness** responds immediately without re-analyzing audio;
   its nudges move by 2 percentage points.
   Changes save automatically for this reciter. Graph and glow update while
   dragging; audio continues on the same clock.
6. **Share** sends the word and its tuning as a JSON sample through the
   Android share sheet (KDE Connect, chat, mail), named like
   `tarji_20_109_2_w1.json`. It is the same file Export saves, and it is how a
   reciter's tuning reaches the developer to be shipped as his default.
7. **Undo / Redo** reverse tuning edits without restarting playback. One full
   slider drag is one undo step; each nudge is another. History retains 32 edits
   for the current word. **Reset** restores shipped defaults and is undoable.
   **Fine tuning** reveals the detector method, note slides, fade-in, and gap
   bridging, with sample import/export and optional notes below.

The normal layout has two 48 dp rows below the graph: transport, then clock /
pulse status alongside Share, Undo, and Redo. Familiar controls
use icons with accessible names instead of stacked captions. There is no
permanent legend, gesture caption, time-ruler row, or duplicate Fit action.
Capture errors and sample messages take a row only when present and wrap
instead of disappearing past the edge. Fine tuning and file actions retain
48 dp hit targets; directional action icons mirror with the layout direction. Main controls
show only their name, value, slider, and − / + until help is requested.

The green curve uses the recorded audio’s time axis and a fixed −1..1 scale.
It shows accepted modulation after attack/release gain. Rejected regions have
no green curve; no synthetic oscillator or hand-drawn curve invents a pulse.
The pre-gate candidate remains available to analyzer tests and corpus audits,
but is not a tuning target in this interface.

## Tuning controls

Profiles persist per reciter and write through to `InkEngine.tuning`:

Applying a profile enables the same full-depth pulse shown in the lab, while
preserving the wash settings. Live acoustic eligibility remains independent
of the visual tajweed-pacing toggle, including in English reading modes.

Shipped tunings (`SHIPPED_TARJI_TUNINGS` in `ReciterTarjiProfiles.kt`, their dials in `SHIPPED_TARJI_KNOBS`) are
the exact knobs of a sample the user shared from the lab. Each is installed
once per device, under its own flag, over any older profile for that reciter;
later lab edits persist normally and other reciters' profiles are untouched.
Choosing a reciter with no profile restores the listener's own Ink Lab knobs (the
shipped ones if never changed); a profile is live only for its own reciter and is
never written into the Ink Lab snapshot by choosing him.

- **Hani Ar-Rifai** (id 7), from `tarji_7_2_14_w16.json`: 200% brightness,
  2.7–8.3 Hz, 1,200 ms minimum hold, 0.123 minimum depth, 0.15 periodicity,
  0.3 pitch drift, 50 ms attack, 100 ms release.
- **Tawfeek As-Sawaigh** (id 20), from `tarji_20_19_29_w10.json` (صَبِيّٗا in
  19:29, which they keep plain; it replaces the one from 114:2): 200%
  brightness, 2.7–8.2 Hz, 1,092 ms minimum hold, 0.032 minimum depth, 0.15
  periodicity, 17% quietest voice, 71% drama, 0.3 pitch drift, 50 ms attack,
  100 ms release. The export says 69%: the Lab then judged its capture alone and
  scored the word .59, "No pulse here", while the reader scored it .69 and lit
  it. About 2% of his words in Maryam light, where 14% did, and none in 114.

- **Mohamed Siddiq El-Minshawi** (id 4), from `tarji_4_5_2_w14.json`
  (ٱلۡقَلَـٰٓئِدَ in 5:2): 200% brightness, 2.7–8.3 Hz, 1,200 ms minimum hold,
  0.173 minimum depth, 0.15 periodicity, 13% quietest voice, 65% drama, 0.3
  pitch drift, 50 ms attack, 100 ms release. Every threshold is stricter than
  stock: the Recording detector of the time glinted on this held madd for 54
  hops, and this tuning was to keep it plain. Today's finds no tremble there by
  itself; the higher bar still holds for the rest of his recitation.

- **Mishary Rashid Alafasy** (id 1), from `tarji_1_2_51_w8.json` (ٱلۡعِجۡلَ in
  2:51, which they keep plain): 200% brightness, 2.7–8.2 Hz, 1,200 ms minimum
  hold, 0.123 minimum depth, 0.15 periodicity, 8% quietest voice, 60% drama,
  0.3 pitch drift, 50 ms attack, 100 ms release. About 7% of his words light
  (72 verses).
- **Yasser Al-Dosari** (id 9), from `tarji_9_37_8_w9.json` (جَانِبٖ in 37:8):
  200% brightness, 2.7–8.2 Hz, 1,041 ms minimum hold, 0.046 minimum depth, 0.15
  periodicity, 1% quietest voice, 47% drama, 0.3 pitch drift, 50 ms attack,
  100 ms release. The export says 56%: the three quick turns he ends on measure
  half a second now that a tremble is found from where it begins to where it
  ends, and score .49. Over the whole verse stock settings leave this word
  plain and these light it (`dosari_37_8_8k`); the capture alone is too short
  a piece of the hold to pass the drama bar.

Each sample is kept in `app/src/test/resources/tarji/`, and `TarjiTest` holds
the shipped knobs equal to it (but for that bar) and checks that its capture still pulses. The
tunings live in `:shared` (`TarjiLabKnobs.kt`), so the web runs the same ones.
To ship a new one: the user taps **Share** in the lab, the JSON joins those
fixtures, its knobs join `SHIPPED_TARJI_KNOBS`, and `SHIPPED_TARJI_TUNINGS` with a new flag.
The tuning it replaces joins `RETIRED_TARJI_KNOBS`, or an old Ink Lab save that
still holds it would be taken for the listener's own and follow them to other reciters.

- **Glint brightness** scales the tint and halo together from 0–200%.
  0% removes the sheen, 100% preserves the shipped look, and 200% brightens it
  up to the renderer’s opacity limit and scales the crest's blend toward white.
  It affects the lab glow and reader glint
  (including the repeat glimmer). It leaves the green trace, detection, pulse
  timing, wash, and halo size unchanged. Undo/redo, reset, share and sample
  export include brightness. Old samples/profiles default to 100%.

- **Sensitivity** reverses the modulation-depth threshold: 0% = depth 0.25,
  100% = depth 0.01. More sensitivity accepts subtler wavering.
- **Drama** (Recording method only) keeps the reverberations a reciter makes
  a moment of: `TarjiDrama` scores each event 0–1 against the verse's own
  voice — how long the pulse lasts (40 %), how long the note it rides is held
  (35 %), and how far the voice is lifted in loudness or pitch (25 %) — and
  darkens those under the threshold. Shipped 53 %; "Any" (0) keeps every one.
  Existing stock 50 % settings adopt 53 % once in both Ink Lab and saved
  reciter profiles; custom thresholds and subsequent auditions persist.
  Imported captures retain their recorded settings. The earlier 50 % audit
  kept 79 of 342 events on 26 recordings by 13 reciters, mostly closing holds
  and long madds; that count has not been remeasured at 53 %.
  A reciter may carry his own ranges (`TarjiDramaWeights.forReciter`); Hani's
  were fitted to all his verses — see
  [tarji-detection/hani-drama.md](tarji-detection/hani-drama.md).
  The lab's capture is only part of a verse, taken from the player a little
  quieter than the recording and at another sample rate. So under Recording the
  graph shows the reader's own verdict on the whole verse with these knobs,
  laid over the capture where the two agree in loudness (`verdictOver`), never
  one of its own. Judged alone, 2:14's closing cadence lit in the lab while
  dark in the reader, and 19:29's صَبِيّٗا was plain in the lab while it lit
  there. Only when the verse's audio cannot be had is the capture judged alone.
- **Quietest voice** is a volume threshold (`Tarji.minVolume`): the voice's
  smoothed level, as a fraction of full scale, that a reverberation may open
  on. "Any" (0) is no threshold and the shipped default; held notes sit around
  7–15 %. An open event may fall to 0.7 of it before it closes, so the pulse's
  own troughs do not chop it. Saved with the reciter's profile.
- **Shortest note** is the minimum stable-note duration, 100–1,200 ms.
- **Rhythm tolerance** reverses periodicity: 0% = threshold 0.85,
  100% = threshold 0.15. More tolerance accepts uneven wavering.
- **Pulse speed** selects the accepted wavering band, 1.5–10 Hz, using two
  handles on one scale in 0.1 Hz steps. Left is slower, right faster; a wider
  band includes more rates. This tunes pulse cycles per second, not the
  reciter’s fundamental pitch or a room-echo frequency. The existing detector
  measures both loudness tremolo and pitch vibrato; the readout identifies
  whichever drives the accepted event. This replaces separate advanced rate
  limits and persists through the same reciter profile, comparison, and history.
- Under **More controls**: **Allow note slides** sets pitch drift; **Fade in**
  sets attack; **Bridge gaps** sets release.

Detector percentages are normalized slider positions, not confidence scores.
Brightness is a multiplier of the visual glint.
Re-analysis updates the graph and word without restarting audio or moving the
chosen loop. Release bridges brief detection gaps, while the real end of a
hold still uses its own fast decay.

Each detector edit replays the same PCM through the shared pure extractor and
selected detector the reader judges a verse with. Background analysis is canceled
on a new target, mode, import, or exit; a result can publish only for its
original capture, knobs and mode.
During a drag, one worker coalesces edits into the latest replay instead of
restarting a 120 ms trailing debounce on every pointer event. Completed intermediate replays update the curve during a drag; it stays
marked Updating until the worker catches the current knobs. A single ordered
worker cannot replace a newer result with an older one.
A loop replays the captured detector history, including its lead-in, so every
pass compares the same acoustic evidence rather than warming up at the loop
boundary. This is tuning feedback, not synthesis or waveform authoring.

## Detector context

The reader's detector never meets a word cold: it arrives carrying the note
held over from the previous word, its adaptive noise floor, and any false
start it has already retired. A lab replay that began at the span's 300 ms
lead started a fresh detector mid-note instead, and could accept a pulse the
reader never paints — the graph showed tarjīʿ on a word that stayed still.

So a capture keeps up to 2 s (`CAPTURE_CONTEXT_MS`, longer than the 1.3 s
analysis window) of the hops ahead of the span as `TarjiLabCapture.leadInPcm`.
`analyzeTarjiCapture` feeds them first and discards their output; the trace,
waveform, loop, and timings all still begin at the span. The context shrinks
when a long word would overrun the 12 s recording cap, and stops at the ayah's
start. Samples carry it as `leadInPcmB64`; older samples import without it
and replay cold, as before. `TarjiLabTraceTest` checks a warmed replay against
continuous playback hop for hop.

This bounded context cannot recover detector history older than 2 s or where
a reader session's 20 ms hop grid happens to fall. Marginal pulses can still
differ; the Hani 2:14 regression also tests 40 offsets of that grid.

## Playback and capture contracts

- Cold entry prepares the player before arming the probe. Capture waits for
  the target seek, clamps the tail to the actual clip duration, and restores
  playback speed and repeat mode when finished or canceled.
- `PlayerController.pause()` clears play intent even while buffering.
- Capture arm, append, and snapshot share a lock; ordinary reader playback
  skips that lock. A fresh arm cannot return PCM from the preceding capture.
- Trimming advances `firstHopMediaMs` to the first retained hop. It denotes
  that hop's **end**, matching `VoiceEnergy`'s content timestamps.
- Capture obtains this timestamp from the live source/sink presentation-clock
  mapping before restoring playback speed. An unavailable mapping reports a
  retryable capture failure; buffer capacity never supplies a guessed origin.
  The capture poll updates that clock itself, including cold Settings entry
  and chapters that the reader has not loaded.
- Preview uses a static `AudioTrack`, with the effective PCM rate derived
  from hop timestamps. `setLoopPoints(start, end, -1)` is available since API 3.
- `TarjiPreviewClock` rebases the unsigned frames-played counter onto the
  selected starting frame and wraps it inside the loop. All speeds use this
  clock; no wall-clock estimate drives slow playback. Paused scrubbing owns
  its cursor and cannot be overwritten by an old hardware counter.
- Unsupported playback speeds report failure rather than silently changing
  pitch. Exiting or backgrounding the lab cancels pending work and stops audio.
- Captures remain capped at 12 seconds; static preview buffers at 1 MB.

The hardware playback head does not measure physical Bluetooth/acoustic
latency. Device-route latency can still affect perceived alignment; verify
fine timing on the intended listening device.

## Matching a selected section

Matching slices only complete PCM hops inside the current loop. It replays the
existing detector over its full 1.5–10 Hz band with a temporary sensitivity
floor and shipped regularity gate; pitch/voicing checks remain intact. This
probe is never drawn, saved as a profile, or used for the reader glow.

The matcher counts positive crossings of the coherent, measured modulation
wave with hysteresis. This avoids using the broad-band autocorrelation's
sometimes slower multiple of the true cycle. At least two agreeing cycles,
300 ms of support, and agreement over 75% of measured cycle duration are
required. Silence, brief sections, and conflicting rhythms produce no suggestion.
The median cycle rate gets a ±15% or ±0.5 Hz margin, rounded outward to 0.1 Hz
and bounded by the supported band. Sensitivity and the other knobs remain yours
to tune; matching estimates speed rather than guaranteeing acceptance.

Matching runs off the UI thread. Changing target, capture, knobs, loop,
comparison mode, or leaving the lab cancels the request. A successful match
uses the usual undo and re-analysis path without changing playback position.

## Samples and compatibility

Export opens Android’s save picker with a suggested JSON filename. Choose
Downloads or another document location; canceling writes nothing. The
displayed settings and capture are frozen at the Export tap so a later target or knob change cannot replace
it while the picker is open. File writing runs off the UI thread, and success
or failure appears on the lab’s message line. Import also reads off the UI
thread and reports unreadable documents on the page. No storage permission
is needed.
Leaving the lab, changing words, or starting another import cancels the pending
read; a late result or failure cannot change tuning, the target, or playback.
The JSON includes reciter, ayah, word, decimated PCM (16-bit LE Base64), the
detector lead-in PCM, hop duration, media origin, loop range, displayed
detector parameters, and notes.
Imported captures retain their source reciter metadata when exported again.

Schema 2 and 3 samples still import. Their hold window becomes the loop range;
legacy labels, crests, and drawn envelopes never drive the preview. Imported
samples disable word stepping because their neighboring audio is not loaded.
Keep reproducible captures in `tools/tarji_samples/`.

## Verification

`./gradlew testDebugUnitTest` covers detector replay, sample round trips,
range manipulation, selected-section matching (volume/pitch, fast cycles,
conflicting rhythms, silence, and invalid selections), grouped undo/redo, non-mutating comparison, capture trimming, and the preview clock (nonzero starts,
seek rebasing, unsigned rollover, looping, and stalled playback).

For the experiment change, the full JVM suite passes 1,270 tests across 145
suites, and debug assembly passes. Baseline golden hashes, explicit feature
validity, synthetic cycle/spectral evidence, queued-mode rejection, recording
alignment policy and stale Lab-result checks are automated contracts. The
[four-method recording audit](../tools/tarji_samples/detector-audit.md) exercises
26 unlabeled recordings; it measures execution and JVM cost, not listener
precision/recall, live reader admission or Pixel/Bluetooth latency. Cross-reciter
labels and device listening/visual comparison remain separate work.

On device, check cold Settings entry, repeated word changes during capture,
loop/whole-capture playback, paused seeking, all three speeds, knob edits while
playing, Match on a loop and on the whole word, undo after Match, Share, undo/redo after a drag and after Reset, import, and
exit/background during capture and preview. Device verification remains
pending where the emulator System UI fails before the app can be inspected.

## Real-reciter pulse audit (2026-09-29)

`tools/tarji_samples/pulse_audit_2026-09-29.csv` records a check of all 13
catalog reciters, using the last word of 1:7 and 44:59 (26 actual EveryAyah
recordings). Each clip was cut from the committed timing span with the lab's
300 ms lead and 1 s tail, decoded to 8 kHz mono PCM, and replayed through
`analyzeTarjiCapture`. No audio fixtures are shipped with the app.

All 26 had nonzero measured modulation. Changing from shipped defaults to
hold=100 ms, depth=0.01, regularity=0.15, pitch drift=0.30, attack=50 ms changed
the accepted output in 25 clips, covering every reciter. The 0.5-second
AbdulBaset Mujawwad 44:59 clip exposed a candidate but no accepted output with
either setting. This checks graph visibility and tuning response, not detection
accuracy for every word or device-level audio latency.

## Match audit (2026-09-30)

`tools/tarji_samples/pulse_match_audit_2026-09-30.csv` replays the same 26
cached clips through the matcher with shipped pitch-drift settings. It tests
the whole word and every complete 2-second selection at 250 ms offsets.
Whole-word matching succeeds in 2 clips; 18 of 339 selected sections match,
covering 8 reciters. Other selections report unclear rather than installing a
potentially misleading range. This is a conservative suggestion tool: choose
a steady portion and adjust the speed range manually when it cannot match.
These counts verify execution and refusal behavior, not the perceptual accuracy
of the estimated rates. The short 0.5-second clip has no 2-second selection.

## Reader admission audit (2026-10-01)

`tools/tarji_samples/reader_fatiha_audit_2026-10-01.csv` decodes the cached
whole 1:7 recordings for all 13 reciters at 8 kHz and feeds the shipped detector
without resetting it at the final word. The canonical final-word span and
the word gate of the time (now `eventsOf`) then count admitted hops. This checks the reader’s additional
event-ownership and one-event rules, which the lab’s detector trace does not
apply. It is a zero-delay offline check, not a device render or acoustic-sync
measurement, and does not use a phone’s customized tuning.

All 13 detect modulation during the final word; 12 admit at least one event.
Yasser’s detected event starts before the final-word boundary and is withheld;
several other voices have later events withheld after the first one settles.
Those guards remain in place: they prevent a preceding word’s pulse and room
or consonant tails from relighting the next word. A green lab trace alone does
not prove that the reader will admit every event. Theme eligibility,
the event gate, and the wash mask also affect what appears in the reader.

The shaped-reader wash mismatch found in this investigation is fixed separately:
tint and halo travel now use the paper-cover geometry, while the full blur area
remains masked. Regression coverage checks a mid-word feather in both directions
and several halo sizes. Device visual verification remains blocked by System UI.

## Interface references

The design borrows waveform/selection proximity from
[Logic Pro’s Quick Sampler](https://www.apple.com/logic-pro/) and precise
parameter feedback from [FabFilter’s knob controls](https://www.fabfilter.com/help/one/using/knobsandswitches).
The adaptation stays within the app’s paper language: flat ink, no floating
panels or shadows, familiar icons with accessible names, and brief press motion.
Only the green result is plotted. The loop and comparison controls serve a
single listen → isolate → tweak → compare cycle; there is no preset browser,
new synthesis engine, or additional framework.
