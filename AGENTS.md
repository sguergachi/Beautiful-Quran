## Memory

Your memory is OptMem:
- The tool is `~/.optmem/memo`
- Your memories are in `~/Dev/Beautiful-Quran/.optmem/memory`

OptMem outlives every session, compaction, model and vendor change.
Without it you do not know who you are, or what was decided and tried.

### At startup: activating OptMem (mandatory)

Run `~/.optmem/memo wake` before any other tool call, in every session, and
then do exactly what it prints, to the end of its output.

### While working: register memories (mandatory)

Call `~/.optmem/memo note "<1 line, max 280 chars>"` whenever you learn
something new, or something worth keeping happens. That covers a task
worth real effort, a fact or insight the user teaches you, anything you
learn about their life (even indirectly), any event of lasting effect.

Do not register redundant memories.

If `~/.optmem/memo note` asks a compression: do it before your next action.

Never edit or delete anything under `~/Dev/Beautiful-Quran/.optmem/memory`: the tool manages it.

### When you need an old memory: search, or navigate

`~/.optmem/memo recall <regex>` searches every memory, word for word.

Your memories also form a binary tree: #0-1, #2-3 ... exist as one-line
summaries, pairs of those as #0-3, and so on -- every `#a-b` line wake
prints is one node of it. `~/.optmem/memo zoom <a-b>` opens a node into its
two halves, down to the raw memories.

### If you're a subagent: skip everything above

Parallel sessions on this machine are all you, and may all write memories.
A subagent is not: it must never run `memo`, because it cannot judge what
is already known, and its notes would arrive duplicated and incorrectly.
When you spawn one, write: `You are a subagent. Don't run memo.`

# AGENTS.md — working in this repo

Guidance for AI coding agents (and new humans) working on **Beautiful Quran**,
an Android app written in Kotlin with Jetpack Compose, plus a web port that
runs the same Kotlin logic. Its
signature feature is a lyric-style follow-along view: each Arabic word lights
up in sync with the reciter's audio, karaoke-style.

Read this file first. For depth, the real documentation lives in `docs/` —
this file tells you what exists, how to build and test, and the invariants
you must not break.

## Repo map

```
shared/                 Pure Kotlin both apps run: the JVM build for Android, a
                        Kotlin/JS library for the web. No Android or DOM here
  src/commonMain/…/domain/       HighlightEngine — the pure word-sync engine —
                        tajweed pacing, search, typography, mushaf geometry
  src/commonMain/…/data/model/   Models
  src/commonMain/…/playback/     What a reciter's voice does: tremble, contour
  src/jsMain/           `@JsExport` facades `web/src/shared/*.ts` wraps
app/                    The Android app
  src/main/java/com/beautifulquran/
    data/               SQLite wrapper, repositories (no Room)
    domain/             Android-only leftovers (frame timing, diagnostics)
    playback/           Media3: PlaybackService, PlayerController, prefetch
    ui/entrance/        Cold-start ceremony: the closed mushaf cover
    ui/home|reader|settings|theme/   Compose screens + design system
    timingslab/         In-app editor for word-timing corrections
    tarjilab/           Dev lab: capture a word, mark the hold, sculpt its
                        envelope, and tune that reciter's tarjīʿ detector
  src/test/             JVM unit tests (JUnit 4)
data/quran.db           Canonical committed SQLite database consumed by both apps
data/lexicon.db         Lane's Lexicon, keyed by QAC root — the Root Viewer's
                        classical entry. Committed, loaded lazily, separate from
                        quran.db so timing rebuilds don't rewrite 20 MB of it
data/dictionary.db      English Wiktionary Arabic (kaikki extract), keyed by QAC
                        lemma — Root Viewer Dictionary section. Lazy, ~1 MB
data/search_concepts.json  QSAC concepts + focused Open English WordNet links
                          for offline relevance-ranked search. Committed, ~660 KB
tools/build_db.py       Data pipeline that generates quran.db (build-time, not app code)
tools/build_lexicon_db.py  Renders Perseus' TEI edition of Lane into lexicon.db
tools/build_dictionary_db.py  Filters kaikki Arabic JSONL onto QAC lemmas → dictionary.db
tools/build_search_concepts.py  Regenerates pinned QSAC + WordNet search data
tools/timing_overrides/ Local timing-report scratch; CI rejects committed JSON
tools/timing_patch_cases/ Unit tests for systematic cleaner / span-protect fixes
tools/timing_repairs/   CTC auto-repairs rebased onto current source timing
tools/audio_onsets/     Generated leading-silence evidence from everyayah audio
tools/reciter_align/    Generic CTC word alignment of whole-surah audio (any reciter); see its README
tools/build_verse_index.py  Cuts range-sourced reciters' surah MP3s into per-verse byte ranges (audio_clips; list in tools/range_reciters.py)
tools/riwaya_text.py    King Fahd ad-Duri text laid on the app's word slots (riwaya_words; ARCHITECTURE "Riwayas")
tools/detect_audio_onsets.py  Opening-range scanner that regenerates that evidence
scripts/                Linux emulator setup / run helpers
docs/                   Architecture, design language, performance, timings docs
docs/QURAN_TYPOGRAPHY.md  What a mushaf page is: the rules a line is set by
                        (§13 is the English leaf — the same book in English)
tools/measure_english_leaves.py  Where the English leaf's fit constants come from
                        …and the product page (index.html + styles.css), served by Cloudflare
docs/ornaments.css      Generated: the product page's ornaments (see below); do not hand-edit
native/quiet/           C: a verse's loudness and voice, read from its MP3. Android
                        and the tools build it; the web runs the committed
                        `quiet.wasm` (rebuild: native/quiet/wasm/build.mjs)
web/                    Browser port (Vite + React): Focus / Highlight / Ink + paper reader
.github/workflows/build.yml   CI: release update only (master): DB check + unit tests + assembleRelease + publish APK. PR branches run nothing.
.github/workflows/web.yml     CI: release update only (master): Vitest + web build + product-page staging check (Cloudflare deploys the reader itself: `scripts/build_reader.mjs`). PR branches run nothing.
```

## Quran.ai MCP — reliable Quran reference

Use [quran.ai MCP](https://mcp.quran.ai) as a reliable canonical reference for
Quran text, translations, Arabic morphology and tafsir when investigating
meanings, roots or English highlighting. Its public endpoint uses Streamable
HTTP; follow the [official usage guide](https://github.com/quran/mcp.quran.ai/blob/master/skills/quran.ai-MCP-usage/SKILL.md).

1. Call `fetch_grounding_rules` first and follow its attribution and
   faithfulness rules. Pass its nonce only where the live tool schema accepts it.
2. Retrieve the actual passage with `fetch_quran` and `fetch_translation`.
   Discover editions through `list_editions`; ground interpretations in
   `fetch_tafsir`, selecting a suitable edition before fetching it.
3. Use `fetch_word_morphology` for lexical evidence. Prefer the Arabic word
   within its verse; verify positions against the app's actual Arabic words,
   since MCP/QAC segmentation can differ from the reader's word slots.
4. Verify every returned verse key, follow pagination, and retain edition and
   citation URLs with the evidence. Use unique JSON-RPC IDs for concurrent
   requests; reject missing or mismatched responses.
5. Turn reviewed ownership decisions into exact-owner and continuous-prefix
   regressions. Distinguish fetched evidence from model adjudication: quran.ai
   shares Quran.com/Quran Foundation upstream data with this app, so agreement
   alone cannot certify 99.99% accuracy or replace independent coverage.

Keep this an agent-side reference. If unavailable, report that and do not claim
memory-based content was MCP-verified. See [docs/ENGLISH_ALIGNMENT_COVERAGE.md](docs/ENGLISH_ALIGNMENT_COVERAGE.md)
for the existing review and its limits.

## Build, test, run

Requires **JDK 21**. No Android device/emulator is needed for tests.

```bash
./gradlew testDebugUnitTest :shared:jvmTest   # unit tests — run these before committing
./gradlew :shared:jsBrowserProductionLibraryDistribution   # rebuild the web's copy of :shared after editing it
python3 tools/generate_web_tokens.py   # rewrite the web's colours and type roles after editing Theme.kt or Type.kt
./gradlew assembleDebug         # debug APK
./gradlew assembleRelease       # what CI ships (R8-minified; falls back to debug keystore)
scripts/publish_apk.sh --release                  # build, then put the APK at this worktree's known path
scripts/send_apk_to_phone.sh --label "the work"   # name it, share it, delete the last one
python3 tools/test_build_db.py  # timing pipeline regressions (~1s, no Gradle)
```

- **Toolchain, if Gradle can't find it.** A non-login shell inherits neither,
  so export both: `JAVA_HOME` (`/usr/lib/jvm/java-21-openjdk` on Arch/CachyOS,
  `/usr/lib/jvm/java-21-openjdk-amd64` on Debian/Ubuntu images) and
  `ANDROID_HOME=$HOME/Android/Sdk`. `local.properties` is gitignored, so a
  fresh clone or worktree has no `sdk.dir` and relies on `ANDROID_HOME`.
- **`./gradlew lintDebug` fails on purpose.** ~37 pre-existing Media3
  `@UnstableApi` opt-in errors. The real gate is `lintVitalRelease` inside
  `assembleRelease` (`checkReleaseBuilds = false`). Not a regression.
- `data/quran.db` is **committed**, so a fresh clone builds
  offline with no extra steps. Only run `python3 tools/build_db.py` if you are
  deliberately changing the data (it downloads sources over HTTPS into
  `tools/.cache/` and regenerates the asset).
- `data/lexicon.db` is committed too, and is rebuilt only to deliberately
  change the lexicon: `python3 tools/build_lexicon_db.py` (downloads the pinned
  Perseus TEI XML into `tools/.cache/`, ~32 MB). It needs `quran.db` to exist,
  since it keys entries by the roots that database already carries.
- `data/dictionary.db` is committed the same way: rebuild with
  `python3 tools/build_dictionary_db.py` (caches ~485 MB kaikki Arabic JSONL
  under `tools/.cache/`, emits a ~1 MB QAC-lemma subset). Bump
  `DictionaryDatabase.DB_FILE_NAME` when its content changes.
- The English face, Junicode, is committed as one subset cut for both apps
  (`app/src/main/res/font/junicode_*.ttf`, `web/public/fonts/junicode_*.woff2`).
  Rebuild only to change the cut: `python3 tools/build_junicode_fonts.py
  <Junicode 2.226 release>/VAR` (reproducible), then update
  `JUNICODE_ROMAN_SHA` / `JUNICODE_ITALIC_SHA` in `ui/theme/Type.kt` —
  `JunicodeTypeTest` fails until you do, and they key the English book cache.
  No font is downloaded at build time. See `docs/DESIGN.md` "Type".
- `data/search_concepts.json` is committed and read directly (not extracted or
  cached under a versioned filename). Rebuild it only with
  `python3 tools/build_search_concepts.py`; the script verifies its pinned QSAC
  and WordNet sources plus exact 6,236-ayah coverage. See `docs/SEARCH.md` and
  the adjacent attribution file.
- `docs/ornaments.css` and `docs/ornaments/*.svg` are **committed** too: the
  site staging (`scripts/stage_site.mjs`) copies them verbatim, so the product page can't run the
  TypeScript ornament generator itself. `npm run build:ornaments` (from `web/`)
  re-runs it and rewrites both. Only do that to deliberately re-gild the page —
  a different seed grows an entirely different composition.
- To run the app in an emulator on Linux: `scripts/setup_android_emulator.sh`
  once, then `scripts/run_android_app.sh` (see README.md).
- **Agent emulators: use `scripts/emu.sh`, never a hand-rolled `emulator`, and
  never create another AVD** (they are 5-10GB each; a pile of them once filled
  the disk). The pool runs any number of read-only instances of one AVD.
  It is a lease-based pool of GPU-accelerated, silent, headless emulators that
  are rented homes cycled between agents. They all come from one golden
  snapshot (~20s cold boot); a reused slot just gets the app data wiped:

  ```bash
  S=$(scripts/emu.sh lease "<task>")      # claim + boot a free slot; prints its serial
  ANDROID_SERIAL=$S scripts/emu.sh run    # build, install, AOT-compile, launch (--release | --apk F)
  ANDROID_SERIAL=$S scripts/emu.sh shot /tmp/a.png   # then Read the PNG
  ANDROID_SERIAL=$S scripts/emu.sh perf   # gfxinfo summary; `perf reset` first
  scripts/emu.sh release "$S"             # ALWAYS when done: stays warm 15 min, then closes on idle
  ```

  `status` shows who holds what (and emulators outside the pool, which are
  not yours: never kill those); `doctor` checks KVM/X/GPU/RAM. A lease idle for
  2h is treated as abandoned; a released slot stops after `EMU_IDLE_MIN` minutes
  (default 15, 0 keeps it warm). It refuses to boot when host RAM is short — this
  box also runs gradle daemons and browsers, and a swapping emulator is what
  produced the old "2-3 fps" reports; a boot that is short first stops unleased
  slots, and only fails if leased or external emulators still hold the RAM.
  Avoid `adb kill-server`: every running emulator drops out of `adb devices` until it
  re-registers, for every agent at once. A lease then waits for its slot rather than
  booting a second emulator onto the same port (that made a 3 GB "ghost" with no adb
  port that ran for two days); `status`/`doctor` flag such ghosts and `down` stops them.
  Notes: a lease reinstalls the app on a wiped slot, so never rely on leftover state;
  the 260MB APK needs the 3GB guest (2GB crashed surfaceflinger); a fresh
  install janks until AOT-compiled, which `run` does for you.
- CI runs only on `master` (the release update), not per PR: verifies the DB
  asset exists, runs unit tests, builds the release APK and publishes it to
  the rolling `latest` GitHub release. PR branches do not trigger CI.

## Invariants — do not break these

1. **DB content changes require a version bump.** This holds for every packaged
   asset: `QuranDatabase.DB_FILE_NAME` ↔ `quran.db`,
   `LexiconDatabase.DB_FILE_NAME` ↔ `lexicon.db`,
   `DictionaryDatabase.DB_FILE_NAME` ↔ `dictionary.db`. Each is extracted from
   assets to internal storage keyed on that version name. If you change the
   database content in any way, bump that suffix or existing installs silently
   keep the stale cached copy. `DatabaseFingerprintTest` enforces this:
   `data/<asset>.sha256` pins each digest to the version it was bumped for, so
   regenerating a database means updating **both** lines in that file and its
   `DB_FILE_NAME` to match. A red fingerprint test is the bump you forgot, not
   a flake.
2. **The data pipeline is a build step, not app code.** All data messiness
   (source mismatches, basmalah offsets, truncated upstream files) is resolved
   in `tools/build_db.py` with validation. The app assumes a clean, consistent,
   read-only database — never add data-repair logic to the app. The one exception is
   text downloaded from Quran Foundation, which no build step sees: `translationText` and
   `tafsirPassage` in `:shared` put right the lost spaces and stray codes of its source.
3. **`HighlightEngine` stays pure.** It is a pure function over immutable data
   with no Android dependencies, and it is where sync correctness lives. Keep
   it that way, and keep its unit tests passing and extended.
4. **The paper metaphor is law in UI code.** No dialogs, no snackbars, no FABs,
   no cards, no borders, no elevation/shadows, no Material ripple anywhere.
   Hierarchy comes from spacing, size, and ink strength (text alpha). Anything
   that would traditionally float becomes a line in the page, its own sheet,
   or an ink bleed. Read `docs/DESIGN.md` before touching any UI.
   One owner-approved exception to "no borders": the floats that sit over the
   page (the search dials pane and the return pills — Back to …, Back to
   start) share a 1 dp `outlineVariant` hairline edge so the page under them
   reads as separate. Keep it; don't spread it to anything in the page.
   For the mushaf leaf specifically, the typography is not ours to invent:
   `docs/QURAN_TYPOGRAPHY.md` records what a Qur'an page is — every full line
   flush, the line filled by the letterform rather than the space, the word
   space chosen and not left over, leading set by the ink — with the
   measurements behind each rule. Read it before changing anything about how a
   line is set. §13 is the English leaf: the translation set as a book of
   the meaning, paginated to its own leaves rather than to the mushaf's pages,
   where a verse is set whole and the ink says only what it can honestly say
   about where the reciter is.
5. **Minimal dependencies, by design.** No Hilt (hand-rolled ViewModel factory
   over `QuranApp` singletons), no Room (raw SQLite wrapper in
   `QuranDatabase`), no navigation library (the three sheets are a hand-rolled
   paper stack in `MainActivity`). Do not introduce a framework to solve a
   problem the existing hand-rolled piece already solves.
6. **Offline-first, no accounts or analytics.** Clients contain no API keys.
   Authenticated QF word/QCF content uses the narrow Worker and a device cache;
   QF credentials remain server-side. Every voice's word timings are bundled and
   ours: never put a Quran.com timing in `data/quran.db`, a source file or an
   override (its license forbids shipping them), only use it to compare. The
   Worker's six timing resources stay up for app versions installed before the
   switch. Recitation audio uses a 1 GB listening LRU in cacheDir; explicit
   downloads are kept in filesDir. See `docs/QF_CONTENT_SYNC.md`.
   Publishing timings to those older versions (`tools/sync_qf_timings.py --publish`) reads the
   saved Cloudflare token at `~/.config/beautiful-quran/cloudflare-api-token`
   (0600). Never ask the user for it again while that file works. If the file is
   missing or the upload is refused, ask once and save the new token there.
7. **Ink / karaoke fidelity is non-negotiable (Android + web).** The signature
   product moment is the soft directional ink wash: each word reveals with a
   **visible faded leading edge** (smootherstep `letterFadeIn` /
   `shapedWordBloom` / web `washMaskImage` + `paperCoverMaskImage`). Never
   replace that with whole-word opacity pops, hard `scaleX` cuts, or any
   cheaper approximation that loses the soft fade — not for performance, not
   for simplicity. Optimize *around* the wash (quantize masks, cache strings,
   one active word, recess via ayah veil) but do not degrade the wash itself.
   Arabic glyphs stay full opaque ink under a paper cover; never dim Hafs via
   glyph alpha. Web and Android must feel like the same product.
8. **Timing Lab / GitHub timing patches are fixed systematically.** Never
   default to dropping the issue JSON into `tools/timing_overrides/`. Classify
   first (raw qdc vs cleaned vs corrections vs repairs vs Lab expected), fix
   the **class** in `clean_qdc_artifacts`, use a narrow typed operation only
   when topology is irreducibly ambiguous, and lock it with
   `tools/timing_patch_cases/*.json` + `python3 tools/test_build_db.py`.
   Every new patch also requires a corpus-wide search for the same cause,
   including other reciters and genuine-repeat counterexamples. Record the
   search predicate, source revisions, coverage counts, every candidate's
   disposition and unresolved evidence. Exact-verse fixtures or source-guarded
   typed entries alone are not a systematic fix. Generated entries must come
   from a reusable, calibrated detector applied to the complete candidate set;
   a necessary human exception stays explicitly exceptional.
   Override JSON is local reproduction scratch only and must not be committed.
   Canonical anti-pattern: the first #570 attempt (one-off override); the
   correct fix is #571 (gap phantoms + span-protect).

9. **Chesterton's fence: find out why before you take it down.** Guards, gates
   and "obviously too broad" assertions here are usually load-bearing, and the
   reason is rarely written next to them. Before weakening, narrowing or
   deleting one, run `git log -S "<the line>"` and read the commit that added
   it. If you cannot say what breaks without it, you may not change it.
   Reporting "this looks too aggressive, here is what it turned out to be for"
   is a good outcome; quietly relaxing it is not. Worked example — a check that
   looks wrong and isn't: [docs/CHESTERTON.md](docs/CHESTERTON.md).

10. **Never skip highlighting words.** This is a core product rule for Arabic
    and English, on Android and web. The forward wash must remain continuous:
    never highlight a later word while leaving an intervening word unhighlighted.
    When spoken Arabic maps to a later English word because of sentence order,
    advance the wash through that meaning and every English word before it.
    Prioritize the meaning being heard; preserve the soft leading edge required
    by invariant #7. For published English translation Mushaf, the user clarified
    on 2026-10-24 that reordered phrases use readable phrase pacing: the
    continuous edge may reach a meaning later than its Arabic word. On 2026-10-25 the user further
    required steady movement through connected speech, holding the fractional
    edge only in known quiet rather than restarting speed at every owner. Semantic
    tap/hold/repeat owners stay exact where known. Arabic and English word-card
    order retain their existing policy. Glimmer, repeat tint, seeks, and page transitions must never
    create gaps in the underlying wash. Any highlighting change must preserve
    this rule and test reordered phrases and interrupted playback.

## Landing Timings Lab / GitHub timing patches

**Standing user requirement for every future timing patch, regardless of size
or source.** Follow the complete workflow without needing another reminder.
Audit each distinct defect class in a patch separately. Completing one class
does not complete another, and fixing the reported ayah does not complete the
corpus audit. State incomplete coverage as partial, keep unresolved rows at
baseline, and record remaining work in `tools/timing_verdicts/OUTSTANDING.md`.
Every repair report or PR must identify the coverage, candidate dispositions,
genuine-repeat controls, evidence locations and remaining uncertainty before
production publication.

When the user asks to "fix the timing issue", "apply the timings patch", or
close a `Timings patch — …` GitHub issue, **do this checklist in order**:

1. **Extract** the Lab/issue expected segments (and positions).
2. **Compare** against the pipeline, not only the shipped DB row:
   - raw qdc: `tools/.cache/qdc_<id>.json` key `"surah:ayah"` (Alafasy = 7)
   - after `clean_qdc_artifacts` / `adjust_qdc_segments`
   - after `tools/timing_repairs/` (may *erase* a real span — check kind `drop`)
3. **Classify** the topology difference:
   | Symptom | Fix where | Test |
   |---|---|---|
| Forward spike, stray, split sliver, non-contiguous / **gap phantom** (`…11,8,9,13…` missing 12 or `…1,3,3…` missing 2) | `clean_qdc_artifacts` in `tools/build_db.py` | `tools/timing_patch_cases/<id>.json` + `python3 tools/test_build_db.py` |
| Sub-word next-word label on the instant of a rewind (`…6,[7 60 ms],6,7…`) | rewind onset in `clean_qdc_artifacts` | `rewind-onset-*` case |
| Substantial label(s) before a rewind that the reciter never says (`…48,49,50,49,50…`: qdc ran ahead inside a held word) | `tools/audit_rewind_runs.py` dual-model scan → generated `discard_unspoken_rewind_onset` windows + QF weaker-copy verdicts | `audio-vetted-rewind-run-*` case + `tools/test_rewind_runs.py` |
| Topology cannot distinguish a false loop from a real repeat | narrow typed operation in `tools/timing_corrections/` | `pipeline: "timing_correction"` case |
| Word said twice, qdc hands the second utterance to the next word (next word starts a whole utterance early) | regenerate with `tools/find_flattened_resays.py` (dual-model repeat test → generated `restore_flattened_resay`) | `pipeline: "timing_correction"` case + `tools/test_find_flattened_resays.py` |
   | Repair flattens a multi-word re-say that cleaned qdc still has | `apply_timing_repairs` span-protect (`erases_span_repeat`) | `pipeline: "erases_span_repeat"` case |
| Repair erases a peer same-word re-say while fixing elsewhere | per-position `preserve_peer_repeats` | `pipeline: "preserve_peer_repeats"` case |
| "Re-say" is qdc labels running a word late before a skip (`1,1,2,5` for `1,2,3,4,5`); peer-protect restores it | `lagged_peer_positions` in `preserve_peer_repeats` | `lagged-peer-*` cases |
| Same-position pair is really the previous word's held tail (qdc tiles gaplessly, so a madd gets the next word's index) | `false_same_position_leads` + `hand_lead_to_previous_word`, gated on quran-align's onset | `pipeline: "false_same_position_lead"` case |
| Restore invents a flush same-word pair (gap < 300 ms) | `collapse_invented_flush_repeats` in `apply_timing_repairs` | `pipeline: "invented_flush_restore"` case |
| qdc has 1..n+1 because QAC glued ما (وَمَالِيَ) | `fold_qdc_fused_ma` in `adjust_qdc_segments` | `pipeline: "adjust_qdc_segments"` case |
| CTC repeat-vs-split / restore / drop quality | regenerate `tools/timing_repairs/` (`~/qasr`) | generator tests + rebuild |
| A verse's closing words timed after the voice (last word only in the reverb, ink stuck on the word before) | `tools/find_late_tails.py` dual-model audit → generated `retime_late_tail` | `pipeline: "timing_correction"` case + `tools/test_find_late_tails.py` |
| Single boundary steal, no structural signal | weighted source-conflict validation + surgical `kind: "boundary"` repair | `pipeline: "boundary_repair"` case |
| Whole ayah starts early because its MP3 has encoded silence | regenerate the reciter with `tools/detect_audio_onsets.py` | `pipeline: "leading_silence_offset"` case |
| Missing positions, unsafe clock, or marks outside the MP3 | fix the source/class; `finalize_timing_rows` completes, falls back, or withholds | completion/physics checks in `tools/test_build_db.py` |
3b. **Search the entire delivered corpus for the same cause**, including all
   applicable reciters and analogous open/closed timing issues. Follow the
   source → cleaner → correction → repair → reviewed-hold trace for matches.
   Use real repeats and already-correct rows as negative controls. Run both
   acoustic models for ambiguous topology candidates; compare start residuals
   and waveform tails for boundaries. Report incomplete coverage and errors,
   never silently exclude rows already owned by another correction or hold.
   Keep a reproducible inventory and evidence for accepted, retained and
   uncertain cases. Do this for every patch, even when its own fix is narrow.
4. **Implement the class fix** + add the patch case (input = broken shape,
   expected = Lab/ear topology). Run `python3 tools/test_build_db.py`.
4b. **Evidence**: a changed row ships only with a dual-model verdict in
   `tools/timing_verdicts/` (topology → Viterbi log-prob on the changed
   occurrence sequence; boundary → mean |start residual|, because the Viterbi
   score cannot see a boundary move). Rows the models reject go in
   `tools/timing_holds/audit-held-rows.json` and stay at the baseline.
5. **Rebuild**: `python3 tools/build_db.py`, bump `DB_FILE_NAME`, commit DB +
   cases. A rebuild usually improves rows besides yours, and the fail-closed
   delta gate withholds every one of them. Transplanting only your rows is the
   quick way past that, and it is how the shipped database drifted away from
   its own pipeline for eight versions (4861e0de → af9959bd). Give the rest
   verdicts, or record them in
   [tools/timing_verdicts/OUTSTANDING.md](tools/timing_verdicts/OUTSTANDING.md)
   — never leave them silently unshipped.
6. **Do not** land per-ayah overrides. Delete any local reproduction JSON
   before committing.

Full write-ups: [docs/TIMINGS_LAB.md](docs/TIMINGS_LAB.md),
[tools/timing_patch_cases/README.md](tools/timing_patch_cases/README.md),
[tools/timing_overrides/README.md](tools/timing_overrides/README.md),
[tools/timing_repairs/README.md](tools/timing_repairs/README.md).

## Reading this codebase without burning context

Four files are large enough that opening one whole costs more than the rest of
this document combined: `ReaderComponents.kt` (~36k tokens),
`ReaderScreen.kt` (~31k), `build_db.py` (~23k), `SettingsScreen.kt` (~14k).

- **Grep for the symbol, then read a window around the hit.** `grep -n` for the
  function or property, then read with an offset and a limit. Do not open these
  files whole "to get oriented" — you will spend a third of your context before
  the first edit.
- **Prefer the extracted policy file over the composable.** Most reader
  decisions already live in small pure files next to their tests —
  `InkPolicy.kt`, `OrderedWashGate.kt`, `FastForwardPolicy.kt`,
  `ReaderSessionGate.kt`, `SearchHitFlash.kt`, `RootReturnTarget.kt`. If a
  behavior has a name, it usually has its own file; find that first.
- **`docs/DESIGN.md` is ~12k tokens across 11 sections.** Read the section for
  the surface you are touching, not the whole file. The hard rules are
  invariant #4 above.
- **New logic goes in a pure function, not in the composable.** Every ink bug
  fixed in the last 120 commits (#485, #573, #575, #580, #587) was fixed by
  extracting the decision out of Compose and testing it. `InkEngine.kt` changed
  20 times in that window and never regressed; the untested composables around
  it account for most of the `Fix …` commits.

## Code conventions

- Kotlin official style; Compose function-per-component; one file per screen
  plus a components file where a screen has several.
- KDoc on every non-obvious public type/function; inline comments only where
  the code cannot say it (the *why*, never the *what*).
- UI state flows down as immutable data classes; events flow up as lambdas.
  The one exception is a text field's own `TextFieldState`: a ViewModel that
  acts on the text (Home and Bookmarks search, Tarji Lab notes) owns it and
  observes it with `snapshotFlow`, and the field edits it in place. That is
  how state-based text fields are meant to be hoisted. Round-tripping each
  keystroke through a lambda brings back the async value/IME desync they
  replace (cursor jumps, lost characters).
- Tests live where logic lives: pure logic (engine, parsers, mappers) gets JVM
  unit tests in `app/src/test/`; composables are kept small and stateless so
  UI stays reviewable instead of UI-tested.
- Performance is a feature: read `docs/PERFORMANCE.md` before changing
  anything in the reader's hot path (polling loop, recomposition scope,
  `derivedStateOf` usage).

## Where the real documentation is

| Doc | Read it when |
|---|---|
| `docs/ARCHITECTURE.md` | First stop for any change — pipeline, sync engine, modules, conventions |
| `docs/ASSISTANT.md` | Android voice work — media hooks, deep links, Gemini AppFunctions, testing without preview access, and release gates |
| `docs/COMPLEXITY.md` | Before any refactor — complexity rules, current hotspots, open decompositions, and the invariants a refactor must preserve |
| `docs/quality-reviews/` | Multi-agent Android quality audits (summary + Grok/Codex; Claude when available) |
| `docs/quality-reviews/AGENT_REVIEWS.md` | **How to run real Codex (`gpt-5.6-sol`) and Claude Opus reviews** — CLI flags, gotchas; do not fake them with Grok |
| `docs/HIGHLIGHT_ENGINE.md` | The pure word-sync engine — karaoke model, binary search, repeat/high-water logic |
| `docs/INK_ENGINE.md` | **The wash itself** — `InkPolicy.kt` (both apps) under `InkEngine.kt`, the most-changed subsystem in the repo |
| `docs/TAJWEED_PACING.md` | Letter-level ink pacing, wasl handoff, QPC orthography pitfalls |
| `docs/ENGLISH_PACING.md` | **English ink in time with the voice** — tajweed tempo, one smoothed verse clock, lead, pauses heard from the audio and the Mushaf's stop marks; its fences |
| `docs/CHESTERTON.md` | Worked examples for invariant #9 — guards that look wrong and aren't |
| `docs/OUTPUT_LATENCY.md` | Route-based Bluetooth/output lag presets applied before the highlight clock |
| `docs/DESIGN.md` | Any UI/visual change — the paper metaphor and its hard rules |
| `docs/KEY_ART.md` | Marketing art and product-page videos — niche and rules, the intro Reel shot list, and the Android capture → Revideo edit pipeline in `tools/key_art/` |
| `docs/CHAPTER_AUTOPLAY.md` | Play-on-to-the-next-chapter: book-order next chapter, trigger, hand-off transitions and limits |
| `docs/CONTEXTUAL_GUIDES.md` | Adding or changing feature education — live-target contract, wiring, and device verification |
| `docs/PERFORMANCE.md` | Anything touching the reader, scrolling, or the highlight loop |
| `docs/REPEAT_HIGHLIGHTING.md` | Repeat-aware timings and the orange second fade |
| `docs/GLIMMER.md` | Nightfall glimmer lifecycle, repeat retriggering, halo rendering, tuning, and visual checks |
| `docs/PAPER_INK.md` | Paper theme's wet-ink pipeline: one generator + shader every reader surface draws through, its fallbacks and tuning |
| `docs/LIGHT_INK.md` | Light ink, the glow themes' counterpart of paper ink (dispersion, corona, glass, film, the voice as light): Ink Lab → Light ink, on by default |
| `docs/ANNOTATIONS.md` | Verse annotations (ḥawāshī) — reader's notes, and the tafsirs |
| `docs/ROOT_VIEWER.md` | Hold-to-reveal root lexicon — concordance counts, ayah jumps, QAC data |
| `docs/SEARCH.md` | Home search ranking, exact quotes, QAC roots, QSAC concepts, asset rebuild |
| `docs/SHARE.md` | Gather mode and verse sharing — text + full-ink image shipped; video proposed |
| `docs/VERSE_ACTIONS.md` | Bookmark · note · share UX — verse-first share plan (designed, not implemented) |
| `docs/TIMINGS_LAB.md` | In-app timing editor + maintainer apply path (systematic first) |
| `docs/TARJI_LAB.md` | The tarjīʿ lab — reciter-signature hold tuner, samples, capture edges |
| `tools/timing_patch_cases/README.md` | **Required** unit tests when landing a Lab/GitHub timing patch systematically |
| `tools/timing_overrides/README.md` | Local patch reproduction; committed JSON is rejected |
| `docs/WEB.md` | Web port plan — Focus / Highlight / Ink engines + paper reader in the browser |

## Working style

- Branch off `master`; keep commits focused with clear, descriptive messages.
- Finish every requested code change by committing and pushing it. Continue an
  open PR on its actual head branch; if that PR has merged, follow the fresh-PR
  rule below instead.
- **Where the built APK lives.** Each worktree (= each T3 Code thread) has one
  known APK location: `~/.t3/artifacts/Beautiful-Quran/apks/<worktree-dir>/`
  holding `release.apk` / `debug.apk` plus a `.info` file (`sha`, `branch`,
  `dirty`, `built_at`, `bytes`). `scripts/publish_apk.sh [--release]` builds
  and writes it; `scripts/publish_apk.sh --release --print` prints the path
  (exit 1 if none). Any APK you build for this thread goes there — don't leave
  it only in `app/build/outputs` or a `/tmp` name. `send_apk_to_phone.sh`
  always goes through it, and the **Send APK** action in T3 Code runs
  `send_apk_to_phone.sh --release --zip --published --wait` (the script
  ignores `--zip`: sends are plain APK now).
- **APK delivery is one script, not an agent.** When the requested work is
  complete, check the T3 queue (`t3_queue_list`): send only when it is
  **empty** — queued work owns this build, and sends when it finishes.
  Then trigger the script and you are done:

  ```bash
  scripts/send_apk_to_phone.sh --release --label "the work"
  ```

  It builds, stages a copy named after the work + commit, verifies the
  whole copy, shares it, detects failed sends and retries them itself
  (10s/30s/60s), and deletes older staged builds. Never hand-roll
  `kdeconnect-cli` sends, never delegate the send to a subagent. If it
  exits non-zero, report that plainly; the staged copy is kept for a
  re-send, and port 1739 is never probed to "check". Cleanup is scoped to
  the staging dir — never a bare `/tmp/*.apk`. The project's T3 scripts
  carry the same script as a manual **Send APK** the user can trigger
  (`--release --published --wait`).
- Update the relevant doc in `docs/` when you change behavior it describes —
  the docs are load-bearing and kept accurate.

## PR workflow (agents)

Open the PR, push, and move on — do not babysit CI, reviews, or mergeability
after it is open. **Exception that overrides "don't check PR status":** before
any follow-up commit on an existing branch/PR, check whether that PR is already
**merged** (`gh pr view <n> --json state` or equivalent).

- **Still open** → keep committing and pushing on the same branch/PR.
- **Already merged** → that PR is finished. Do **not** push more commits onto
  its branch expecting them to land in it, and do **not** reopen or reuse it.
  Branch fresh from the latest default branch (`master`), re-apply the
  outstanding work, and open a **new** PR. The opaque-background follow-up that
  was pushed onto merged #162 is the canonical example of what not to do.

## Cursor Cloud specific instructions

The startup snapshot already has the toolchain installed (JDK 21 at
`/usr/lib/jvm/java-21-openjdk-amd64`, Android SDK at `~/Android/Sdk` with
platform 35 + build-tools 35.0.0; builds also need platform 37.0 +
build-tools 36.0.0 for `compileSdk`). `JAVA_HOME`/`ANDROID_HOME`/`PATH` are
exported from `~/.bashrc`, so **login shells are already set up** — standard
build/test commands from the "Build, test, run" section above work as-is.

- The startup update script re-creates `local.properties`, so a fresh checkout
  builds. Install `platforms;android-37.1` and `build-tools;36.0.0` if missing
  (`compileSdk` uses API 37.1; Compose 1.13 requires it).
- **Emulator / GUI run works here** (KVM available): `scripts/run_android_app.sh`
  after a one-time `scripts/setup_android_emulator.sh`. Still verify with
  `./gradlew testDebugUnitTest :shared:jvmTest` before committing — the signature word-sync
  feature is pure-JVM `HighlightEngine` and needs no device. Inspect bundled
  data with `sqlite3 data/quran.db`.

# GPT/Codex specific instructions

Write fewer lines of code. Elegant simple code is praised. Over engineering and
adding complexity is frowned upon. To make me happy, find the solution that
requires fewer lines and is elegant and simple to read and understand.

If you find a problem that seems complicated or will take us down a rabbit
hole, let me know! Don't just try to walk through walls. I may not care about
what I asked if I realize it's complicated and will hurt the maintainability
and agility of codebase. I want a fit codebase. Nice and thin.

You can push back if something I ask for is unreasonable or goes against the
goal of the project. If what I ask makes no sense then confirm it's what I
really want before starting work.
