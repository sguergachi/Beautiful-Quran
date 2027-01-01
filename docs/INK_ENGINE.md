# InkEngine

The design (and now implementation) that unifies the reader's word-by-word
visual effect without turning it into a custom text renderer.

**Status: implemented.** The decisions live in `InkPolicy.kt` and the shipped
numbers both apps use in `InkKnobs.kt`, both in
`shared/src/commonMain/kotlin/com/beautifulquran/domain/`. Android's
`app/src/main/java/com/beautifulquran/ui/reader/InkEngine.kt` extends that policy
with its live tuning; the web's `web/src/ui/reader/InkEngine.ts` calls the same
code through Kotlin/JS (`JsInk.kt`). A rule changed in `InkPolicy.kt` changes on
both; each app keeps its own renderers, easing and word lead. See
"As implemented" at the end of this document for what shipped and how the
developer-mode Ink Lab exposes the tuning live. The sections between here and
there are the original proposal, kept as the design record.

## Goal

Make the highlight look easy to polish across Arabic, English, and Arabic-only
Hafs modes while keeping the codebase thin.

The desired composition is:

```text
Focus engine      -> which ayah has the reader's attention
HighlightEngine   -> which word the reciter is on
InkEngine         -> how each word's ink should behave
Renderers         -> how each mode draws text safely
```

Each layer should return simple data to the next layer. None of the engines
should own more than one job.

## Current tension

The current system has the right major pieces:

- `FocusEngine` owns verse placement and scroll focus.
- `HighlightEngine` owns audio timing, active word lookup, repeat detection,
  and high-water state.
- Reader composables draw Arabic, English, and Arabic-only text.

The problem is that renderers also know too much about visual highlight policy:
upcoming alpha, active/recited state, repeat-chain participation, sweep timing,
secondary-line fade, and ayah mark fade are related decisions but are spread
through the reader UI.

That makes the effect harder to tune. A small polish change can require hunting
through multiple rendering paths.

## Proposed answer

Add one small reader-ui layer:

```text
app/src/main/java/com/beautifulquran/ui/reader/InkEngine.kt
```

`InkEngine` should be the single place that converts focus + highlight timing
into per-word visual behavior.

It should answer:

> Given this word, the active word, and whether this ayah is focused, how should
> the word's ink behave?

A deliberately small shape:

```kotlin
object InkEngine {
    enum class State {
        Plain,
        Upcoming,
        Active,
        Recited,
    }

    data class Word(
        val state: State,
        val repeat: Boolean,
    )

    fun word(
        position: Int,
        activeWord: ActiveWord?,
        isActiveAyah: Boolean,
        dimmed: Boolean,
    ): Word

    fun sweepMs(
        activeWord: ActiveWord?,
        playbackSpeed: Float,
    ): Int?
}
```

The exact names can change during implementation, but the shape should stay
small: one object, one word state, one word result, a few helper functions.

## Composition

### Focus engine

Owns ayah-level attention:

- focused ayah
- dimmed ayah
- programmatic scroll/follow behavior
- verse geometry and placement

It should not know about word alpha, repeat wash, or text masks.

### HighlightEngine

Owns recitation timing:

- active word lookup
- active segment duration
- repeat-aware backtracking
- high-water position
- repeat start

It should stay pure and renderer-agnostic. No Compose, no colors, no alpha, no
masking.

### InkEngine

Owns visual word policy:

- plain/upcoming/active/recited state
- whether the word participates in repeat wash
- sweep duration clamps
- shared alpha constants
- secondary gloss/transliteration fade policy
- ayah mark fade policy, if useful

It also firmly owns the *motion policy* — the tween-versus-snap rules, the
start-revealed flicker rule, repeat wash timing, feather width — because that
is where the highlight's feel actually lives. It may expose small Compose
animation helpers if that reduces reader code, but it should not become a
rendering framework.

### Renderers

Own actual text drawing:

- Arabic gloss renderer can use layered word `Text`.
- English renderer can use layered word or phrase `Text`.
- Arabic-only Hafs renderer should keep the shaped full-ayah text path and draw
  overlays/masks against that layout.

Renderers should consume `InkEngine.Word`; they should not re-derive highlight
semantics themselves.

## Options considered

### Option 1: Do nothing

Keep the current renderer-local logic.

**Pros**

- No immediate code churn.
- Existing behavior remains untouched.

**Cons**

- Polish knobs stay scattered.
- Arabic, English, and Hafs modes can drift over time.
- Reader composables keep mixing layout with highlight policy.

This is acceptable short-term, but it does not solve the tuning problem.

### Option 2: Thin InkEngine policy layer

Add `InkEngine` as a small state/policy layer between `HighlightEngine` and the
renderers.

**Pros**

- One place to tune the highlight feel.
- Keeps `HighlightEngine` pure.
- Keeps Arabic-only rendering specialized and safe.
- Low conceptual cost: `FocusEngine`, `HighlightEngine`, `InkEngine` each answer
  one question.
- Can be implemented with little code movement and little/no visual change.

**Cons**

- Adds one more named layer.
- Requires touching all reader rendering branches to pass `InkEngine.Word`.

This is the recommended approach.

### Option 3: Full InkEngine renderer

Move all animation, masking, wash drawing, and mode-specific text rendering into
one large InkEngine.

**Pros**

- Everything visually related appears to live in one place.
- The name sounds complete.

**Cons**

- Likely becomes a dense mixed-responsibility file.
- Risks hiding important Arabic-only shaping constraints.
- Encourages generic renderer abstractions that add code without improving the
  product.
- Pulls the project toward a custom text engine rabbit hole.

This is not recommended.

### Option 4: Generic renderer interface

Introduce something like `HighlightRenderer` / `InkRenderer` with separate
implementations for Arabic, English, and Hafs.

**Pros**

- Looks tidy from far away.
- Mode-specific renderers get explicit names.

**Cons**

- Adds indirection and more files.
- Does not remove the hard part: Arabic-only must draw against shaped ayah text.
- Makes simple Compose code feel framework-like.

This is not recommended unless the renderers grow much larger than they are
today.

## Recommended architecture

```text
FocusEngine
    pure / controller-backed scroll focus
    outputs ayah attention

HighlightEngine
    pure timing engine
    outputs ActiveWord timing facts

InkEngine
    reader-ui policy layer
    outputs InkEngine.Word for each word

ReaderComponents
    mode-specific layout and text drawing
    consumes InkEngine.Word

Fade.kt
    low-level draw modifiers and wash/mask primitives
```

`Fade.kt` should generally keep the draw primitives (`letterFadeIn`, shaped
bloom/mask drawing). `InkEngine` should decide what should happen; draw
modifiers should decide how to draw it.

## Implementation plan

### Step 1: Extract word ink state

Create `InkEngine.kt` and move the renderer-local word state logic into it.

Expected behavior: no visual change.

Tasks:

- Add `InkEngine.State`.
- Add `InkEngine.Word`.
- Add `InkEngine.word(...)`.
- Move active/upcoming/recited/repeat-chain derivation out of `AyahBlock`.
- Compute each ayah's word ink list once.
- Pass `InkEngine.Word` into Arabic, English, and Arabic-only branches.

### Step 2: Centralize tuning constants

Move shared visual constants and small policy functions under `InkEngine`.

Expected behavior: no intentional visual change.

Candidates:

- upcoming alpha
- full ink alpha
- min/max sweep duration
- repeat wash duration
- default repeat sweep duration
- secondary text fade
- ayah mark fade duration

Keep constants private unless another file genuinely needs them.

### Step 3: Keep drawing primitives where they belong

Leave low-level drawing in `Fade.kt` unless moving a helper clearly makes the
code shorter and easier to read.

Avoid moving all Canvas/mask code into `InkEngine.kt` just because it is
visually related.

### Step 4: Optional tests

Add JVM tests for `InkEngine.word(...)` if the extracted logic is non-trivial.

Useful cases:

- inactive ayah words are plain or upcoming according to current behavior
- active word is active
- previous words are recited
- future words are upcoming
- repeat chain marks the correct words as `repeat = true`
- high-water keeps already-recited words lit during repeat

Do not UI-test animation unless a specific regression requires it.

## Non-goals

InkEngine should not:

- replace `HighlightEngine`
- know about SQLite or timing data loading
- own scroll/focus behavior
- own Arabic shaping
- own `FlowRow` or `LazyColumn` layout
- become a custom glyph/text engine
- introduce renderer interfaces by default
- create a broad animation DSL

If implementation starts needing many files, interfaces, or renderer classes,
that is a signal to stop and simplify.

## Design principle

Unify the rule, not the renderer.

Arabic, English, and Arabic-only should share the same ink decision:

```text
Upcoming / Active / Recited / Repeat
```

But they do not need to share the same drawing mechanism. Arabic-only text has
real shaping constraints, and preserving that quality matters more than making
the code look uniformly abstract.

## Review questions

Before implementation, reviewers should answer:

1. Is `InkEngine` small enough to justify the new layer?
2. Does the proposal keep `HighlightEngine` pure?
3. Does Arabic-only keep its shaped text path?
4. Are polish knobs easier to find after this change?
5. Are we avoiding renderer interfaces and custom text-engine work until there
   is a concrete need?

If the answer to any of these is no, reduce the scope.

## As implemented

`ui/reader/InkEngine.kt` is a single object over the shared `InkPolicy`, per Option 2, with one amendment
to the proposed shape: the review found that the four-state derivation is the
easy part — the highlight's *feel* lives in the motion policy (520 ms
tween-vs-snap rules, sweep entry and residual rules, repeat wash timing, the
1.8× feather). `InkEngine` owns that policy as data, while one per-word
`InkMotion` owns its Compose runtime:

- **Pure word policy** (JVM-tested in `InkEngineTest`):
  `wordState(position, activeWord, isActiveAyah, dimmed)` (including the
  high-water rule), `inRepeatChain(position, activeWord)`, the bundled
  `word(...) → InkEngine.Word(state, repeat)`, and
  `sweepMs(activeWord, speed)`, which clamps the karaoke hold into
  `minSweepFloorMs()..maxSweepMs` (no upper cap on a verse's last word under
  **Waqf by voice**: it is only as long as it is held) — short holds scale **up** so a tiny word
  still shows a wash (`minSweepMs + highlightLeadMs`; `minSweepMs` ships at
  260 ms, since a 140 ms floor filled a short word's gloss in too quickly), which is why the wash
  can outlive `Active` (see the sweep lifecycle below). The highlight lead
  already starts word ink early; that early budget lengthens short and wasl
  washes instead of leaving idle full ink before the voice.
- **Pure tajweed policy**: `pacing(arabic, activeWord, isAyahFinal, prev)`
  returns the `TajweedPacing.Curve` for the active word or null for the plain
  sweep; `connection(prevArabic, arabic)` resolves the cross-word wasl rule
  without accelerating the donor word;
  `pacedFeather()` is the paced word's edge width. Repeat ink captures that
  same curve and feather, but its live clock is the raw spoken dwell from
  `repeatDwellMs` with no visual minimum; `repeatSweepMs` is only the fallback
  when no active timing clock exists. All gated on `Tuning.tajweedPacing` — see
  [TAJWEED_PACING.md](TAJWEED_PACING.md).
- **`glinting(state)`** — the first-gloss glint rule:
  Active words wear the white-gold sheen (including seek/replay and
  repeat events), which then dissolves back to plain recited ink over
  `Tuning.glintFadeMs` (1 s). The glint is theme-gated by
  `QuranAccents.glintInk` (null = off; Nightfall and Royal Green)
  and rides the active letter or repeat wash — same progress, same feather —
  as a tinted overlay (`letterFadeIn` on word units, `ColorReveal` on shaped
  lines). Android adds a restrained white-gold halo outside those glyph
  outlines; web uses two glyph-shaped layers: a lightly blurred outline and a
  restrained luminous ink core. Both grow with the wash, peak as the word
  forms, and recede with the glint. The sheen stays legible against dark pages
  without becoming a hard or whole-word glow, adding no new motion—only a
  warm light that cools as the ink dries.
  Tarjīʿ modulates only that glint layer: the signed vocal envelope maps once
  from trough to crest. Its sign must not be folded with `abs`, which would
  double the visual frequency and brighten the quiet half of the vibration.
  The base/repeat wash position is never part of this modulation.
  [GLIMMER.md](GLIMMER.md) is the canonical cross-platform rendering,
  tuning, and visual-verification specification.
- **Stream wait**: while the spinner is up, the whole page — the recited tail,
  the due verse and the opening basmalah included — waits under Upcoming paper
  (`StreamWaitRelease` decides when it lifts). The *wait is the
  buffering itself*, not a question of whether anything has been spoken
  (user rule): the recited tail from before a pause or an earlier seek stays
  lit only while playback goes on — the moment the download holds the voice,
  it goes under the paper like the rest. Mid-recitation stalls and
  item-boundary joins dim the lit words exactly as a fresh play does. The
  fade is one synchronized action the moment buffering begins (no engage
  delay), and releases with the voice. Only a stall that comes within 10 s of
  the last one (a starving stream) keeps the cover for 700 ms of carried voice,
  so its brief ready windows cannot strobe the page between download bursts.
  Every seek buffers for a moment too; holding after those hid the first word's
  ink on Back, replays and each lap of a repeated section.
  Web parity: `data-stream-wait` CSS covers in `styles.css`.
  Android word-play and midpoint skips are explicit exceptions: the sought verse keeps its
  continuous recited prefix, including during the buffer and release hold.
  `WordTapInk` publishes the same immediate target for word tiles and book
  pages, waits for a matching poll, then retains that origin within the
  acknowledged verse, reciter and requested place (`positionIntentId`). A
  later play, seek or automatic verse repeat cannot inherit it. MediaController
  can report the immediate seek and its session acknowledgement as separate
  ink generations; the same landing within the same request rebases the
  prefix onto the new generation. A different landing still releases it.
  Playback enters 80 ms before a tapped word (`wordEntryMs`), because the
  decoder's first samples after a seek are lost. A poll
  on a word begun just after it acknowledges the tap too: the ink's lead can
  outrun a short word, which no poll then names.
  The tapped word still waits for its own media clock;
  words after it retain the ordinary Upcoming treatment.
  A poll with no word (a timing gap, or the end of a verse) keeps the latest
  word heard, never the original tap: falling back to the tap made the tapped
  word active again at a verse's end, so the part heard after it faded about
  a second before the prefix. Once the heard word was the verse's last, the
  tap lets go and the whole verse fades together, like any other.
  In Scroll, other verses above and below fade from the start request,
  including during a word tap's own loading. Their ink, secondary text and
  marks share the chrome's 520 ms Material ease-in-out fade on Android and
  web. Existing default Ink Lab fades migrate to that duration; custom
  auditions persist. The verse just recited, fading back as the next begins,
  takes 850 ms (`INK_DEPARTURE_MS`, the same pace as a rewind's evaporation)
  on Android; the web still uses 520 ms there. Scroll ignores a stale fade-led
  focus during that wait. Mushaf keeps earlier visible verses inked on the
  current page, including preceding chapters sharing the leaf. Arabic and
  English leaves cover later verses while the current verse carries the wash
  and retains its ink through its closing hold and silent tail. Outgoing wet
  ink keeps its drying clocks over the completed ink. A seek keeps earlier
  verses inked, covers later ones, and waits for the selected verse's new
  generation. Manually browsed leaves keep their ordinary resting ink.
  Web uses the same cumulative page policy in `mushafInk` and starts Scroll's
  `data-reciting` recess with the word request, before audio becomes ready.
  `WordInkPublication` writes that target synchronously before issuing the
  player command; it does not wait for a `combine` collector while playback
  can already recess the page. `InkEngine` treats the saved tap position as
  a minimum completed prefix even if the acknowledged display clock is
  temporarily earlier. Those words complete any old residual wash and lift
  their lyric alpha immediately. Natural handoffs still finish their own
  soft residuals, and genuine repeats can lay orange over that full base.
  Long-verse midpoint fast forward publishes through this same path before
  issuing the seek: every skipped word receives its base ink immediately,
  without triggering glimmer on the skipped prefix. Only the landing word
  starts a new wash and glimmer. Its provisional clock uses the exact
  midpoint occurrence, including when that word was spoken earlier too.
  Web needs no seed: its seek publishes the landing word, and so the whole
  prefix, in the same tick. Only the stream-wait exception is shared.
  Confirmation gets two uninterrupted seconds after buffering clears; a
  download or another buffer burst cannot consume that grace and erase the
  prefix just as the voice arrives. An unconfirmed seek still expires after
  that ready period.
- **Basmalah preface**: `prefaceState(isActive, dimmed)` /
  `prefaceWashProgress(positionMs, durationMs, segments)` for the surah-header
  basmalah VectorDrawable (Active during the Al-Fatihah 1:1 lead-in clip, with
  an RTL `letterFadeIn` wash; Upcoming while recessed; Plain at rest; `dimmed`
  beats `isActive` so the stream wait covers the preface too). With the
  clip's word `segments` the wash is locked to the voice by
  [`BasmalahWash`](../shared/src/commonMain/kotlin/com/beautifulquran/domain/BasmalahWash.kt):
  each of the four words owns the **band of artwork its glyphs cover** (the
  composition is not proportional to time — the elongated sīn gives بِسۡمِ over
  half the width for a ~0.5 s syllable) and is paced inside that band by
  tajweed, including the madd ʿāriḍ of the closing ٱلرَّحِيمِ, which is over
  half the clip. `prefaceRampProgress` is the fallback when those timings are
  missing or are not the plain four words: the old clip-clock ramp settling at
  `PREFACE_WASH_SETTLE_FRACTION`. The web runs the same code.
- **Preface feather** (`prefaceFeather()` / `BasmalahWash.MAX_FEATHER`): the
  wash gradient runs one feather *ahead* of its solid front, so with the
  verse-word feather (1.6× the **word**) a four-word-wide artwork was faintly
  inked end to end by 38 % of the clip — the wash read as a crossfade and looked
  finished while the reciter was still on ٱللَّهِ. The preface caps `washFeather`
  so the far end is first touched exactly as ٱلرَّحِيمِ begins; the Ink Lab can
  still sharpen it, never widen past that.
- **The closing word ends with the clip** (`BasmalahWash.settleMs` /
  `onRowClock`), not with its own mark, because **late ink beats early ink**: a
  wash that completes while the reciter is still sustaining ٱلرَّحِيمِ reads as
  broken, one that finishes into the file's closing silence reads as calm. Rows
  that stop marking early (Minshawi by 185 ms, then As-Sudais, Ash-Shuraym and
  Alafasy by 150 ms) extend into the clip — capped at the closer's own marked
  length so a long tail of room tone cannot make the ink crawl. A row that ends
  *after* its MP3 (Hani Ar-Rifai overruns by 945 ms) is fitted inside the
  measured duration, keeping its onset. Measured settle: +11 to +711 ms after the
  voice, never before it.
- **`InkEngine.Tuning`**: every feel knob in one data class — upcoming alpha,
  ink/mark fade durations, recess, sweep clamps, repeat sweep/fade-out and
  repeat ink strength, glint tint, glitter time, halo strength/blur, wash
  feather, sweep easing, and tajweed pacing. `InkEngine.tuning` is
  snapshot-backed (`mutableStateOf`), so release builds read constants while
  the Ink Lab can retune a live session.
- **Sync knobs, deliberately outside `Tuning`**: `highlightLeadMs` (default 240),
  `fadeLeadMs` (default 500), `scrollLeadMs` (default 100 — the camera's own
  lead, deliberately separate from the ink's; see `FocusEngine.playbackFocusTarget`)
  and `outputLatencyOverrideMs` (null = use Media3’s presentation clock;
  a manual value adds wall-time delay, scaled to media time by playback speed). These move *when* things fire rather than how the ink feels, so they
  stay out of the data class that **Copy values** transcribes — but they persist
  with it via `InkLabStore`. Schema 4 brings saved scroll leads to 100 ms once,
  preserving the other knobs; later scroll-lead auditions persist normally.
  `fadeLeadMs` is how far the ayah focus/recess target
  runs ahead of the audio; a nonzero Ink Lab `highlightLeadMs` advances word ink
  only. Both start
  from the same latency-corrected heard position, a contract enforced in
  `ReaderViewModel`; the highlight lead is suppressed during encoded silence
  before the first word — see
  [OUTPUT_LATENCY.md](OUTPUT_LATENCY.md). The lead prepares ink only: scrolling
  follows the actual Media3 ayah boundary, so the next verse does not move into
  focus before it is heard. A word tap waits for that boundary to name the
  tapped ayah before homing — the previous item must not steal the camera
  during the seek. `focusEngineEnabled` is a session-only lab freeze
  and is never persisted.
- **One motion lifecycle, two paint adapters.** `AyahBlock` derives the ayah's
  `InkEngine.Word` list once (the single `InkEngine.word(...)` call site), then
  builds one aligned `InkMotion` per word. `InkMotion` exclusively owns base
  sweep entry/residual, wasl handoff, repeat sweep + independent release,
  captured
  feather/pacing, lyric alpha, and glint dry-down. The render branches receive
  those motions as paint-only inputs: `HighlightLayeredText` adapts them to the
  Arabic + gloss word layers, while `addShapedInkMotionBlooms` adapts the same
  motion to the continuous English paragraph and shaped Hafs ayah. No renderer
  creates an `Animatable`, `SideEffect`, ordered gate, or word-motion lifecycle.
  The two shaped modes still keep independent text construction because their
  typography differs; only their motion-to-bloom adapter is shared.
- **Scroll handoff (every theme).** The shaped Arabic/English cover moves on
  one clock: `recessMs` is `CHROME_RECEDE_MS`, so every verse leaving full ink
  — the page at rest when play begins, and the verse giving up the lyric line
  as the wash advances (at `INK_DEPARTURE_MS`) — eases its paper cover back over
  the dry ink instead of snapping every word to Upcoming. This was Paper-only
  until Nightfall and Royal Green were seen snapping the outgoing verse. A verse that has only ever waited, or that
  mounts during playback, keeps the Upcoming floor from its first frame
  (no-full-ink-flash guard), and the outgoing verse keeps that floor under ink
  it never read. "Never read" is tracked per word (`WordLitMemory`): an unread
  word's letter sweep idles at 1.0, so the sweep cannot say it. When back
  restarts a verse, the stream wait dims it while the active word is empty, and
  without that memory its unread words took the recess from full ink — the
  whole verse lit for a moment and dissolved. Without the paper ink (Nightfall,
  Royal Green), a read word turning unread releases its own cover to the floor
  over `INK_DEPARTURE_MS` (`InkCoverRelease`), the counterpart of Paper's
  departure clock: otherwise back dropped the inked words to the floor, threw
  them back to full ink as the verse's handoff began, then faded them. Layered
  gloss already makes the same handoff through its draw-phase word-alpha tween.
- **Mushaf progression is page-local.** The leaf carrying the voice begins
  beneath the Upcoming paper cover; its active word uses the same motion pack
  as the scrolling reader, completed ayahs retain full ink, and later ayahs use
  a motionless recess pack. Back retains full ink before the selected verse,
  including while paused before its first word; the selected verse and those
  after it still wait for the wash. Between word polls, Media3's playing verse
  supplies the ink frontier ahead of fade-led focus. A missing or stale focus
  used to re-cover completed or outgoing verses, or uncover future verses at a
  repeat, so the first-word cover gate still holds the incoming verse until its
  timing arrives. The first-word gate remembers the heard
  playback generation, so a seek or repeat of the same verse waits anew;
  an optimistic tap seed cannot establish that the new voice has arrived.
  Web publishes its ink activation even with no active word and applies the
  same generation rule. Reproducible timing, ownership and page-cut checks
  are recorded in [ENGLISH_ALIGNMENT_COVERAGE.md](ENGLISH_ALIGNMENT_COVERAGE.md).
  English ownership also reads the loaded words' vocalized QAC lemmas. Shared
  phrase cards retain their lexical heads; equal repeated heads can cross
  clauses when their Arabic lemma is identical. Heads can also cross
  print order. Unclaimed shared-phrase text stays before the following Arabic
  anchor, so a resolved subject cannot strand a preceding verb in that next
  word. Different meanings keep the
  sentence guard. Scoped gloss variants and reciprocal adjacent head cues
  preserve noun/verb ownership. Recovering a head missing from a grammatical
  card also requires the actual Arabic word to corroborate the lemma.
  Latin accent folding affects matching keys, preserving printed glyphs.
  “Clear evidence/evidences” stays with its single source meaning (24:1
  bayyināt: word 7); distinct literal adjective and noun cards retain their
  separate owners. Bayyina/mubīn heads resolve repeated “clear” phrases.
  An unclaimed grammar tail stays with its closing sentence between adjacent
  Arabic anchors: 24:4 “ever after” finishes together on word 16. Explicit
  matches and earlier owners remain intact; unmatched content is not absorbed.
  A literal grammar-only gloss outranks sentence closure; ambiguous copies
  keep their existing contextual owner (23:83 “before”).
  A gendered offender expanded as a woman/man recognizes its source card
  only when no literal gender or printed offender head competes. This keeps
  the opening phrase of 24:2 active on Arabic word 1. Its expanded offender
  description travels with that head; flog/lash cues keep the action separate
  from the later lashes noun.
  Full semantic certification requires a separate reviewed
  reference; timing/frame counts do not supply those labels.
  Voice ownership and follow retain the last heard word's
  location through the silent tail, so a carried verse does not jump back to
  its opening leaf when the live word becomes null. That location is released
  on a playlist change or a new seek/repeat generation; the wash still reads
  only the live word. A tap can pin the wash's activation to its optimistic
  seed; location retention checks the heard word's original playback generation
  instead. Media3 publishes the verse and discontinuity generation together,
  so the next verse never briefly inherits the outgoing verse's opening leaf.
  Finishing a carried verse, its silent tail, and the next verse beginning on
  the same leaf must all name that leaf; there is no turn back to the completed
  verse's opening leaf. Word-to-leaf lookup uses the same English alignment for
  follow, voice ownership, and tap-hold release, including when the animated
  Back/Next transport is present. A delayed follow turn rechecks the playlist
  ayah and seek/repeat generation after its font wait, and is discarded if a
  word arrives during that wait.
  A leaf reached by hand stays fully readable, even
  while playback continues elsewhere. A leaf follow is about to turn onto
  waits under Upcoming paper *before* the paper moves, so the turn never
  reveals a finished page; once the voice arrives the usual wash fills it.
  Catch-up must not rewind onto the spoken leaf during that wait — the last
  word is still being said, and pulling back is the bounce of next, previous,
  next again.
  Only the current pager leaf owns a tap;
  a hold then blocks auto-follow (including the last-word lead turn) until the
  seek's word is on that leaf, so a slow seek cannot yank the paper to the
  verse that was playing before the tap. On a carried English verse, arrival
  uses the word's aligned progress through the verse, just as voice ownership
  does. Checking only the verse's opening leaf left the tail leaf held after
  the seek arrived: the final null word then re-covered the completed verse
  and rebuilt its entry fade at the next verse. The tapped leaf itself waits
  under Upcoming paper until that word arrives — a dialed page is fully inked, and
  without the cover the wash has nothing to fill. The tapped ayah is Active as
  soon as the word is known, even before the pager names the leaf, so the
  letter wash is not stuck under a blanket Upcoming cover. The seed is not
  treated as voice arrival — that dropped the cover and swapped the pack off
  Active, disposing its captured wash. The UI activation remains pinned for
  that tapped word; V2 separately tracks the actual player generation and
  acknowledges the provisional window without inventing voice arrival.
  The Active pack belongs to the leaf that has the word, not to
  `pageOwnsVoice` / `waitingForVoice`: those both drop at play-start and
  the `when` that swaps packs disposes its motion history, which read as the
  wash running for a beat then vanishing.
  The chapter-opening
  basmalah is part of
  that sequence: tapping it starts its own wash before the first ayah. At the
  playlist handoff, the first ayah stays Upcoming until its first word timing
  arrives; Media3 advancing the item a poll tick earlier must never flash the
  whole ayah full before its wash. QCF words read the current pack through one
  cached state so every word sees its entry mask immediately. If a newly
  published Active pack reaches an older recess-only modifier before
  recomposition attaches the wash, that modifier holds Upcoming alpha for the
  topology-transition frame. The new Active pack begins with that same recess
  cover and eases it away, so the ayah and its number fade into selection
  instead of popping; future words remain at Upcoming ink and the active word
  retains its directional wash.
- Every **highlight** duration, alpha and easing still comes from
  `InkEngine.tuning` — no literal ink-tuning values remain. Motion outside the
  word highlight stays local (for example the block fade while a verse is being
  annotated); those values are not `Tuning`'s job.
- **Draw primitives stayed in `ui/theme/Fade.kt`** per Step 3; the feather and
  the reveal fraction became parameters (`letterFadeIn` / `shapedWordBloom` take
  `feather`; `letterFadeIn` and `ShapedWordBloom.ColorReveal` take
  `revealFraction`, which the wasl prefix uses to stop the mask short) so the
  theme layer stays independent of the reader package. `shapedWordBloom` runs its
  whole bloom list in the draw phase, so what each bloom kind may derive there is
  a performance contract, not a style preference — see
  [PERFORMANCE.md](PERFORMANCE.md#1-draw-phase-only-animations-zero-recomposition-fades).
  Unread covers (`UpcomingDim` / `InkReveal`) punch the glyph layer (`DstOut`)
  so the wash reveals the paper already there — the page, or a gather stain —
  instead of painting a cream rectangle of page colour over it.

### The gloss fades on its own clock

The gloss and transliteration under a word do not ride the Arabic wash's
curve. `sweepEasing` is right for a moving edge, but faded as one block its
held-back opening and steep middle read as the English snapping dark: Minshawi
5:11 ٱللَّهِ sat near resting ink for 0.6 s, then went from 36% to full in its
last 0.75 s, with a stall where its short-word lead handed over. The gloss now
runs `InkEngine.glossFade` (smoothstep, peak slope 1.5) on the word's own media
window, gated like the wash but with no tajweed letter map:

- **Even in perceived ink.** The eye reads a fade by ratio: 27% → 35% looks
  as big a step as 77% → 100%. A straight opacity blend therefore put most of
  the visible change in the first moments, while the line was still faint, so
  `glossFadeAlpha` interpolates the logarithm of the opacity instead. Ink Lab →
  Sweep → *Gloss ease-in* (`Tuning.glossEaseIn`, a power on time before the
  smoothstep; 1 ships) holds the opening back further for auditioning.
- **One fade across a lead.** A word led in over its predecessor's tail
  (`ShortWordLead`) starts its gloss then: `WaslPrefix.glossShare` is the lead's
  `share` of the whole fade, the upcoming word's gloss runs the fade up to that
  share, and the active word continues from it (`MediaEntry.glossStart`). A wasl
  bloom (`glossShare` 0) still lifts the gloss to the bloom's edge.
- **A minimum length.** The fade takes at least `Tuning.glossFadeMinMs` (1 s,
  Ink Lab → Sweep → *Gloss fade min ms*) of wall time, lead included
  (`InkEngine.glossMinWordMs` → `HighlightWashWindow.glossMinMs`). The Arabic
  keeps its own window; the gloss clock (`glossProgressAt`) counts voiced time
  (a pause the silence gate finds holds it, like the Arabic) and, once the voice
  stops, plain time, over the voiced length or the minimum. So a short word's
  gloss keeps settling for a moment after its Arabic, even into a breath. The
  residual is released only when both are done (`HighlightWash.settled`).

- **Through every handoff.** An upcoming word has no wash of its own, so
  during a lead or wasl bloom its gloss follows the carry-in
  (`WaslPrefix.glossProgress`); once active it picks up where that left it
  (`WaslPrefix.glossEntry`: the lead's share, or the point on the fade a wasl
  bloom's edge reached).
- **Not past the verse.** The verse's last word gets no minimum: the next
  verse's first frame ends its window, and a gloss still settling there would
  snap to full.

English Scroll's verse clock bypasses all of this: there the clock is the
English.

On web the same clock is `WashClock.glossProgressAt` and
`InkEngine.glossFade`; it runs in both languages, since web has no English
verse clock.

### The ease-in is gentle

An unpaced word's wash runs on `InkEngine.sweepEasing`, a cubic Bézier. It used
to open at (0.30, 0.24), a slope of 0.8: nearly linear, so a word like ٱللَّهِ
went from dim to filled within a few frames and, with its glow riding the same
progress, pulled the eye. It now ships at (0.55, 0.00, 0.75, 0.90), a true
ease-in: the first 30% of the word's time inks about 10% of it (was 29%), half
the time about 30% (was 51%), and the word still finishes on time, the middle
running quicker (peak slope 1.7, was 1.1). The short-word lead
(`ShortWordLead.reach`) is read off the same curve, so a short next word is led
in more gently too (about 9% at the handoff). Ink Lab → Sweep exposes the four
control points; a saved Lab snapshot keeps its own. Fade-outs (glint dissolve,
repeat release, wet-ink drying) use `InkEngine.releaseEasing`, the old curve, not
this one.
Web has the same curve, floor and feather (`InkEngine.ts` `sweepEase`,
`INK_RELEASE` for fade-outs). Its English Scroll has no verse clock, so its
words keep the old near-linear curve: easing each word in would stop the
reading pace at every word.

### Clock corrections are slewed, not snapped

`HighlightSync.sample` re-reads the player every 33 ms. In steady playback the
read lands within a millisecond of where the projection expected it; once in a
while it is a hundred or two milliseconds off (an audio-clock hiccup, a late
callback). Re-anchoring to that read made the ink hold and then pop: a +120 ms
read froze about 14 display frames at 120 Hz and then moved 129 ms in one,
where a normal frame is about 8. Past the opening settle, a read within 250 ms
of the projection now keeps the projection continuous and changes only its
speed (`HighlightSyncState.rate`, at most ±25%, closing the gap over about a
quarter second for the usual small gap; a 200 ms gap takes about 0.8 s at the
cap). A real seek never gets here: every Media3 position jump bumps `clockRevision`
(`PlaybackPositionEvents.clockId`), which re-anchors hard. A bigger gap is a
resume or a source jump and keeps the hard re-anchor and ink floor. `HighlightCalibration.smoothCorrections` turns it off;
Settings → Developer → **Smooth ink clock** drives it for A/B listening.
Pinned by `HighlightSyncTest` ("a one-poll audio clock glitch…").
Web does the same in `HighlightSync.ts`. It samples the player every frame, not
every 33 ms, so its projection keeps the fraction of a millisecond that Android
drops; dropped at every frame it would trail the voice by several.

### The sweep lifecycle

HighlightEngine V2 owns speech time. `rememberInkMotions` remains the single
motion owner for scroll and mushaf, delegating to `HighlightMediaMotions`.
What it is fed is shared too: `rememberAyahWordWash` (`AyahInkMotions.kt`)
derives the active word's sweep, tajweed pacing, wasl carry and short-word
lead for both `AyahBlock` and `rememberAyahInkPack`, its decisions in pure
functions pinned by `AyahWordWashTest`. English Scroll differs only in lending
no short-word lead.
`HighlightWash.transition` captures an occurrence window; drawing projects the
shared `HighlightTimeline` through that window. The replaced speech-time
`Animatable` owners (`rememberLetterSweep` and `rememberRepeatWash`) are gone.

- Active entry captures duration, tajweed curve, feather, and wasl carry once.
  Mid-word tuning cannot replay the wash. The visual floor is converted from
  wall milliseconds to media duration at entry speed; English Scroll also
  bounds it by the voiced end at a pause, below.
- Active→Recited retains that word's independent residual window; Upcoming or
  Plain abandons it. Pauses and buffering freeze residuals as well as active ink.
  Speed changes alter the shared media clock instead of restarting animation.
- A tap is provisional until a matching player generation arrives. Its first
  draw is zero, without waiting for an effect to snap an idle animation down.
  If another tap skips past an unconfirmed target, that target becomes fully
  recited with the rest of the prefix; a provisional zero is never retained
  as a spoken residual.
- A consecutive same-word repeat starts another orange occurrence. Base ink
  remains laid; orange waits for the base edge. Repeats never form a queue.
- English predecessor gating preserves a continuous prefix while each window
  stays anchored to speech, so short words cannot accumulate queued delay.
  English Scroll reads one smoothed verse clock (docs/ENGLISH_PACING.md), which also decides its active word (`EnglishScrollPerformance`), instead of each word's window
  (`EnglishScrollClock`; docs/TAJWEED_PACING.md, "English follows the tempo"),
  and English reading leads the voice by `englishLeadMs`. Without timings it
  falls back to each word's tempo over the whole hold. Otherwise it uses the hold-duration window, including the
  first-pass minimum and maximum, so through connected speech each word's
  reveal runs right up to the next onset and the ink flows word to word. Where
  the reciter pauses — a media gap of at least `ENGLISH_PAUSE_MS` (150 ms)
  between the occurrence's positive `spokenMs` and the next onset — the reveal
  finishes at the voiced end instead and completed ink holds through the
  silence; the onset stays fixed. Timed words are bimodal: 96% leave under
  20 ms between them and pauses mostly run past a second. Finishing every word
  up to 100 ms early (the earlier policy) stopped the ink at each word.
  Missing or zero voiced metadata keeps the hold.
  `EnglishRevealTiming` applies the policy before the shared window converts
  speed once. Android and web use the same policy. Paper ink consumes that
  progress; its one-letter lead stays inside each printed word. English leaf
  semantic windows and Arabic pacing retain their existing policies.
- Completed residuals stop observing frame updates at the next word boundary.
  Repeat completion is observed as a structurally compared Boolean; frame
  progress itself is read in drawing, avoiding frame-driven composition.

**Even pace across Arabic words: three rules.** All answer the same
complaint: the wash should keep the reciter's pace from word to word, never
dash through part of a word. The first and last were tuned by ear on a Pixel 10
against Alafasy, November 2026; the second was measured, January 2027.

- **Paced words ease their opening in** (`TajweedPacing.Curve.forWash` →
  `openingRamp`). Centring a tajweed hold inside the soft edge shifted every
  interior breakpoint forward by half a feather, but kept the origin at 0. A
  wasl-entry word (3:7 `فَيَتَّبِعُونَ`, 1.92 s) therefore leapt ~30 % in ~100 ms
  and parked. The opening is now a straight ramp from the origin, no slower than
  the plain sweep, that rejoins the curve by 30 % of the word. Longer words get
  a longer opening fade. Details in docs/TAJWEED_PACING.md, "Opening ramp".
- **A long plain word shows its ink as its voice arrives**
  (`InkPolicy.washOpening`). The wash's first third is a toe too faint to see
  (`unseenShare`), and the ink's lead over the voice covers it. But the toe is a
  share of the word and the lead is a fixed 240 ms, so past about 0.7 s the
  first letter showed late: half a second in a 2 s word, for 22 % of plain words
  more than 0.3 s. The clock now passes the toe within the lead and runs evenly
  from there. Shorter words are untouched, every word still ends where it did,
  and a word already led in (wasl, short-word lead) only hurries what is left.
  Paced words have their opening ramp instead, and ink held for a rewind or on a
  verse's first word already skips the toe (`openShare`). Measured against the
  letters two recitation models hear (18 voices), the median error over all
  letters falls at every length. Bending the whole curve instead inked the first
  letter a little sooner but finished the last ones up to 0.6 s early.
- **Short words bloom at the reciter's letter pace, on time borrowed from
  the word before** (`InkEngine.tempoSweepMs` → `shortWordLead` →
  `visualSweepMs`). Each letter blooms over a fixed share of its word's sweep,
  the feather. So a letter's fade time was proportional to its *word's*
  length, not the voice's. In 3:8 `بَعۡدَ إِذۡ هَدَيۡتَنَا` (579 / 503 / 1208 ms, an
  even ~200–250 ms a letter), `إِذۡ` inked each letter in ~310 ms against
  `هَدَيۡتَنَا`'s ~740 ms, and read as a dart.
  - **The target.** A word of fewer than `Tuning.tempoSweepLetters` (3)
    voiced letters (`TajweedPacing.voicedLetters`) wants a wash of 3 × its
    own duration ÷ voiced letters, at most `MAX_TEMPO_STRETCH` (2×).
  - **Where the time comes from.** A first cut stretched the short word's
    wash past its own end. Its fade was graceful but trailed the voice; the
    user heard it slightly out of sync. So the extra time is now *borrowed*
    from the end of the previous word (`ShortWordLead`):
    - the previous word's wash finishes `borrowMs` early, so it doesn't
      linger on its last letter;
    - the short word starts washing during that tail, on its own eased
      curve, through the same `WaslPrefix` hand-off as a wasl carry-in;
    - the short word then continues from the reached edge (`reach`) and
      finishes when the reciter does.
  - **How much is borrowed.** Whatever the target asks, capped at
    `MAX_LEAD_SHARE` (35 %) of the previous word. 3:8: `بَعۡدَ` lends 202 ms
    (579 → 377 ms visual); `إِذۡ` starts 202 ms early and still ends at its
    503 ms boundary. The next word's hold comes from
    `HighlightEngine.ActiveInfo.nextHoldMs` → `ActiveWord.nextDurationMs`.
  - **No lead** when the previous word is a repeat, either word is
    tajweed-paced (holds are laid out in voiced time), the pair is a wasl
    connection (that carry-in already pre-inks the opening), the word was
    tap-seeded, or the borrow is under `MIN_LEAD_MS`. A short word with
    nothing to borrow from — a verse's first word — falls back to the
    trailing stretch.
  - **Visual only.** The wasl carry-in window and the lead window read the
    voiced `sweepMs`. Paper's next-word lead-in (`InkMotion.paperAhead`)
    scales by `voicedStretch`, which is below 1 for a lending word.
  - **Tap-started playback.** A carry-in (lead or wasl) continues only across
    a natural handoff (`carriedFromPrevious`). That normally means the two
    words share `ActiveWord.activation`, and a seek bumps it. But a word tap
    pins only the tapped word's activation (`WordTapInk.resolve`). So inside
    a tap chain, a shared media generation (`playbackActivation`) also counts.
    Otherwise Hani 3:8 played from `رَبَّنَا` re-started the led-in `لَا` from
    nothing at handoff: on, off, back on. Web has no tap pinning.
  - **The glimmer** (`glintProgress`) rides the word's own clock
    (`LetterSweep.ownProgress`), not the carried-in edge. It blooms with the
    word instead of snapping over pre-inked letters at handoff; this also
    applies to wasl-carried words.
  - English is never stretched or led. Ink Lab → Sweep → **Tempo floor
    letters** (0 = off). Mirrored on web (`useWordWash`: `shortWordLead`,
    `WordMotionRegistry.led`).

Wasl still uses `waslWashProgress` / `waslContinuationStart` /
`continuedSweepProgress`, the same captured feather, and the reached handoff
edge. Its clock is now the outgoing occurrence's media window. `LetterSweep`
also exposes `plainProgress` without the Arabic letter map or wasl carry;
English never claims an Arabic held letter as its own pacing.

**English leaf pacing.** `EnglishWashClock` reads the same calibrated V2
media frame as Arabic. There is no second audio anchor. Pause and buffering
freeze it; speed, seeks, reciter ownership and timing replacement retain the
shared frame contract.

Published translation uses one steady reading clock through each safe forward
verse. `EnglishPhrase` still closes reliable content anchors into reordered
ranges, while semantic taps, holds and repeat labels stay in the alignment.
These ranges partition geometry; they no longer give every word a separate
velocity or stop at an Arabic owner's end. The user clarified on October 25
that connected speech should carry constant paced movement.

The later clarification prioritizes the finish of a reliable literal word
match. `EnglishReadingPace` joins compatible printed word ends to that source
word's voiced end, preferring 100 **media** ms earlier where feasible (100 wall
ms at 1x, 50 at 2x). Its monotone cubic keeps a positive shared velocity at
interior joins rather than easing every word to rest. Literal provenance comes
from the existing verified owner before spans coalesce; synonyms, grammar,
translator additions and partial printed tokens cannot establish a deadline.
The last printed endpoint of an expanded source unit is considered once.

The warp is identity through full rendered word units in reordered phrases and
the protected terminal residual, including punctuation. An exact word inside
those regions cannot force earlier English through a rush. Ordering, gate,
quiet and velocity conflicts get one retry at the available voiced end, then
an explicit rejection. A heuristic admission range of .25–4 times the current
per-verse pace excludes near-stalls and bursts; this bound does not certify
perceptual steadiness. No admitted anchors leaves the current reading clock
unchanged. See the [word-finish report](quality-reviews/ENGLISH_WORD_FINISHES_2026-10-25.md).

`EnglishReadingFlow` sums the union of **all** source segments in the run,
including owners swallowed by the English order, then subtracts the normalized,
clipped measured quiet once. Its cumulative audible fraction passes through
the cached word-finish warp, then into visible character slots.
`EnglishReadingExtent` gives whitespace
zero travel time; the next word still begins at zero progress. This removes a
glyph-free dwell without changing the printed spacing or audio endpoints. The
extent is disabled when the source has whitespace that the leaf normalizes;
that case retains the continuous character projection and records
`normalized_spacing`. Source gaps and measured silence hold the exact fractional edge reached
at their start, including inside an inversion; neither punctuation nor a word
boundary snaps that edge. Resuming continues at the same rate. The existing
first-voice gate and terminal fence bound the run. No live integrator or extra
calibration is involved.

`EnglishReadingWindow` projects this same clock into each geometry span.
Printed finish times, material cooling and follow invert the shared mapping.
The inverse reverses extent, pace and audible clock in that order.
Inverse targets are quantized to integer media milliseconds before choosing a
pause's earliest finish or latest start. Rounded endpoints are diagnostics and
must never re-anchor or clip the default runtime projection.

Word-card English (`phrases == null`) retains its actual linear legacy windows,
including the pause before the next owner. Ambiguous source partitions retain
the complete legacy occurrence bands (`sourceOverlapFallbacks`). Verses with
backward/same-word source repeats read the steady clock over their forward
speech only; a repeated stretch is quiet to the first pass, which holds there
(ENGLISH_PACING.md §10).
Zero audible time or unusable source windows have explicit reading-flow fallback
reasons. The 24:1 repeat and 24:2 terminal-tail/carried-cut guards remain.

Measured quiet comes from the native silence engine: the pauses `EnglishPauses`
pins from the verse's own MP3, plus each Murattal reciter's ۞-verse table
(Hani's: every verse; assets/silence, built by tools/build_silence.py with the same engine and rules),
attached by actual audio ayah and reciter to `EnglishWashClock`.
This is limited pause evidence, not a claim that timing segments detect every
acoustic stop. See the [steady-reading report](quality-reviews/ENGLISH_READING_FLOW_2026-10-25.md).

The published steady-reading path also gives its fallback cover a feather three
printed letters wide (`englishCreepFeather`; one letter read as a side wipe on
the glow themes) instead of the generic whole-word feather. Its
zero-progress unread floor and word-local soft entry remain. The Paper shader's
lead-entry field is unchanged; matching edge width does not make their material
kinetics identical. Cards, Scroll and occurrence fallback verses keep their
existing covers. The [visible-transition report](quality-reviews/ENGLISH_TRANSLATION_TRANSITIONS_2026-10-25.md)
records the same-layout comparison and its sampling limits.

The renderer and carried-leaf follow consume the same cached whole-verse plan.
`EnglishLeafVerse.fragmentWashProgress` projects its edge through exact letter
anchors; page cuts do not restart the clock. Base covers and paper material use
the same printed-word progress. Freshness follows each printed exposure window
rather than the phrase's first Arabic motion; settled words keep cooling across
pause/resume. First-pass glimmer follows the presentation edge and its ending
motion's dry-down, while semantic repeat tint stays clipped to the laid prefix.
A generation-scoped cosmetic 850 ms departure releases untouched old words on
a mid-phrase rewind, including a seek within the same Arabic word. It does not
change the audio clock. The existing prefix on entry still rises through seek
recess; newly washed words remain laid.

Follow previews 500 ms at the current playback speed using this same plan.
Re-says locate their semantic word rather than the retained forward prefix.
The earlier `washSpans` projection remains a legacy occurrence fallback and
ownership diagnostic; its no-late-meaning assertion does not certify the new
readable presentation's word timing.

**Short wasl donors** (`مَن يَشْرِى`, `مِن رَّبِّكُم`, …) need a **speed
ceiling** on that early bloom so the next opening does not race: details and
constants in
[TAJWEED_PACING.md — Short wasl donors](TAJWEED_PACING.md#short-wasl-donors--speed-ceiling).
Long donors are capped too: `Tuning.waslHandoff` limits pre-activation ink so
a wrapped connection such as `بِمَعۡرُوفٖۚ → وَلَا` cannot present the next
line's opening fully formed. Ink Lab exposes it as **Wasl pre-ink**.

### Ink Lab

Developer mode (triple-tap the Settings logo) adds a playbar toggle that opens
or closes the inline Ink Lab controls (`ui/reader/InkLabPanel.kt`) in place of
the reciter name. Its tabs, sliders and actions expand the measured playbar,
so the reading column clears the taller bar automatically. The panel is bound
directly to `InkEngine.tuning`: upcoming ink, fade timings, sweep clamps,
repeat timings, **Repeat ink** strength, the experimental **Rewind wash**
before a far repeat ([REPEAT_HIGHLIGHTING.md](REPEAT_HIGHLIGHTING.md#the-rewind-wash-experiment-android)), the fresh-ink **Glitter time**,
**Glint tint**, **Halo strength**, and **Halo blur** controls, wash feather,
and the experimental tajweed hold (see
[TAJWEED_PACING.md](TAJWEED_PACING.md)). There are enough knobs now that the
panel is split into **Ink / Sweep / Repeat / Tajweed / Tarjīʿ / Guide / Sync**
tabs —
quiet ink names with a hairline under the live one, no tab-bar chrome. Guide
exposes the contextual lesson's body edge, feather width, fade softness,
progressive-blur radius/strength, vellum grain, and vertical taper. Each guide
supplies a spotlight plus a body angle/distance; the GPU field keeps that
lesson contour independent from a localized contour behind the untouched-paper
action. The bottom action row
holds **Reset**, **Copy values**, and a session-only **Focus** freeze
(`InkEngine.focusEngineEnabled`) that parks playback auto-home and word-band
follow so the page can be panned while auditioning ink; it is not part of
`Tuning` and Reset does not touch it. Lab numbers (Tuning + Highlight knobs)
persist on device via `InkLabStore` across process restarts so multi-session
auditioning keeps the last dial positions; **Reset** clears the store and
restores shipped defaults (so future default changes apply cleanly). Focus
is never persisted. **Copy values** still puts a paste-ready
`InkEngine.Tuning(…)` constructor plus the contextual guide profile on the
clipboard (and Logcat tag `InkLab`) so tuned values can be promoted into their
shipped defaults (`InkKnobs.kt` for the ones the web shares). Every
slider uses a **log track** (equal thumb travel ≈ equal ratios when the range
starts above zero; more precision near the floor when it includes zero) so
small values stay fine-grained while large ends stay reachable. Slider
meanings, defaults, ranges, and the halo artifact stress check are documented
in [GLIMMER.md](GLIMMER.md#ink-lab-controls).

The **Ink** tab starts with the Paper ink appearance controls: Paper ink and
Flowing ink switches, pooling, reflection, Arabic lead fade, and
**Dry-down ms**. Dry-down edits the same persisted `glintFadeMs` as Sweep's
Glitter time, so it also adjusts glimmer decay. English keeps its fixed
one-letter preview. These controls reuse the existing tuning, persistence,
Copy values and Reset paths. Pooling defaults to 0.28, including a one-time
migration from the previous stock 0.25; custom values remain. The Softness
control and saved setting are retired. Pacing is unchanged.
