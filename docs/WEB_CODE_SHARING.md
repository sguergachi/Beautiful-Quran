# Web code sharing — using Android code instead of duplicating it

Review date: 2026-12-28 · Branch: `feat/port-android-settings-web`
Status: **acted on** — see [KOTLIN_MULTIPLATFORM_PLAN.md](KOTLIN_MULTIPLATFORM_PLAN.md).
The tables below describe the repo before that work.
Question: how can the web version use more of the existing Android code
instead of duplicated work?

## Top finding

The Android pure-logic layer is already shareable; the web layer duplicates it
by hand. `app/src/main/java/com/beautifulquran/domain/` (~7,500 lines, 37
files) has **zero** `android.*` / `androidx.*` / `java.io` imports — verified by
scanning every file. Its only platform imports are `java.text.Normalizer`,
`java.security.MessageDigest`, `java.util.Locale` and
`ConcurrentHashMap`, all replaceable in a multiplatform build. Nothing
structural stops this code from being compiled once and consumed by both apps;
today it is instead re-typed in TypeScript.

## What is duplicated today

| Area | Android | Web | State |
|---|---|---|---|
| Highlight timing | `domain/HighlightEngine.kt` (170) | `web/src/domain/HighlightEngine.ts` (132) | Hand port |
| Tajweed pacing | `domain/TajweedPacing.kt` (928) | `web/src/domain/tajweedPacing.ts` (351) | Hand port, **already diverged in size** |
| Word search | `domain/WordSearch.kt` (1322) | `web/src/domain/WordSearch.ts` (1848) | Hand port, diverged the other way |
| Highlight clock/sync/wash, OutputLatency, ReciterSync, WaslByVoice, Basmalah(Wash), EnglishContractions/Typography | `domain/*.kt` | `web/src/domain/*.ts` | 11 paired hand ports |
| English book/leaf/alignment | `EnglishBook.kt` (788), `EnglishLeaf*.kt`, `EnglishWordAlignment.kt` (1053), `EnglishJustify/Rag/Phrase`, `ReviewedEnglishAlignment.kt` | No direct port; logic scattered or missing on web | Not ported |
| Mushaf layout | `MushafCatalog/Grid/Juz/PageFit/QcfLine.kt` (~1,400) | `web/src/domain/mushafPage.ts` (157) + reader helpers | Partial re-implementation |
| Repeat/verse logic | `RepeatRewind.kt` (439), `VerseJoins.kt`, `VerseOpening.kt` | Playback helpers under `web/src/playback/` | Partial re-implementation |
| Settings model | `data/SettingsRepository.kt` — `Settings` data class | `web/src/data/settings.ts` — hand-mirrored interface | **Drifted** (see below) |
| Data models | `data/model/Models.kt` (15 data classes) | `web/src/data/models.ts` (hand-mirrored interfaces) | Hand port |
| Ink/focus policy | `ui/reader/InkEngine.kt` (1295, Compose-tainted), `ui/reader/focus/FocusEngine.kt` (502, pure) | `web/src/ui/reader/InkEngine.ts` (427), `focus/FocusEngine.ts` (257) | Hand port; Android InkEngine mixes policy with Compose state |

Settings drift, concretely: Android-only fields include `mushafBannerStyle`,
`highFrameRateInk`, `smoothInkClock`, `aiEnglishAlignmentEnabled`,
`bookTypeface`, `scrollArabicFace`; web-only fields include
`pagePresentation`, `playbackSpeed`, `gapless5Playback`, `mushafGlyphWiden`.
Some of that is genuinely platform-specific (a web gapless transport has no
Android twin), but nothing marks which fields are shared truth and which are
platform extras, so every settings change is edited twice and checked by eye.

## What already works — keep it

- **Data is already shared, correctly.** `data/quran.db` is canonical;
  `web/scripts/sync-data.mjs` derives the web boot DB and per-reciter timing
  JSON from it. Lexicon/dictionary/search-concepts assets are shared the same
  way. Do not add a second data pipeline.
- **Kotlin already runs as the offline source of truth.** `tools/*.py` compile
  production Kotlin with `kotlinc` and run it on the JVM —
  `tools/ExportEnglishAlignment.kt` (via `english_alignment_ledger.py`),
  `audit_english_alignment.py`, `audit_reader_sync.py` (compiles
  `HighlightEngine.kt`). This proves the pattern; it just stops at build time
  instead of reaching the web runtime.
- **UI should stay duplicated.** Compose and React/DOM are different renderers;
  `docs/WEB.md` §11 is right that shared truth is the DB, the algorithms and
  the design docs — not UI code. The paper metaphor travels via `docs/DESIGN.md`,
  not via a shared composable.

## Options

| Option | What it shares | Cost | Verdict |
|---|---|---|---|
| **A. Kotlin Multiplatform → JS/Wasm** | All pure `domain/` + models + settings defaults, compiled once | New `:shared` module, `expect/actual` for 4 platform APIs, JS interop typing, CI job | **Recommended target** |
| B. Generate TypeScript from Kotlin | Types/defaults/enums only (`Settings`, `Models`, brush styles) | One generator script + CI drift check | **Recommended first step** |
| C. Shared golden test vectors | Behaviour, not code: JVM emits JSON fixtures, Vitest consumes the same files | Extend existing shared cases to every paired engine | **Recommended regardless** |
| D. Hand ports (status quo) | Nothing | Divergence already visible (Tajweed 928→351, WordSearch 1322→1848) | Reject as the long-term plan |
| E. Transpile Kotlin→TS / share UI code | Everything in theory | Fragile output, Compose≠DOM | Reject |

## Recommended plan, in order

### 1. Stop the drift this week (Option B + C, no new toolchain)

- Add `tools/generate_web_contract.py`: parse `Settings` (in
  `data/SettingsRepository.kt`) and `data/model/Models.kt`, emit
  `web/src/data/settings.contract.ts` and `models.contract.ts` (interfaces,
  enum unions, defaults). Platform-only fields live in an explicit
  `// platform: web|android` allowlist in the generator, so drift becomes a
  deliberate entry, not an accident. Fail `web.yml` CI when the committed
  output is stale — same fail-closed shape as `DatabaseFingerprintTest`.
- Emit golden vectors from the JVM tests that already exist
  (`HighlightEngineTest`, `TajweedPacingTest` 768 lines, `WordSearchTest`
  1043 lines, `RepeatRewindTest`, `MushafPageFitTest`): one JSON per engine
  under `web/src/domain/__fixtures__/`, consumed by Vitest. Today only
  HighlightEngine claims "shared cases" (`docs/WEB.md` §2); make that true for
  every paired file, so a Kotlin fix that the TS port misses turns a web test
  red instead of shipping silently.

### 2. Pilot Kotlin Multiplatform on the smallest pure files (Option A)

- Create a `:shared` KMP module (Kotlin 2.4.21 is already pinned in
  `gradle/libs.versions.toml`) with `jvm` + `js(IR)` or `wasmJs` targets.
  Move, do not copy: `ReciterSync.kt` (34 lines), `WaslByVoice.kt` (44),
  `OutputLatency.kt` (83), `Basmalah.kt` (31). These have no platform imports
  at all, so the pilot tests the toolchain, not the code.
- Replace the four platform APIs behind `expect/actual`:
  `Normalizer` (EnglishWordAlignment) → JS `String.normalize`; `MessageDigest`
  (HighlightTrace, ReviewedEnglishAlignment) → a small SHA helper; `Locale`
  formatting (FrameTimeline/FrameRateMeter) → `Intl`; `ConcurrentHashMap` →
  a plain map (single-threaded JS).
- Web consumes the compiled module through a thin hand-written `.d.ts`, the
  same way it already wraps `sql.js` and `@regosen/gapless-5` UMD packages in
  `web/vite.config.ts`.
- Gate: pilot ships only if bundle-size and Node test runs stay within the
  current Vitest budget. If the JS target fails that gate, fall back to
  Option B+C permanently — the fixtures still end silent divergence.

### 3. Migrate the big engines, delete the hand ports

Order by divergence risk, not by size: `TajweedPacing` first (928 vs 351 —
the web copy is a subset, so behaviour already differs), then
`HighlightEngine`/`HighlightSync`/`HighlightClock`, `WordSearch` +
`SearchRanking`, `RepeatRewind` + `VerseJoins`/`VerseOpening`,
`MushafPageFit`/`MushafCatalog`/`MushafGrid`, then the English leaf chain
(`EnglishBook`/`EnglishLeaf*`/`EnglishWordAlignment`) which web currently
lacks outright. Each migration deletes the `.ts` twin and its duplicated
tests; the JVM tests become the only tests.

### 4. Free the Android policy trapped in Compose

`ui/reader/focus/FocusEngine.kt` is already pure (only `kotlin.math`) — move
it into `domain/` so step 3 can share it. `ui/reader/InkEngine.kt` imports
Compose animation/runtime and theme tuning, so its policy is not shareable as
written; extract the pure decision functions into `domain/InkPolicy.kt`
(the repo's own convention — see AGENTS.md, "New logic goes in a pure
function"), leaving Compose state as a thin Android adapter and the DOM
masks as the web adapter. Same treatment for `ui/settings/CustomizePolicy.kt`:
it is already Android-free apart from `data.*` imports, so it moves to
`:shared` once step 2 lands, and `web/src/data/customizePolicy.ts` is deleted.

### 5. Share design tokens, not UI

Generate CSS custom properties (ink/paper colours, type scale, spacing) from
`ui/theme/Theme.kt` + `Type.kt` into `web/src/ui/theme/tokens.css`, checked in
and CI-verified like step 1. Components stay hand-written per platform;
the values stop drifting.

## What not to do

- Do not port Settings *screens* by translating Compose to TSX line by line.
  Port the settings **contract** (step 1), then write the web screen against
  the web's own component kit, matching `docs/DESIGN.md`. The original ask —
  "port the settings to match the UI" — is a contract + tokens problem
  (steps 1 and 5), not a screen-translation problem.
- Do not introduce a Kotlin→TS transpiler or a shared UI framework; both cost
  more than the KMP pilot and produce code neither platform would write.
- Do not share playback transports: Media3 vs Gapless-5/`<audio>` differences
  are real platform behaviour (`web/src/playback/*` stays web-only, as
  `Settings.gapless5Playback` already admits).

## Effort sketch

| Step | Size | Risk |
|---|---|---|
| 1. Contract generator + golden fixtures | Days; Python + Vitest only | Low — no toolchain change |
| 2. KMP pilot (4 small files) | ~1 week incl. CI | Medium — JS target/bundling unknowns, hence the pilot |
| 3. Engine migrations | Per engine, mostly delete-and-rewire | Low per engine once 2 passes |
| 4. Ink/Focus extraction | One focused refactor each | Medium — hot reader path; JVM tests must stay green |
| 5. Design tokens | Days | Low |

Net effect if all five land: roughly 4,000–5,000 lines of hand-ported
TypeScript (`domain/` pairs plus `settings.ts`/`models.ts`/
`customizePolicy.ts` twins) are deleted, the 20 un-ported Kotlin domain files
become available to web instead of re-implemented, and a behaviour change is
made once, in Kotlin, with both apps' tests reading the same truth.
