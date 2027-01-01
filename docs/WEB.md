# Web port — plan

Plan for a full web implementation of Beautiful Quran: the same three pure
engines (Focus, Highlight, Ink), the same paper metaphor, and the same
performance bar as the Android app. This document is the working spec for
implementation; it does not change Android behavior.

**Status: implemented (v1) + hosted.** The `web/` package ships the three pure
engines with Vitest parity, WASM SQLite over a web core derived from the
committed `quran.db`, lazy per-reciter timing corpora,
paper-stack UI (Bookmarks / Home / Reader / Settings), cold-start entrance cover (closed
mushaf + isti'adha text fade-in), directional ink wash, focus follow, bookmarks, root
viewer, and a PWA shell. **The Mushaf view is experimental and off in both
apps:** developer settings offers it, and a stored choice of it is honoured,
only in developer mode (`normalizeSettings` on web; `withDeveloperOnlyMushaf`
on Android). What this document says of the Mushaf applies there.
It is public at
[`/app/`](https://beautiful-quran.sguergachi.workers.dev/app/), served by
Cloudflare beside the product page, which does not link to it. See
`web/README.md` for run instructions. The sections
below remain the design record and quality bar.

The current data layer mirrors Android: the seven independent voices use
packaged lazy timing corpora; six QF voices load complete reviewed timing views
from the authenticated Worker into separate IndexedDB resources. Timing copies
refresh after six days and survive provider outages, with explicit withdrawal
and shared QF revocation purging their prepared reader state. Separately,
authenticated Quran Foundation word/QCF fields live in a separate IndexedDB
cache with six-day revalidation, a seven-day hard freshness limit, and
automatic retry when the browser comes back online.
Developer Mode exposes that cache's state, refresh/expiry times, and API calls.

The reader also treats its focused ayah as a keyboard cursor: Up/Down move one
ayah, Page Up/Down move five, Home/End reach chapter bounds, Space toggles
playback, `/` opens in-surah search, and `B` toggles the focused bookmark.
Shortcuts yield to native controls, editable fields, overlays, and modifier
chords.

---

Runtime synchronization uses **HighlightEngine V2**, with the same sanitized
sample/transport fixtures as Android. The browser adapter distinguishes play
intent from actual advancement and supplies explicit seek/loop revisions.
`highlightTimeline` feeds DOM mask callbacks without React frame state. See
[the runtime contract and validation limits](HIGHLIGHT_ENGINE_V2_CONTRACT.md).

## 1. One-sentence goal

Ship a browser app that feels like the Android reader: one sheet of paper,
words written onto the page in time with the reciter, butter-smooth scroll
and ink — offline-first, no accounts or client secrets, with only a narrow
optional timing-content backend.

## 2. What already exists (do not reinvent)

| Layer | Android source of truth | Web starting point |
|---|---|---|
| Highlight timing | `domain/HighlightEngine.kt` + `HighlightEngineTest` | Same Kotlin via `@bq/shared`; thin wrapper in `web/src/shared/` |
| Focus / scroll | `ui/reader/focus/FocusEngine.kt` + `ReaderFocusController` | Mirrored under `web/src/ui/reader/focus/`; DOM controller stays platform-specific |
| Ink policy | `shared/…/domain/InkPolicy.kt` + `InkEngineTest` | Same Kotlin; `web/src/ui/reader/InkEngine.ts` adds the web's tuning and easing. Render policy stays outside the engine |
| Draw primitives | `ui/theme/Fade.kt` (`letterFadeIn`, `shapedWordBloom`, `inkSmootherstep`) | Port math; web uses the same smootherstep mask wash (soft faded edge — never hard peels) |
| Marketing ink demo | `docs/ink-fade.js`, `docs/reveal.js` | **Prototype only** — whole-word opacity, not product-grade directional wash |
| Data | `data/quran.db` (committed) | Timing-free derived core via WASM SQLite + lazy reciter corpora |
| Design law | `docs/DESIGN.md` | Identical rules on web |
| Perf law | `docs/PERFORMANCE.md` | Same frame-budget mindset |

The marketing site’s opacity wash is explicitly a fallback that works on
mobile browsers. The product web reader must implement the real
smootherstep directional wash (and the Arabic-only shaped bloom), not ship
the marketing compromise as the highlight.

## 3. Architecture (mirror Android)

```text
tools/build_db.py  ──►  quran.db  (canonical Android asset)
                              │ web/scripts/sync-data.mjs
web/                          ▼ core DB + per-reciter timing JSON
  domain/          HighlightEngine / HighlightSync + domain policy
  data/            WASM SQLite + typed queries + separate IndexedDB word/QCF cache
  playback/        Gapless-5 (default) / dual-`<audio>` fallback + Media Session + Cache API LRU
                   (Gapless-5 is patched to report the audio's clock: web/patches/)
  ui/reader/       InkEngine + focus engine/controller + reader state policy
  ui/theme/        shared fade math; DOM masks remain render adapters
  render/          mode-specific word drawing (gloss / English / Arabic-only)
```

Same composition as Android:

```text
FocusEngine      → which ayah has attention / how to scroll it
HighlightEngine  → which word the reciter is on (+ repeat / high-water)
InkEngine        → how each word’s ink should behave (state, sweep, tuning)
Renderers        → how each mode draws text safely
```

**Invariant:** the three engines stay pure (no DOM, no React). Sync
correctness and focus math live in unit tests that can run in Node without
a browser. Controllers and renderers are the only DOM-touching layers.

## 4. Stack recommendation

| Choice | Decision | Why |
|---|---|---|
| Language | TypeScript (strict) | 1:1 port of Kotlin types; shared test cases |
| Bundler | Vite | Fast, simple, good for PWA + WASM |
| UI | React 19 | Familiar; fine if we keep animation off the React tree (see §7) |
| State | Small hand-rolled stores (or Zustand) | Match “no Hilt / no Nav” — no Redux |
| Data | `sql.js` over a derived core DB + lazy timing JSON | Same canonical pipeline; startup does not carry every reciter |
| Audio | `<audio>` + Media Session API + Cache API | Offline-first stream/cache like Media3 |
| Virtualization | Custom or `@tanstack/react-virtual` | Surah lists + ayah lists must virtualize |
| Fonts | Bundle Hafs + EB Garamond + Cormorant from `app/src/main/res/font/` | No Google Fonts dependency for scripture |
| Tests | Vitest for engines; Playwright smoke for reader | Engines = JVM parity; UI = few critical paths |
| Hosting | Static assets on the Cloudflare Worker that serves the content facade | One origin; PWA shell/DB/audio remain offline; facade URL is a build-time public variable |

**Rejected for v1:** Next.js/SSR (no SEO need for a reader PWA), Room-like
ORMs, a custom glyph text engine, QCF V2 page fonts (103 MB split archives —
Android path is still evolving; web stays on Unicode Hafs).

## 5. Engine ports (Phase 0 — foundation)

### 5.1 `HighlightEngine` (pure)

Port exactly:

- `activeIndex` binary search (karaoke hold across gaps)
- `activeWord` / `activeSegment` / `activeInfo`
- `PreparedTimings` with precomputed `maxBefore` / `repeatStart`
- `ActiveInfo` fields: `position`, `startMs`, `endMs`, `isRepeat`, `highWater`, `repeatStart`

Both apps run the same Kotlin; Vitest replays JVM-generated fixtures through the
web build (`web/src/shared/__fixtures__/parity.json`).

### 5.2 `FocusEngine` (pure)

Port exactly:

- Adaptive `anchorOffsetPx`, `placement`, `readingLinePx`, `glideDeltaPx`
- `planJump` / `jumpDurationMs` / `homeScrollStep` / `shouldTeleport`
- `readoutPosition` + all geometry types (`TargetGeometry`, `JumpPlan`, …)
- Chapter-top basmalah: `playbackFocusTarget` / `CHAPTER_TOP_FOCUS_AYAH` (0)
  maps to a dedicated basmalah block above ayah 1 (same adaptive anchor /
  placement path as any short verse — not the taller surah header)

Acceptance: every case in `FocusEngineTest` ports. DOM controller is
separate (`web/src/ui/reader/focus/ReaderFocusController.ts` — sole writer to the
reader `scrollTop`, using Motion `animate` + cached content-space geometry +
`homeScrollStep` with Material FastOutSlowIn `[0.4, 0, 0.2, 1]` — the same
curve as Android `FastOutSlowInEasing`; resolves ayah 0 to the
`.basmalah-block` above ayah 1 on preface chapters). Glide frames read only
`scrollTop` (no per-frame `getBoundingClientRect`). Recitation-follow,
selector jumps, return-to-ayah, and tall-verse word keep-in-view all go
through it. Verse advances and tall-verse line follow both use continuous
`homeScrollStep` re-aiming (never an instant `scrollTop` snap) so the next
verse and the next line glide smoothly. Word-band math lives in pure
`wordBandDeltaPx`. Non-active ayahs recess only while a reciting session is
live (`isPlaying || isBuffering` on this surah) via `.scroll[data-reciting]`
and one paper veil per inactive ayah — at rest every ayah is Plain. While the
stream download holds the voice, `data-stream-wait` (a debounce on
`isBuffering`, releasing with the voice, or 700 ms into it when the stream
keeps running dry (`StreamWaitRelease`) — no spoken-word anchor, no engage delay; same rule
as Android's stream-wait effect in `ReaderScreen.kt`) covers the *whole* page under the same paper,
recited tail and basmalah included: the wait is the buffering itself, and the
page wakes when the buffer carries the voice again. A word tap's own seek stays
out of that cover (`WordTapVoiceWait`): it keeps the tap's ordinary recitation
look until the transport actually advances past the seek, not merely until its
seek command or new ink generation is published. Play/pause must not React-reconcile the whole surah.
JS-driven washes / ribbons / entrance use the `motion` package
(`web/src/ui/motion/easing.ts` for shared Android curves). Active ink is the
smootherstep directional mask wash (soft faded edge — product fidelity).

Progressive reader mounting must materialize a selector/search target before
the DOM controller measures it. Far jumps re-window tightly around the target;
the controller then anchors on the page above the player bar (the web's bar
lies over the scroller; Android's list ends where its bar begins) and reads the
target verse live on every glide frame. A missing target must never be treated
as a successful focus.

**Camera (Android parity):** the page follows `scrollAyah`, the playing verse
advanced `SCROLL_LEAD_MS` (100 ms) before its last word ends, not the ink's
500 ms `activeAyah`. A verse is homed once: pause, play and seeks within it do
not re-home. While the voice plays, every word is kept `132px` clear of the
player bar (bottom only), and Play or Return inside a long verse goes straight
to its word.

**Follow pause (Android parity):** lyric follow is paused only by a vertical
hand drag past touch-slop or a wheel gesture (`followGesture.ts`) — never by
`scroll` events from FocusEngine or `keepWordInView`. A finger is watched
through touch events: the browser cancels its pointer as soon as it pans.
Programmatic verse advances (including the scroll-lead bump and the real
media-item join) must
keep the active target anchored without clearing `followEnabled`.

**Word tap → start there:** tapping a word calls `playFromWord` /
`seekToWordAndPlay` with that word's timing `startMs` (no basmalah preface),
matching Android `onWordClick` → `playFromWord`, except that Android enters
80 ms earlier (`wordEntryMs`) to cover what its decoder loses after a seek.

**Rail jump → Play starts there:** committing an ayah on the selector rail
(Android `requestedJumpAyah`) updates the session `openAyah` anchor, seeks the
loaded playlist to that ayah when the surah is already parked, and keeps a
pending-jump latch until focus + seek settle. The reader Play button uses
`selectedPlaybackAyah` + `playLoadedFromAyah` when that latch is set so
playback does not resume the chapter-opening clip left by `openSurah` /
`loadSurah`. Continue Listening (`settings.lastSurah` / `lastAyah`) only
updates when a verse is actually recited — not on open, scroll, or rail jump.

There is no separate Continue Reading place, matching Android: the settled
scroll verse or Mushaf leaf is kept only for the session (the verse link and
the return page) and never persisted. Chapters shows its one green-ribbon
Continue pill only for the last-heard place, and shows none before any
listening. A Mushaf turn reports its settled verse to in-chapter search; the
loaded listening chapter stays identified on the transport when it differs
from the paper.
An explicitly opened verse is kept when it is on either facing leaf, so a link
to 2:255 remains 2:255 rather than becoming the first verse on that printed page.
Scroll likewise keeps an explicit opening, search or rail/keyboard target until
manual scrolling or playback; a short chapter's tail readout cannot rewrite its link.

**Verse links and history.** `#2:255` opens that exact verse paused, including
a cold start. The route validates both chapter and verse against the catalog;
`#lab` remains the ornaments route. Explicit chapter/bookmark/search opens push
a history entry; settled scroll and leaf movement replace the current entry,
so listening does not fill Back with word or verse ticks. Browser Back/Forward
opens reading targets paused. Gather one verse to **Copy verse link**; a failed
clipboard write leaves its address selected in an inline field on the share ribbon.
A paused listening highlight cannot override a newly linked Mushaf reading target.

### 5.3 `InkEngine` (pure policy)

Port exactly:

- `State` { Plain, Upcoming, Active, Recited }
- `word` / `wordState` / `inRepeatChain` / `sweepMs` / `prefaceState`
- `glinting(state) = state == Active` (Android parity). The old constant-false
  `startRevealed` gate is gone on both sides.
- `Tuning` defaults (upcoming alpha 0.2661, ink/mark/recess fade 400 ms, sweep clamps, feather 1.6, easing CPs)

Acceptance: `InkEngineTest` parity. Optional Ink Lab later (session-only
tuning, same as Android).

### 5.4 Fade math

Port from `Fade.kt`:

- `inkSmootherstep`
- `inkWashAlpha`
- Feather / profile-stop constants used by the wash

Renderers consume these; they do not re-derive curves.

## 6. Data & audio

### 6.1 Database

- Derive the timing-free web `quran.db` and reciter corpora from the same
  canonical `data/quran.db` during every dev/production build.
- First visit: download once → cache in Cache API or OPFS; subsequent loads
  are local.
- Queries mirror `QuranRepository`: surah list, surah content (ayahs + words),
  morphology for root viewer, plus a cached selected-reciter timing corpus.
- At startup, all 114 chapters progressively materialize into the repository
  cache, one chapter per browser idle slice (the last-read chapter first).
  This keeps the main-thread sql.js work from freezing the cover or paper
  peel. Timings remain lazy and hydrate after the reader's first frame.
- **Do not** add data-repair logic in the web app (Android invariant #2).
- Generated timing corpora include every voice; nothing is downloaded from the
  timing endpoint, which stays up only for older Android installs and web tabs.
  Alignment and review stay in Python.

### 6.2 Audio

- Same everyayah URLs / reciter slugs as Android `Reciter`.
- Playlist model: one clip per ayah (+ basmalah preface where applicable).
- **Locked phones:** phones and tablets (`needsLockScreenAudio`) recite through
  a media element at every speed; Web Audio does not outlive a locked screen.
  iOS also closes the audio session once the element reaches its natural end or
  falls quiet, and then refuses `play()` until the page is opened. So on iOS the
  one element loops every clip and is moved on 50 ms before its end (a loop seen
  in `seeking` counts as the end), asks to play in the same task it changes
  clips, and loops a silent WAV (`holdSilence`) through the pause between
  verses, a verse still downloading, and the turn to the next chapter. With the
  screen locked it plays the copy already fetched, and asks for a verse that
  will not download again for three minutes. Do not replace any of these with a
  plain pause or `ended`: it works until the phone is locked.
- **Speed / pitch:** on computers at 1×, Gapless-5 (when preferred) joins verses seamlessly.
  At 0.75× / 1.25× / 1.5× the player uses the media-element path with
  `preservesPitch` so the reciter's voice stays natural (Gapless-5 Web Audio
  rate-change always pitch-shifts). Pause mid-ayah resumes from the same
  position on both transports (no `gotoTrack` restart).
  A swap loads the Gapless-5 chunk first, while the old transport plays on, and
  reads speed, pause, place, chapter and reciter only after that wait: a copy
  taken before it once put 1× audio under a 1.25× button. The parked transport's
  late events are ignored, and one Gapless-5 instance is kept for the session
  because the library never frees one.
- **Starting inside a verse** is part of starting it (`playIndex`'s `startMs`),
  never a seek after the voice is heard. Gapless-5 drops a position given while
  a track loads, so `Gapless5Backend` holds the start, silent, until the track
  sounds. A suspended AudioContext pauses.
- **Word-level start:** `PlayerController.seekToWordAndPlay(ayah, positionMs)`
  seeks within the loaded clip (or rebuilds from that ayah) and plays —
  used by word taps. Mid-ayah starts never prepend the basmalah lead-in.
- Poll `currentTime` on `requestAnimationFrame` while playing; publish
  `ActiveWord` only on change (`distinctUntilChanged` equivalent). Stop the
  ticker on pause.
- **Prefetch / buffering (Android parity):** `AudioPrefetcher` read-aheads the
  next ~8 ayahs into a dedicated Cache API store (`beautiful-quran-audio-v1`)
  with parallel fetches (concurrency 3) and in-memory blob URLs; pinned blobs
  for the playhead window are never LRU-evicted mid-join. Desktop browsers keep
  a standby `<audio>` loaded from a **blob**. iOS instead keeps one persistent
  media element and changes its original HTTPS source at verse joins; this
  follows WebKit's single-stream constraint and avoids its fragile blob-media
  promotion path. `MediaElementTransport` owns those element identities and
  drops stale events from a retired desktop element; `JoinCoordinator` owns
  standby preparation, audible bounds, promotion, and cancellable fades.
  `PlayerController` remains the public policy/state facade and exposes
  `isBuffering` so the play button
  can show the join. A playback-clock watchdog remains as a last-resort guard
  for iOS Safari's silent freeze mode (no `waiting` / `stalled` event).
  EveryAyah MP3s include reciter-dependent encoded quiet at both edges (often
  hundreds of milliseconds, occasionally close to a second). The player
  decodes only the warm current/next clips and detects their audible RMS bounds.
  At a join, the outgoing padded tail receives a short equal-power fade-out;
  the next clip begins at its padded audible start with the complementary
  fade-in. The envelope preserves the reciter's release instead of hard-cutting
  it, without stacking two files' padding into a perceptible pause.
  Failed/unsupported analysis falls back to the ordinary `ended` path.
  The play control shows a spinner while fetching / underrunning. `isPlaying`
  flips on play intent (before canplay) so chrome recess starts on the tap.
  Whole-surah warm runs when the connection is not data-saver / slow-2g. It
  writes to the Cache API only, stops for a verse join and picks up where it
  left off, and is dropped when another chapter opens. Soft caps: ~40 blob URLs
  in memory, ~200 Cache API entries, counting what earlier sessions left.
  A 200 that is a web page (captive portal) is never kept as a verse, and a
  clip the browser cannot decode is dropped and fetched once more. A verse whose
  file takes over 4 s to arrive streams instead.
- **Repeat Back grace:** for 2 s after a repeat turns over, Back returns to the
  verse it turned from (`repeatBackGrace.ts`, Android `RepeatBackGrace.kt`).
- **Reciter change** while reciting carries on from the same verse in the new
  voice and keeps a repeat range, as on Android.
- Media Session metadata + play/pause/seek actions for lock-screen / OS
  controls where the browser allows.

### 6.3 Settings / bookmarks

- `localStorage` (or IndexedDB) for settings and bookmarks — never write into
  `quran.db`.
- **Ribbon tip (web).** On touch screens and windows narrower than 720px the
  idle swallowtail is always drawn at 0.4 alpha, as on Android. On wide
  windows with a hovering pointer it stays hidden until the verse is hovered
  (or the ribbon is keyboard-focused). Click the tip to unfurl and bookmark.
  Saved verses always show the full ribbon at rest.
- A saved verse also uses that same ribbon component on Chapters. It is part of
  the scrollable chapter document, running from Search to the final chapter
  entry; a newly added mark replays its unfurl when Chapters returns. Tapping
  it, or swiping right on Chapters, slides the searchable Bookmarks sheet in
  from the left above Home.
- The Bookmarks sheet is a single compact bilingual concordance, capped at
  36 rem and aligned to the Android 560 dp composition. A 44 px ribbon lane
  plus 8 px gap defines the 52 px text spine for chapter headings, verse copy,
  references, confirmations, and disclosure actions. Arabic, English, and
  Western references remain separate elements so bidi order is explicit.
- Each chapter previews five bookmarks. A local green action reveals or
  collapses the rest; search bypasses the preview and displays every match.
  Unmarking swaps the fixed-height reference line for an inline confirmation,
  focuses Keep, and reserves ruby for the existing ribbon component.
- **Pinned chapters** mirror Android (`docs/DESIGN.md`, "Pinned chapters"):
  `pinnedSurahIds` in settings; a PINNED flag over a square-cut band in
  `--green-wash`, the Continue pill's green; pinned chapters move out of
  the list.
  Hold-to-pin, as Android: a click opens the chapter; held, the row
  soaks with wet green ink (`--accent` at 30%) as an even `opacity` fill
  (550 ms linear after 150 ms of settle), and full toggles the pin. Rows
  keep one key per chapter (`chapter-N`), and a FLIP reflow
  (`reflowDeltas`, 420 ms) slides every moved row from where it stood; the
  moved row travels above the rest on its own paper while its wet ink
  dries off (`data-drying`, 650 ms). Lifting early drains it
  (180 ms). A release within 300 ms is the tap that opens; movement over
  the slop (10 px) or leaving the row cancels, and a cancelled hold never
  becomes a click. Only the primary pointer holds. A keyboard cannot hold,
  so the context-menu event (right click, Mac Ctrl+click, Context Menu key,
  Shift+F10) and Shift+Enter toggle the pin outright, and the row announces
  `Hold, or Shift+Enter, to pin`; a touch or pen long-press's own
  `contextmenu` is ignored (the hold owns it, and it can arrive after the
  row has moved). Under reduced motion the tint steps on at 150 ms instead
  of deepening; the pin still lands at 700 ms. While searching, results
  list pinned chapters in place, so rows are only a click. The band is
  painted out to the sheet's edges past the list's measure (`border-image`
  outset; the Chapters scroller hides horizontal overflow). After a pin from
  deep in the list, keyboard focus stays in view on the row that took the
  moved one's place.
  Pure decisions live in `ui/home/pinnedChapters.ts`; the row is
  `ui/home/ChapterRow.tsx`.
  Web rows carry no place ribbon and the Continue pill never docks, so the
  place-row rule has nothing to move here. The pinning lesson is Android-only
  for now.

## 7. Performance bar (non-negotiable)

Translate `docs/PERFORMANCE.md` into web terms:

1. **Paint-phase ink.** Letter wash progress is read in `requestAnimationFrame`
   / CSS custom properties / Canvas — **not** by React re-rendering every
   frame. React commits only on word/ayah *boundaries* (~2–3×/s).
2. **One ayah wakes.** Active-word subscription is scoped per ayah block
   (selector / memo / store slice). Scrolling must not re-render the whole
   surah. **Play/pause recess** toggles `.scroll[data-reciting]` and fades
   **one paper veil per inactive ayah** (`.ayah-recess-veil`) — not per-word
   cover opacity — so play does not schedule hundreds of transitions.
3. **Virtualized lists.** Sliding mount window (~12 before / 18 after); long
   surahs never fully mount.
4. **Edge fades without offscreen masks.** Prefer solid paper-color gradient
   overlays (same trick as Android) over `mask-image` on the whole list.
5. **Cheap ticker.** `requestAnimationFrame` while playing → derive word →
   emit only on change; **stop on pause** (no idle 250 ms wakeups). Target
   display refresh (≥60 fps) for position → ink.
6. **Instant transport.** Pause releases recess in the same tick (hold only
   while `isPlaying || isBuffering` for ayah joins). Pause works mid-buffer.
   Play intent flips `isPlaying` before `canplay`. Focus glide is deferred one
   frame so the icon + CSS recess paint first.
7. **Content-bearing peel.** Startup progressively materializes all chapter
   text during idle slices; `openSurah` commits cached content and the paper
   slide in one state change. There is no intermediate reader-loading sheet.
   Audio and the selected reciter's timing corpus hydrate after the first reader frame. A new
   chapter gets fresh focus-controller and rail geometry, initialized at its
   target ayah, so stale dial state cannot move during the peel.
   Long surahs first mount a tight ayah window with scroll padding. Expansion
   waits until the 360 ms peel is complete, then mounts only 12 ayahs per idle
   slice so spacer replacement cannot move the rail during navigation;
   parked reader sheets use `content-visibility: hidden`. Same-surah reopen
   peels without remount. Sheet glide is ~360ms so the transition is visible.
8. **Measure on mid-tier mobile Chrome/Safari**, not only desktop. Target:
   scroll and ink at display refresh with no layout thrash during wash.

If a technique forces React to re-render per frame, it is wrong — fix the
technique.

## 8. Rendering modes

| Mode | Approach | Hard constraint |
|---|---|---|
| Arabic + gloss | Per-word spans; Arabic glyphs stay full opaque ink with paper-cover bloom (`WordUnit` / `ink-paper-cover`); gloss/translit use `secondaryAlpha` | Timed word-by-word ink; **never** CSS opacity / glyph alpha on Arabic (overlapping marks look dirty) |
| English lyric | Directional `letterFadeIn` via `runLetterWash` + Upcoming floor | Same timings as Arabic; soft faded edge required; masked layers retain inline bleed for serif overhangs |
| Gloss / translit under Arabic | Whole-word opacity via `secondaryAlpha` (tracks sweep; never letter-reveal) | Same as Android `InkMotion.secondaryAlpha` |
| Arabic-only (Hafs) | Per-word full-ink glyphs + paper-cover bloom (`HafsWord`) | No per-glyph style runs that break joining; no neighbour bleed; upcoming = opaque paper cover, not alpha |

Product rule from `DESIGN.md` / `CONNECTED_ARABIC_RENDERING.md`: a renderer
may change *mechanism* to protect shaping, but must not degrade to static
color, whole-ayah highlight, or non-animated state change.

**v1 priority:** gloss + English first (prove engines + sync + paper UI).
Arabic script (gloss `WordUnit` and Arabic-only `HafsWord`) keeps glyphs at
full opaque ink and dims via a paper cover (`paperCoverMaskImage`) — same wash
curve as English, without glyph alpha (semi-transparent Hafs marks look dirty
at stroke intersections). A single shaped paragraph with Range/Canvas clipping
remains a later polish if joining artifacts appear.

On a Mushaf leaf a word's box is one em tall (the line's leading is 1) and
Hafs inks 0.39 em below it, more with a mark under a tail, so the cover's
ordinary bleed left those tails at full ink under a waiting word. There the
cover runs the whole height of its line and the line clips it
(`.mushaf-line .ink-paper-cover`), as Android's cover takes its line's
bounds and never reaches the lines above and below.

Repeat orange wash: second overlay on the same wash curve; dissolve when
the repeat chain releases (`InkEngine` + `REPEAT_HIGHLIGHTING.md`).

Fresh-ink glint (Nightfall + Royal Green) follows the word's wash and dries
over `glintFadeMs` after handoff. Arabic tints its single authoritative glyph;
English uses a masked tint twin. An outline-only halo has Android's tight
bloom, 5 px halo and warm 22.5 px veil. Acoustic tarjīʿ comes from worker-side
8 kHz PCM analysis: AM/FM cycle admission, held-note lifecycle, recording
noise calibration, per-reciter drama and one-event/one-word ownership. The
pulse is measured from PCM at hop centres, while gain and event identity use
hop ends. Light uses the 139 ms smoothing filter with speed-aware phase
compensation, linear-light tint and gamma-correct glow alpha. Pausing dries
wet ink without spending the word's event gate; unavailable analysis leaves
still ink. There is no free-running sine fallback.

`useWordWash` and `useRepeatWash` share the lifecycle between Hafs and word
blocks. The former retains a short residual only into Recited, carries a wasl
prefix into the next activation, and waits for English predecessors. Repeat
orange follows each live word's measured dwell and paced feather; residuals
finish concurrently, and a seek's already-spoken chain is complete immediately.
This matches Android's newer audio-bound repeat policy rather than the older
position-queued orange wash. JVM-generated numeric fixtures and the optional
`web/scripts/check-ink-browser.mjs` check cover the port.
`WordMotionProvider` supplies the shared wash registry directly; the obsolete
repeat queue and its unused context were removed in the
[legacy/test audit](quality-reviews/LEGACY_TEST_AUDIT_2026-10-17.md).

#### GPU word ink

Where the browser has WebGL2, a scrolling chapter's words (Arabic, the English
of English-only reading, and the basmalah) are drawn by the GPU **all the
time**, unread, read or being said. Nothing passes between two painters as the
ink arrives, so nothing can move. The page's text stays in place, unseen, for
layout, taps and screen readers. In a Mushaf leaf only the words the voice is
at are the GPU's, and they return to the page once dry.

While the voice is at a word it wears Android's own inks: wet [Paper
ink](PAPER_INK.md) on Paper, [Light ink](LIGHT_INK.md) on Nightfall and Royal
Green. At rest it is the glyph's plain coverage under a small shader of the
web's own (`PLAIN` in `inkGl.ts`), which also paints the repeat's orange, the
search hit's breath, and the wash of a word whose ink is still being built.
Without WebGL2, or while the context is lost, everything above this section
is the fallback. All of it lives in `web/src/render/ink/`.

- **One source.** `scripts/agsl.mjs` turns Android's two `ink.agsl` files into
  GLSL ES 3.00 at build time and stops the build at anything it cannot
  translate. The ink fields, the tuning, the deposits and the light's pass are
  `:shared` Kotlin (`ui/theme/paperink`, `ui/theme/lightink`). Change the look
  there, never here.
- **The hooks keep the time.** `useWordWash`, `useRepeatWash` and the glint
  write where the ink stands into the word's `WordClock`; `inkStage` reads it
  once a frame. There is no second clock. The English book has one painter for
  a verse (`englishLeafInk`), which feeds the same clocks.
- **One WebGL canvas for the page**, off screen: browsers allow few contexts.
  Each word copies its picture into its own small 2D canvas, which scrolls
  with the word. A chapter's words are held while within half a screen of the
  reader (`inkStage.hold`), placed a few milliseconds' worth to a frame. Fields
  are built in a worker: four words ahead of the voice and the opening of the
  next verse, so the hand-off never meets cold ink. On Nightfall the faded
  unread ink floor sits a little higher (`0.45` rather than `0.2661`) so unread
  words stay visible against the charcoal sheet.
- **No word waits for its ink.** Until the fields are built a word is washed in
  its plain letters, and one more than 12% washed by then finishes that way. A
  lost context, a font still loading, a word broken over two lines, a leaf's
  word with a quiet bracket, or an English word with a 1 in it (its figure
  comes from a font feature a canvas cannot ask for) stays with the page.
- **The same pixels.** The canvas has a word exactly where the page does, which
  a leaf needs to take it over and hand it back unseen. The browser paints a contained box
  from the nearest whole *device* pixel and sets baselines on one; `inkCapture`
  does the same. On a leaf's widened lines the match is to half a device pixel
  sideways, no better.
- **Check it** with `web/scripts/check-word-ink-browser.mjs`: it fails on a
  word that lies anywhere but on the page's glyph.

#### The voice

What the reciter's voice does to the ink comes from Android's own engine, run
in a worker. A verse's MP3 goes in; its pauses and its light come out.

1. `playback/tarjiSignal.ts` hands the bytes of the playing verse and the next
   to `playback/voiceWorker.ts` before they are said.
2. `native/quiet` (C, built to `playback/quiet.wasm`) reads the loudness, and on
   Nightfall and Royal Green the pitch too. Nothing is decoded to sound: about
   2–5 ms a verse for the pauses, 15–35 ms with the voice. Paper asks for the
   pauses only.
3. `:shared` Kotlin does the rest: `VerseLoudness` finds the pauses, `VoiceJudge`
   the tarjīʿ with the reciter's own tuning, and `lightGraph` a word's light.
4. `render/spokenWord.ts` looks that light up on the clock the ink runs on, once
   a frame. Light Ink gets the voice's climb and its heat, and follows him while
   it dries; the plain glimmer gets the tremble alone. The English views tremble
   and never climb.

- **Same clock.** The engine trims the encoder delay the browser trims: on 21
  verses by 7 reciters Chromium's own decode was 0 ms away from it.
- **A verse that cannot be read** (no WebAssembly, a damaged file, offline with
  its audio not kept) plays with a still light and the plain clock.
- **Changing the C** means `node native/quiet/wasm/build.mjs` (clang and
  wasm-ld) and committing the new `quiet.wasm`. It carries a digest of its
  sources, and `quietEngine.test.ts` fails if they differ. The same test holds
  it to what the desktop build says of a made-up MP3, bit for bit;
  `tools/test_voice_hops.py` holds the desktop build to it too.

`web/scripts/check-word-ink-browser.mjs` compares every word on the screen with
the page's own, in five layouts and four pixel densities. It needs a true
`--force-device-scale-factor`: Playwright's emulated one rounds to CSS pixels,
which no device does. `check-ink-browser.mjs` runs without WebGL2, and so
checks the fallback.

## 9. UI surface (paper metaphor)

Three sheets, hand-rolled paper stack (no router chrome):

**Sizes are Android's, at 1 px = 1 dp.** The phone web is checked against
the Android app side by side (emulator screenshot beside a 412 × 915
headless capture), and type is *not* shrunk for narrow screens — Android
sets the same sizes on the same widths. Masthead 34/40, chapter rows
17 / 13 / 24 on a 28 px lane with the Arabic name in green ink, 30 px Arabic,
48 px icon targets around 24 px glyphs, transport 48 / 56 / 48 with a 34 px
play glyph, chapter opening as `سُورَةُ name` (32 px) · transliteration ·
meaning · `Chapter N · Place · N ayahs`. Settings keeps Android's order:
a Reciters row naming the chosen voice, then Playback and Customize. Favorites persist separately
from the selected voice and migrate existing installs to Android's original
seven. The Reciters leaf shows the same 13 performances from the shared database,
sorted by name, with style · bitrate · source subtitles and each voice's
download line (what is kept, then one verb: `7 of 114 · 85 MB · Download
all`, or just `Download all 114 chapters`), a gauge under each
voice and chapter, a green chevron alone at the right edge, and chapters
beneath (the former Download manager, merged in #952). A tap on the name
opens the chapters; only the nuqta chooses the voice. The line shows
only while the voice is open (closed, a voice is its name, its facts and its
gauge); there is no header over the chapters, and each chapter's
verbs end its own fact line. Choosing a voice switches its exact audio and timing corpus. Web shows
**no favourite stars**: on Android they fill the player's quick picker, which
the web player does not have, so a star would do nothing. The stored favourite
set still persists (choosing a voice still stars it) so a future picker can use it.
Text size and the bilingual scrolling toggles live in Customize.
The preview applies the same font scale and text toggles; Mushaf shows printed
paper with its folio and no Scroll rail, gloss or size scaling. Preview paper
and theme samples have no gold control outlines. **Reading help** is its own
Settings page with gesture instructions, keyboard shortcuts and the hints toggle. Back and
Escape return from either sub-page to Settings before peeling the sheet away.
Back and Escape from Settings itself return to the sheet it was opened from
(Chapters or the reader), never one layer down.

**Tablet and desktop single page (two-page book disabled).** One page, the
centred paper stack, is the reader everywhere. The experimental two-page book
is disabled: Customize no longer offers **Pages on larger screens**, and a
stored `spread` choice normalizes to `single`. The notes below record that
spread implementation; its code remains in the tree but is not reachable from
the app. In the single page, the reader's top bar, verse rules and More panel
all hang on the scroll grid's 38 px text rules inside the 40 rem column.
In the spread, Chapters lies on the verso with Bookmarks laid over it; the recto carries
the title page, then the Reader; Settings overlays the left page in every layout.
`App` sets `data-spread` on the shell and hands
each page the layer it should believe it is on (`spreadLayers`), so the reader
stays live — focus follow, keys, rail — while Chapters is also on top; the
store's real stack layer is untouched. `BookSpread` draws the boards, page
block and title page under the sheets; all geometry is CSS keyed on
`data-spread`. In Mushaf layout the spread shows two facing leaves
(`mushafFacingPages`): `MushafReader` draws the recto and portals the verso
into `BookSpread`'s slot, sized to the recto's own box; Chapters keeps its
real layer and covers the verso only at layer 0 (`data-leaves`). Covered
verso content is inert and hidden from assistive technology; the recto comes
first in DOM and Tab order. `sheetFocus.ts` makes all fully covered or parked
sheets inert, hands focus to arriving paper, and restores its previous control
on return. It also owns the desktop word sheet's covered pages and portal
slot, so opening and closing Settings cannot re-enable controls beneath the
word sheet. The word viewer manages its inline siblings on phones and keeps
the first focus origin across Strict Mode's effect replay. On close it waits
until the page is uncovered before restoring focus; navigation to another
chapter instead focuses the arriving page.
Native Repeat dialogs stay above the word sheet across screen resizing;
closing Repeat restores the word sheet if its old trigger is now covered.
Exposed facing pages remain usable. Only the reading verse's word,
bookmark and verse number enter Scroll's Tab order; Mushaf has one word cursor
per leaf. Focused words use left/right to move in their reading direction,
Enter to listen and Shift+Enter to explore their root. Header flourishes give
way on narrow pages so Search and Settings retain their full touch targets. Gathering stays active while another sheet covers
the verso, and Escape cancels gathering before peeling that sheet away;
Settings covers the chapter itself, so it ends gathering and the covered
reader gives up the keys (`spreadLayers` hands it the Settings layer).
Chapters and Settings take the leaf's golden margins (`--margin-fore`,
`--margin-inner`, `--margin-head`) instead of the phone sheet's padding.
`HomeScreen` carries a fore-edge strip that closes the book (`.book-close`).
On facing leaves with Chapters open, a pointer-down anywhere on the reader
sheet returns to reading and its click is swallowed (`ReaderScreen`). Hafs stands
in for the page faces, so each leaf measures its lines and scales the type
until the longest fits (`--mushaf-fit`), on phones too.
The spread is one grid: a single module `--u` in `styles.css`
(`min(100svh / 32.743, 100vw / 41.889)`) sizes the desk margin, the board
(`--book-rim`), the band the page block's edges stand in
(`--book-fore-edge`), the page
(`--page-w` = φ⁶u, `--page-h`), the margins and the gutter's shade
(`--gutter-shade`). It drives the book, the cover board and every sheet; a
Mushaf leaf is absolutely placed on `--margin-inner/head/fore/foot`. Head and
foot are floored at `--chrome-h` / `--transport-h` (both ride `--furn`, so the
margins hold scaled furniture on a desk-sized page); inner and fore are not.
The scrolling reader's column is the same block (`--reader-max`, and the
sheet's `padding-right` of fore − inner). The block's two piles: `App` sets `--book-right` (a registered `<number>`,
eased over 900 ms) from `bookRightShare`, the share of the 302 leaves on the
right, taken from the page the leaves are open at (`setBookShare` from
`MushafReader`) or where a scrolling chapter begins. `--edge-l` / `--edge-r`
size the two fanned edges inside the fixed band; the rest of the band shows
`--book-pastedown`. With facing leaves the piles are
not eased: `bookPiles` gives each pile only the leaves that lie on it, the
reader reports the share at the place the book last *settled* on (`setBookShare`) and the
leaves of a turn while they are in the air (`setBookAir`), so a pile shrinks
as its leaves lift and the other grows as they land. A turn carries a pile: `TurningLeaf` takes `wad` (share
of the block; the thickness is share × `--book-block`) and `ms` (`turnMs`),
and above `WAD_VISIBLE` the renderer sets the underside that far behind the
face and draws the pile's fore-edge, head and foot: a turn carries the
leaves between the two pages it joins.
`--book-right` is set and eased on `.book`
(`BookSpread` reads the place), not on the app shell, where it restyled the
whole app each frame. Wheel listeners that must not be passive are bound to
the pages they serve (Chapters; the two leaf pages), never to the window. A
sweep that has turned a leaf turns nothing more for `WHEEL_TURN_HOLD_MS`.
The cover's glint is two fixed squares moved by a transform once a frame.
Scrollbars (pointers that can hover only, `--sb` = 10px, else 0; the lane is
kept with `scrollbar-gutter: stable`, and anything standing on a bar's edge
is moved in by the lane): a thin
thread at rest that thickens and turns solid under the pointer, drawn as a
thumb inside transparent borders so the lane never changes width. Each
scroller gives the lane back from its padding, so nothing in it moves. On the
spread a bar runs down its page's fore-edge: the left page's scrollers are
`direction: rtl` with their contents set back, and the scrolling reader's
scroller is let out to the page's edges. Touch keeps scrollbars hidden.
Search fields hide the browser's
own clear mark (`::-webkit-search-cancel-button`); the field draws one. The per-leaf solver is in
`ui/reader/mushafFit.ts`: `mushafLeafFit` (type size, bounded by
`MUSHAF_MIN_LEADING`) and `solveLine` (letter widening toward
`MUSHAF_TARGET_GAP`, or centring below `MUSHAF_SHORT_FILL`), applied to the
lines in a layout effect in `MushafLeaf`. The cap is the
`mushafGlyphWiden` setting.
Mushaf words and verse marks are separate flex items inside `.mushaf-block`.
The line solver assigns each join a margin, giving marks a smaller share of
white while preserving the full measure.
The running head is a sibling of that fitted block, anchored to the leaf's
full text grid so its figures never drift with a shorter line measure.
Its equal end columns align Western figures left and Arabic-Indic figures
right; a single-script head keeps its figure left and chapter right.
The minimum gap is Hafs's own word
space (`MUSHAF_MIN_GAP`, 0.22 em) and loose lines widen toward 0.3 em. The
block's width is `mushafMeasure`: the widest line set at minimum spaces with
its letters condensed by up to `MUSHAF_MAX_CONDENSE` (4%), written inline by
`MushafLeaf`. One outlier line used to set the measure for the whole page and
loosen every other line; now it is set slightly narrow instead. `mushafLeafFit`
fits the hand against both width and height, including short landscape windows
and opening leaves. Widths are read at the applied scale and divided back
(toggling the scale to measure made the measurement oscillate).
`useMushafGrid` observes the actual toolbar and transport through callback refs,
including the phone transport's portal and the gathering ribbon. Both facing
leaves reserve those measured heights plus one rhythm step (8–16 px), keeping
hit-target floors, notices and safe-area padding out of the text. A two-row
leaf grid gives the running head its own track and the scripture the remaining
well, with one constrained column so short lines cannot enlarge an implicit
grid track. Facing leaves share the larger slot count when either chapter
opening needs extra furniture rows, keeping their row pitch aligned. Heads
use a quieter 10–13 px rung derived from the book's base hand.
A height-bound Arabic text block may draw narrower than the opening's 72%
width floor, so fitting type vertically does not loosen its word spaces.
The phone reserves its footer once; the toolbar already owns the top safe area.
Rationale in `docs/DESIGN.md`.
The leaf's folio stands in the running head — Western figure at the left,
the chapter centred, Arabic-Indic at the right (one script puts its figure
at the left and the chapter at the right), Android `MushafRunningHead`
parity, the same order on both facing leaves. Opening leaves 1–2 centre
their few lines in the well.
Chapter openings carry the Android cartouche's doubled wings, pointed paper
window, chapter-specific weave and two shamsas (`MushafChapterBand`). The name
hangs from a shared writing baseline, with long names fitted inside the open
window. English leaves use the same band with a Latin name.

**The English book has its own leaves** (`ui/reader/leafBook.ts`,
`EnglishLeaf.tsx`, `englishLeafInk.ts`). The pages, the word alignment and the
plan of the ink are Android's Kotlin (`shared/EnglishBook.ts`); the web sets the
text and paints it. The book is cut by character count (`buildEnglishBook`), not
by measured lines as on Android, so a leaf that runs on can end on a short line;
such a line is drawn out only when it is nearly full. One hand serves every leaf
of a size, and the leading brings each flush to its foot. The reader moves by
*place*, not page: a book of English is bound on the left, so on a spread leaf
1 stands on the right with a blank before it, and going on goes down through the
places (`LeafBook.step`). Chapters lies still while the English book opens and
closes over it (`BookAir.overChapters`). Every printed word is a span;
`EnglishLeafPainter` masks only the words the edge is in, and paints a repeat's
orange and the glimmer through the letters. A verse's number is a span, never a
button: a line may break beside a button, and a number must not open a line.

Setting the book is up to a second and a half of work, so `prepareEnglishBook` does it a
chapter at a time between frames; the book in hand stays open until the new one is ready.
When the word cache refreshes, the same text gives the same book and nothing moves; a text
that changed gives a new setting, and the reader is kept at the words they were on.
A search hit breathes in the letters of the printed words that answer it, on the leaf that
prints them. Verse numbers follow `verseNumberScript`, as on Android.

Arabic places
the band and preface in the source's spare slots; where a chapter heading is
counted outside the source grid, it adds the missing furniture and fits both
facing leaves to the taller slot count (up to seventeen), retaining every word
on its page. Fatiha's basmalah remains its timed first verse; Tawbah has no
preface. The entire opening group stays centred on leaves 1–2. Opening word
spaces are 0.22 em, with tighter space beside verse marks. Full lines budget
the remaining white across word joins and mark joins separately: a mark receives 0.85 of the
word gap, softening above 0.42 em to 0.45 of further growth (typography §8).
The two kinds of join still spend the full line width; marks remain separate
cells and both full-line margins stay flush.
The Mushaf toolbar has no chapter medallion or title: its chapter names live
in the running heads and opening cartouches. Only the scrolling reader carries
the compact top-bar title, on the page's physical centre line. Its caps
line uses Android's 10 px label enlarged for Junicode small caps, and the Arabic
name gives its descender slack to the caps line rather than leaving a gap.
The spread's furniture scale keeps the same `u / 27.5px` ratio and 0.85
floor, expressed as `tan(atan2(u, 27.5px))` for browsers without typed CSS
division. `--u` is registered as a length so Firefox resolves its viewport
expression before evaluating the ratio. An invalid scale otherwise makes
the head/foot margins and controls invalid, collapses the opening rows, and
gives the turning leaf the same broken geometry. The optional
`web/scripts/check-mushaf-browser.mjs` regression runs in Firefox or Chromium
with a tab-local printed-page map, checking opening/full leaves, tablet
resizing, forward/back turns, chapter opening, and interrupted turns.
It also checks chapter bands, basmalah exceptions, and running-head alignment.
Page turns: `MushafReader` keeps the place the book last settled on,
prepares both destination leaves at the reader’s measure, then portals a
two-faced leaf (`TurningLeaf`) into `BookSpread`'s turn slot (`.mushaf-flip`,
760 ms; a single leaf turns inside the reader sheet).

**The leaf in the air is one bent sheet drawn in WebGL 2** (`ui/paper/`):

- `pageTurnMotion.ts` — the motion as numbers: the bound edge's angle
  (`turn`), how much further round the free edge is (`curl`), the foot
  corner's lead (`taper`). The free edge lifts first and lands first; the bow
  behind it flattens last and is clamped so no part of the sheet passes
  through the page it lands on. A pile is stiffer; a single leaf lifts to
  just past edge-on.
- `pagePicture.ts` — a picture of each page, drawn on a 2D canvas from its
  DOM: every word set by the canvas's own text shaping, in the element's
  font and colour, at the box layout measured for it, plus flat backgrounds
  (the paper cover of a waiting word), opacity, clipping, 2D transforms, the
  an inline SVG's line work (paths and basic
  shapes, flat or linear-gradient paint), rounded and linear-gradient
  backgrounds, placed `::before` / `::after` boxes, a text field's value or
  prompt, and children raised by `z-index` after their siblings. Boxes off
  the page are skipped. What scrolls is rounded from its own layout
  position (a scrolled list stood a pixel low with the layer drift). `TurningLeaf` stages the two pages where they
  lie on the book, hidden (`.mushaf-flip-page`, `visibility: hidden`); they
  are laid out and never painted. The picture is rounded to device pixels
  exactly as Chromium rounds the page (`pixelDrift`, `Snap`), so nothing
  moves as the leaf lifts or lands (checked at 1x, 1.25x and 2x).
- `pageTurnGl.ts` — one canvas and one context kept for every turn. A
  72 × 12 mesh is bent in the vertex shader along that curve and projected
  with the CSS perspective the book was drawn in, so the page's plane is
  unmoved and a texel is a pixel at rest. Front and underside are the same
  mesh drawn from each side; shading is the sheet's own (how far it has
  stood up out of the light, toward `--book-gutter-shade`). No shadow is cast
  on the page beneath (DESIGN.md).
- `pageTurn.ts` — takes the pictures, loads the scene, and runs the turn on
  `requestAnimationFrame`. The canvas covers only the box the leaf can reach
  and is in the DOM only while a leaf is in the air.

**Pictures are kept ahead of the turn** (`keepPagePicture`, `LeafPicture`).
Taking a page's picture is the slow part of a lift (the page has to be
rendered, then some 20 ms to draw it and an upload), and done on the click it
held the leaf still for 70–165 ms before it moved. A page that is not being
recited looks the same until it is turned, so while nothing is happening
`MushafReader` stages, one per idle period, the two pages that are open
(either may lift: for a page turn, or to go to Chapters or Settings) and the
page each neighbouring turn would land as, measuring a neighbour's hand first
if it is not known. Each picture is kept under a key made of everything the
leaf is drawn from (page, side, hand, leaf size, script, widening, a revision
that any change of settings bumps; the album adds theme and pixel density)
and is already on the GPU. `TurningLeaf` does not render a page whose
picture is kept. The lift is then React's own work and one draw: about 20 ms
to Settings and back, 25–40 ms for a page turn. A leaf that carries the
voice changes word by word and has no key: its picture is taken as it lifts,
and nothing is taken ahead while the voice is reading, since a picture costs
a frame or two and the word being washed would stand still for them. The
canvas is the whole window and is sized ahead of the turn: resized as a turn
started, it came up empty for that frame and the page beneath showed through.

**The book's place outlives the reader** (`bookRest` in
`paper/bookSpread.ts`). `ReaderScreen` is keyed by chapter, so a reader is
built anew for each one, and one with no memory of the book took it to be
open at its own page already: choosing a chapter turned nothing and the
piles jumped. `BookSpread` records the sheet the book rests on and the
reader the spread it settled on; a reader just built starts on that spread
and turns the leaves between it and its own page, measuring the hand of both
spreads first.

**Chapters is the first spread** (`CHAPTERS_PLACE`). On facing leaves the
reader shows spread 1 while the stack is on Chapters or Bookmarks and keeps
the place being read for the way back, so going to Chapters and choosing a
chapter are ordinary far-page turns through the one queue, and
`bookRightShare(page)` is the whole pile rule. The pile that lands on the
left lands as Chapters and the pile that leaves it lifts with Chapters on
its face: `TurningLeaf` takes `faceFrom` / `backFrom`, an element already
lying on the book, and `pagePicture` draws the live Home sheet where it
lies (its scrolled list, pinned search bar, rounded field, prompt, icons).
The sheet itself is hidden while a leaf is in the air (`data-air` on the
shell, set by `BookSpread` from `useBookAir`), so it is never seen under a
pile that has not landed. Nothing turns under a sheet laid over the leaves
(Settings, the word viewer). While Chapters or Bookmarks shows, `BookSpread`
covers the right page with a quiet resume page: a gilded medallion, Arabic
chapter title, English name, saved ayah and return link. The mounted Mushaf
reader keeps its place and is inert and hidden
under this page. Before any chapter has been read, the book's title page
invites a chapter choice. A saved reading place can reopen its chapter after reload.

**Settings is a loose sheet on the spread** (styles.css,
`settings-sheet-in` / `-out`): the same `.sheet` element, laid over the
left-hand page a grid step inside it, coming down from above the window
like the word viewer's sheet. `data-laid` marks that it has been on the
page, so it is only drawn back off a page it was laid on. `settingsOrigin`
keeps the paper beneath it: Chapters, Bookmarks, or the reader. `underlyingLayer`
preserves that spread while Settings is open, including when changing reading
layout. Back and Escape return to that paper. Covered sheets leave the focus
tree, and repeat uses the same left-page placement.

It replaced eighteen flat strips of DOM hinged in CSS 3D (each a composited
layer holding a slice of the page): on an RTX 3080 that ran 12–26 frames in
1.4 s with single frames of 500–650 ms. The mesh runs every frame of the
turn at the display's rate, and the turn's clock starts after the lift. Where there is no
WebGL 2 the turn is skipped and the pages change at once, as under reduced
motion. WebGPU was considered and not used: one textured mesh needs nothing
it adds, and WebGL 2 runs everywhere the app does.

Page models and verse-tail positions are shared across copies. The whole
airborne subtree is inert and hidden from assistive technology. A sideways two-finger sweep on a
trackpad turns one leaf (`wheelTurn.ts`; one sweep is one turn, momentum
included). From Chapters, the sweep that turns a leaf
back (finger or two-finger trackpad sweep moving left) closes the book
(`closesBook`): `EntranceCover` remounts with `returning`, runs its opening
hinge in reverse fully inked, and waits to be opened by hand (tap, Enter,
Escape or a forward sweep).
The cover's corner seals are part of the border as on Android
(`sealCenterPx` / `sealBoxPx`): `coverLayout` gives each a radius of half
the band and seats it on the band's centreline arc at 45°, tangent to both
rules; the frieze starts past the arc. On a desk the gilding's light follows
the mouse (`.entrance-glint`): a difference layer then a dodge layer, tuned
so the leather is returned unchanged and only gold flares. They need
`.entrance-front` to be an isolated group.
Root viewer on the spread: right-clicking a word lays the viewer as a loose
sheet on the left page, whether the word came from the right or left leaf.
`RootViewer` portals into `BookSpread`'s `.book-loose` slot and the
sheet slides down from above the window (`root-sheet-in` / `root-sheet-out`):
leading edge lifted, a slight skew, a small overrun and settle. No shadow.
Phones keep the ink bleed inside the reader sheet.
The desktop cover opens and closes on filled pages: the board's inside
carries a picture of the left page (`pictureLeftPage` clones the Chapters
sheet, scroll offset included, into `.entrance-inside-page`), and when the
board is gone the real sheets take over with no fade
(`html[data-entrance-settled]`).
Mushaf words take the same ink as the scroll reader: each is a `HafsWord`
(paper-cover wash, glint, orange repeat) under the policy in
`ui/reader/mushafInk.ts`, a port of Android `mushafInkPackKind`. A verse that
has had a word keeps its ink through the clip's tail (`inkAyahRead`, Android
`playingAyahHasWord`) instead of dropping back under paper until the next
verse takes over. A verse's number belongs to the verse, not to its last
word (`mushafMarkWaits`, Android `rememberAyahMarkAlpha`): it lights as the
voice takes the verse up, and with the lead a moment before the hand-off,
where taking the last word's ink held it dim until that word was reached.
The player resets `positionMs` in the same update that
names the next verse (`syncGapless5Index`), and skips position reads while
the next clip is still loading (`awaitingClip`): the old clip's time under
the new verse lit the wrong word for about 110 ms. Mushaf words do not take
the scroll reader's pointer tint. A leaf in
the air is a picture and starts no wash. Incoming fit is known before lift
and frozen through landing; the outgoing face keeps its previous fit. One leaf
finishes its turn before the latest queued destination starts, including a
reversal. Hidden readers and an open root viewer yield the page keys; gathering
retains the ordinary reader-key policy. Reduced motion cancels the moving leaf
and its scheduled stems. `EntranceCover` wraps its tooling in
`.entrance-front` and adds `.entrance-inside`, so the spread's cover swings a
full 180° (`BOOK_OPEN_MS`). The opening mode and board geometry are frozen
across breakpoint changes; the board’s own animationend finishes the opening,
with a timeout fallback. Tap/Escape aborts arrival or the du’a immediately and
opens once the book is ready. Turns are heard as well:
`ui/paper/pageTurnSounds.ts` puts Android's
three flip stems (lift, sweep, drop — `web/public/sounds`, MP3 transcodes of
`app/src/main/res/raw/flip*.ogg`) on the Web Audio clock at the moments the
turn and the cover reach those phases. A turn the browser will not yet let
sound (no gesture so far) is silent, never late. Fetching starts before the
gesture; AudioContext creation/resume runs directly on pointerdown/keydown.
Failed stems can retry. Lateness includes turn-mount work, and cancelling a
turn stops even its scheduled sweep/drop stems. Ordinary chapter opens at ayah
1 rest on the title; Continue, bookmark and search opens carry reading intent
and settle on the verse line, including while paused. Reader focus hand-off
runs for every explicit open, including reopening the same chapter. Paper
grain is one static `.app-shell::after`
layer, light theme only, plain alpha with no blend mode.
Below that size nothing changes. Rationale in
`docs/DESIGN.md` ("On a desktop browser the sheets lie open as a book").

1. **Home** — surah list, Quran-wide word search (sectioned by surah with
   truncated expand-in-place lists), `surah:ayah` references, continue-
   listening, floating playback control while a verse is loaded (chapter ·
   ayah label, transport, quiet Close that stops the session — Android
   parity). The control spans the full chapter sheet width while its ink and
   transport remain centred. Opening a word hit flashes that Arabic (and English gloss) word
   twice with the orange repeat wash (directional wash in, dissolve out).
   Word search keeps the query in local home state (no global store fan-out),
   builds its slim in-memory index on demand (never during chapter browsing),
   and scans cooperatively with cancellation so typing stays responsive.
   Its fixed masthead, 30 px gilded Settings rosette, rounded search field,
   Android-style continue pill, and compact 28 / 26 / 4 px chapter grid mirror
   the Android Home sheet while the whole composition remains centred at a
   640 px maximum measure.
   The continue pill floats at the foot of the chapter list whenever a place
   exists, using Android's resting pill geometry: 28 px corners, 16 px outer
   insets, a passive green place ribbon, gold chapter number, small CONTINUE
   flag, and bilingual chapter identity with the saved ayah. It stays put even
   while its chapter row is in view, so the way back to listening is always
   within reach; the list reserves its seat and nothing docks or shifts.
   It is washed in `--green-wash`, Android's `greenWash`. A dedicated mint
   `--continue-wash` (from Android PR #871, since reverted there) was removed:
   the owner rejects mint anywhere in the app.
   The single pill is one accessible button; long chapter names ellipsize while
   the ayah stays visible. Reading and listening retain separate saved places,
   with the last-heard place taking priority in the pill.
   Developer settings expose the same two persisted bookmark treatments as
   Android—a 96 px top-bound ribbon and the *Saved passages* line—while both
   open the same left-hand Bookmarks sheet. The inline line follows the
   Continue row's weight, spacing, and 28 / 26 / 4 px rule, and stays out of
   active search results; changing this Home treatment never changes Reader
   ribbons.
2. **Reader** — header + ayahs + icon player bar; mushaf page breaks
   (whisper-gold hairline; folio script is a Customize setting — both, Arabic,
   or English — Android `PageBreak` parity) between ayahs that start a new Madinah page; once the
   opening surah header scrolls off, its miniature chapter medallion above
   Arabic + chapter · transliteration reappears in the top bar; ayah selector rail
   (Android parity: bars flush with
   the sheet edge at every width; the collapsed stack keeps a 44px touch lane,
   while the open wheel's hit lane matches its 170px wash/label reach; tap or
   click opens the dial wheel, hover does nothing; a tap on the open wheel picks
   the tick under the finger; drag scrubs tick for tick, the mouse wheel moves
   one verse per notch, and both settle into the 1.5s grace before committing);
   return-to-ayah roundel (gilt corolla, qalam arrow painted toward the
   active verse); bookmark ribbon.
3. **Settings** — Android paper-settings parity: a Reciters row to the voice
   catalog with its downloads (#952);
   Customize sub-page (view, verse and page numbers, theme, ayah-selector
   side, word-by-word gloss, pinned faded-leaf preview with a full-bleed paper
   dissolve under the leaf and the collapsed ayah rail on the chosen edge);
   rows, reading mode as ink-brush segmented rows, A—track—A text
   size, display toggles with calligraphic checks, theme choice list with
   gilt swatches, colophon at the foot (triple-tap unlocks developer tools).
   Speed and repeat live on the reader player bar, not here. Opens as a third
   sheet **over** the reader when a surah is open (`stackLayer` 0→1→2). On
   phones sheets are full-bleed — back chevrons (and Escape) peel the stack;
   there is no left/right peek gutter.
   Wide viewports (≥900px) recenter a column with a thin equal L/R peek of
   the under-sheet; tap a peek (or Escape) to peel back. The top sheet uses
   one peek step of inset so Settings covers the reader (the ayah rail does
   not hang in the gutter).

Hard rules from `DESIGN.md` apply unchanged: no dialogs, cards, ripples,
elevation, borders; hierarchy via spacing / size / ink alpha; ink-bleed
overlays for root viewer (and later system prompts). The root viewer bleed
is hosted **inside the reader sheet** so the wash soaks that paper only —
not a full-viewport layer over the under-paper or peeking deck. It uses the
same contrasting workbench as Android (`contrastingOverlayColorScheme`):
**Royal Green** over Paper / Nightfall, and **Nightfall** when the reader is
already Royal Green. Dismiss chrome is an icon (×), not a text label. Enter
blooms with an expanding circle clip; exit punches a hole open from the same
origin (Android `InkRevealOverlay` punchHole), keeping the overlay mounted
until the hole finishes.

**Contextual feature guides** (Android `ContextualFeatureTip`) are also
hosted on the reader sheet: an inverse royal-green progressive vellum
spotlight around the live bookmark ribbon or collapsed ayah rail, with
lesson copy seated on the wash’s leading feather (toward the mark) and a
theme-paper **Got it** cutout. New readers have hints enabled; saved opt-outs
remain respected. Settings → **Reading help** controls them, and Developer →
**Replay feature guides** rearms them. The web bookmark lesson confirms a saved
passage rather than promising the Android-only note editor. A short inline hint
teaches word holds and verse gathering. The dismiss action sits above the
measured transport; transport is inert throughout a lesson and its exit, and
the live rail/ribbon stays usable. Guides receive keyboard focus and restore
it when dismissed. Web
draws the same progressive-vellum field as Android’s AGSL shader via WebGL
(canvas gradient fallback only when WebGL is unavailable).

Ink wash uses the smootherstep mask from `fade.washMaskImage` (not a blunt
3-stop wipe). Repeat orange is a second overlay that washes in and dissolves
over `repeatFadeOutMs`.

Motion: fade + slide only (≤ 420 ms), except chrome recede (520 ms) and
verse ink recess (400 ms), plus far ayah jumps (up to 1000 ms via
`FocusEngine.planJump`). The root-viewer ink bleed enter/exit pair is also
420 ms. Chrome recess starts on play *intent* (optimistic `isPlaying`),
not after the audio element finishes buffering — otherwise the fade lags
a beat behind the tap while the clip warms.

Themes: Paper / Nightfall / Royal green — same tokens.

**Fonts:** bundle KFGQPC Hafs, EB Garamond, Cormorant Garamond. Nothing
sans.

## 10. Scope by phase

### Phase 0 — Engines + scaffold
- Create `web/` Vite + TS + Vitest.
- Port Highlight / Focus / Ink + fade math with full test parity.
- Generate the core database and timing corpora + copy fonts into `web/public`.
- Doc: this file + short `web/README.md`.

### Phase 1 — Data + silent reader
- WASM SQLite open + repository queries.
- Home list + open surah → render Arabic+gloss (no audio yet).
- Paper theme tokens, typography, edge fades.
- Virtualized ayah list.

### Phase 2 — Playback + highlight + ink
- Audio playlist, basmalah preface, speed, ayah/range repeat.
- rAF ticker → `PreparedTimings` → `ActiveWord` (stopped on pause).
- CSS `[data-reciting]` + per-ayah recess veil so play/pause stays ≥60 fps.
  Fade-lead prepares the *next* verse (Upcoming + veil lift) via
  `readerAyahInkPolicyActive` while karaoke ownership stays on
  `readerInkAyah` — otherwise the first word's wash runs under the lifting
  veil and reads as "no ink animation".
- `InkEngine` → paper-cover directional wash (Arabic) / letterFadeIn mask (English).
- Repeat orange wash for repeat-aware reciters.
- Chrome recede while playing (top bar + ayah rail → fully hidden like
  Android `topBarAlpha`; player peripherals whisper at 0.08 like `chromeAlpha`).

### Phase 3 — Focus + paper stack polish
- ✅ `ReaderFocusController` (doorstep + `homeScrollStep`, recitation-follow,
  Android-parity ayah selector rail with spring expand/collapse, drag and
  mouse-wheel scrub, return-to-ayah, tall-verse
  word keep-in-view).
- ✅ Recess/dim only while playing; full Plain ink when paused or idle.
- Sheet transitions + page-turn feel (audio optional).
- Bookmarks ribbon; settings persistence; continue listening.

### Phase 4 — Arabic-only + depth features
- ✅ Arabic paper-cover bloom for gloss `WordUnit` and Arabic-only `HafsWord`
  (`ink-paper-cover` / `paperCoverMaskImage` — glyphs stay full opaque ink;
  never CSS opacity on overlapping Hafs marks).
- Root Word Viewer (ink bleed) + corpus-backed morphology, lemma-frequency
  analyses, and per-chapter concordance lists truncated to five references
  until expanded.
- PWA installability; offline shell + DB + audio + word/QCF cache.
  - One visit is enough to open offline. After a good boot the page posts
    `KEEP_OFFLINE`; `sw.js` stores every file in `offline.json` (written by the
    build, `web/scripts/offline-list.mjs`) and the HTML last, so the kept page
    is always whole. The chosen reciter's timings come with it; `lexicon.db`
    and other reciters' timings are kept once used.
  - The blank-page repair (`index.html`) and Retry wipe the kept copy only while
    the server answers, and never the downloaded recitations.
  - Settings' **Install app** row (`web/src/install.ts`) shows the browser's
    own offer, or the Share steps on iOS; nothing where neither exists.
  - Check with `npm run build`, then `node scripts/check-offline-browser.mjs`.
- Optional Ink Lab (developer unlock).

### Phase 5 — Parity polish / cut line
- ✅ Search within surah (reader top-bar icons + match navigation), floating
  home playback control, Media Session.
- ✅ Prefetch next ayahs into Cache API; verse joins default to Gapless-5
  (HTML5 + Web Audio hybrid). Developer mode can fall back to dual-`<audio>`
  standby (iOS single-element HTTPS path on that legacy engine).
- ✅ Collapsed surah title in the reader top bar once the opening header
  scrolls off (Android `OrnateSurahTitle` — the chapter's miniature medallion
  over Arabic + chapter · transliteration). Web retains a threshold-triggered
  fade; Android also ties its arrival lift/scale to the header's scroll progress.
- ✅ Mushaf page breaks (Android `PageBreak` — gold hairline + Western /
  Arabic-Indic page numbers from `ayahs.page`).
- ✅ Contextual feature guides (ayah-rail + saved-bookmark lessons; reader
  hints, inverse progressive vellum — see `DESIGN.md` § Contextual teaching).
- Visual QA against Android screenshots (`docs/ss*.png`).
- CI: Vitest on every PR; optional Playwright on `master`.

**Explicitly out of v1 web (unless pulled in later):**
- Timings Lab / timing patch export
- Mushaf layout / QCF V2 page fonts
- Exact Media3 preload configuration
- Verse annotations / ḥawāshī (the web bookmark lesson does not promise notes)
- Sharing / accounts / analytics (never)

## 11. Repo layout

```text
web/
  package.json
  vite.config.ts
  index.html
  public/
    quran.db          # generated timing-free startup database
    timings/          # generated lazy corpora keyed by reciter id
    fonts/            # hafs, eb-garamond, cormorant
  src/
    shared/              # thin wrappers over ../shared's Kotlin/JS build (@bq/shared)
    domain/              # web-only Mushaf page helpers
    data/
      database.ts
      repository.ts
      models.ts
    playback/
      player.ts
      cache.ts
    ui/
      App.tsx           # paper stack + entrance ceremony
      entrance/         # closed mushaf cover (arrive → du'a text fade → open)
      home/
      reader/
        InkEngine.ts
        ReaderHighlightState.ts
        WordHighlight.ts
        focus/
          FocusEngine.ts
          ReaderFocusController.ts
      settings/
      theme/
    render/
      WordUnit.tsx
      EnglishWordUnit.tsx
      HafsAyah.tsx      # Phase 4
    main.tsx
  # Tests live beside the matching domain / reader / theme policy.
```

Android stays the product of record for mobile. Web is a sibling package in
the same monorepo; shared *truth* is `data/quran.db` + the engine algorithms +
the design docs — not shared UI code.

## Installed app (PWA)

- **iOS** has no `apple-mobile-web-app-status-bar-style`: a home-screen app can no
  longer draw under the status bar, so the bar takes the page's colour from the
  invisible fixed strip in `styles.css` (without it iOS blurs the bar). The
  page runs under the home indicator (`viewport-fit=cover` and safe-area insets).
- **Android** is `fullscreen`: Chrome's `standalone` install reserves the system
  navigation bar as a solid strip coloured from the manifest `theme_color` (it
  only draws under it in an experimental rollout), so it cannot be full bleed.
  `fullscreen` is the installed mode Chrome draws edge to edge; it also hides
  the status bar (a swipe reveals both). Chrome refreshes these manifest fields
  in an installed Android app on a later cold launch (at most once a day); on
  iOS they are fixed when the home-screen app is added. The worker's cached
  manifest must also be purged (bump `CACHE` in `sw.js`) or the refresh sees the
  old copy.
- Installed, the page is `100dvh`; in a browser tab it stays `100svh`.
- Icons and iOS launch pages come from `node scripts/build-pwa-assets.mjs`
  (the Android launcher mark on the splash's leather). Give changed icons new
  names: `.png` is cache-first in `sw.js`.

## 12. CI / delivery

- `.github/workflows/web.yml`: `npm ci` + Vitest + `npm run build` on every
  push/PR that touches `web/`.
- Cloudflare's Git integration (not Actions) deploys. A push to `master` that
  touches the reader, `:shared`, the data or the Worker runs `wrangler deploy`,
  whose build stages the product page (`scripts/stage_site.mjs`) and builds the
  reader into `/app/` (`scripts/build_reader.mjs`). Its machine has no Java or
  Android SDK, so the script fetches a pinned JDK and `BQ_SHARED_ONLY` keeps
  `:app` out of Gradle. The web tests must pass there too.
- Android `assembleRelease` stays in `build.yml` — web failures do not block it.

## 13. Quality gates (definition of done)

A phase is done only when:

1. Engine tests match Android for that layer.
2. Design rules hold (paper metaphor — review against `DESIGN.md`).
3. Highlight is timed, animated, word-by-word (no static fallback shipped).
4. Scroll + ink stay smooth on a mid-tier phone browser (manual or
   Playwright trace).
5. Offline: after first load, the app opens and text works without network; each reciter's
   timings work offline after that corpus has been opened once, and audio
   works from cache when previously heard.
6. Relevant docs updated (`docs/WEB.md` status, `AGENTS.md` repo map).

## 14. Risks & mitigations

| Risk | Mitigation |
|---|---|
| Core DB first load | Generate without the timing table; lazy-load and cache only selected reciter corpora |
| Arabic-only shaping + wash | Defer to Phase 4; use Range/Canvas path bloom; never SpanStyle-style splits |
| React per-frame jank | Boundary-only store updates; rAF/CSS for wash progress |
| Safari audio / autoplay | User gesture to start; Media Session; clear play affordance |
| Font licensing / size | Bundle existing app fonts; subset Latin if needed; Hafs full |
| Drift from Android engines | The web runs the Android engines themselves (`:shared` → Kotlin/JS); parity fixtures check the build |
| Marketing opacity wash confusion | Product code lives under `web/src/render`; leave `docs/ink-fade.js` as site-only |

## 15. Decision checklist (approve before coding)

1. **Sibling `web/` package** with Vite + React + Vitest — yes/no?
2. **Canonical `quran.db` with build-derived web core/timing assets** — yes/no?
3. **Phase order** (engines → silent reader → sync+ink → focus → Arabic-only) — yes/no?
4. **Arabic-only in Phase 4** (gloss+English prove the product first) — yes/no?
5. **QCF V2 / Timings Lab out of v1** — yes/no?

If any answer is no, amend this doc before Phase 0 starts.

## 16. First implementation slice (after approval)

When this plan is approved, the first PR should be **Phase 0 only**:

- Scaffold `web/`
- Port the three engines + fade math
- Port the three JVM test suites to Vitest
- Wire `npm test` in CI
- No UI chrome yet beyond a stub page that imports the engines

That keeps the correctness core reviewable before any paper UI lands.
