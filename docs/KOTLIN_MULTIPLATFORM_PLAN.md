# Kotlin Multiplatform plan — one logic core for Android + web

Status: **Phases 0–5 built** (2026-12-29), and §6 option E with them: the web
draws word ink from Android's shaders · Date: 2026-12-28 · Builds on
[WEB_CODE_SHARING.md](/docs/WEB_CODE_SHARING.md) (the duplication review).
Owner decisions needed are marked **DECIDE**; everything else is sequenced so
each step can stop without stranding the next.

## Recommendation in one paragraph

Create a `:shared` Kotlin Multiplatform module, move the pure
`com.beautifulquran.domain` code (plus data models and the settings contract)
into it unchanged, compile it to **Kotlin/JS** for the web app, and delete the
hand-ported TypeScript twins engine by engine. Keep React/DOM as the web UI
and Compose as the Android UI. For the ink engine specifically: share the
**policy and the shader contract**, not the pixels — see §6, which is the
research the second half of this document reports. Do **not** adopt Compose
Multiplatform for the web reader.

## 1. Why Kotlin/JS, not Kotlin/Wasm — the target decision

JetBrains' own web overview draws exactly our line:

| Use case | Recommended target |
|---|---|
| Sharing business logic, web-native UI | **Kotlin/JS** — straightforward JS interop, minimal overhead |
| Sharing both UI and business logic (Compose Multiplatform) | Kotlin/Wasm |
| Non-shareable UI | Kotlin/JS |

Source: [kotlinlang.org/docs/web-overview](https://kotlinlang.org/docs/web-overview.html)

Our web UI is web-native (React 19 + DOM text, `web/` ≈ 59,700 lines) and
stays that way for reasons §6 details, so the logic target is **Kotlin/JS
(IR compiler)**. Kotlin/Wasm enters only if the §6 ink-island spike is ever
approved, and even then only inside that island.

Facts that bound this choice (checked 2026-12-28):

- Kotlin 2.4.21 and kotlinx-serialization 1.13.0 are already pinned in
  `gradle/libs.versions.toml`; both support the JS target. No version move is
  needed to start.
- Compose Multiplatform for **web** is **Beta** (since CMP 1.9.0, Sep 2025);
  it renders the whole app onto one `<canvas>` via Skiko
  (~9 MB raw / ~3.3 MB gz of runtime before app code), with canvas-grade
  text selection, accessibility and SEO. Kotlin/Wasm itself stabilised later
  than the JS target and its JS interop is the weaker of the two.
- The repo's invariant #5 (minimal dependencies, no framework to solve a
  solved problem) and invariant #3 (`HighlightEngine` stays pure) both favour
  the smallest target that removes the duplication: JS.

**DECIDE 1:** approve Kotlin/JS as the web logic target, Wasm out of scope
except as a possible §6 spike.

## 2. Current state the plan starts from

| Fact | Evidence |
|---|---|
| `domain/` is 37 files, ~7,500 lines, zero `android.*`/`androidx.*`/`java.io` imports | import scan in WEB_CODE_SHARING.md |
| Only platform APIs used: `Normalizer` + `ConcurrentHashMap` (`EnglishWordAlignment.kt:795,1015`), `MessageDigest` (`HighlightTrace.kt:115`, `ReviewedEnglishAlignment.kt:18`), `Locale` formatting (`FrameTimeline.kt:219`, `FrameRateMeter.kt:23`) | grep above |
| 11 TypeScript hand ports already diverge (`TajweedPacing` 928→351 lines, `WordSearch` 1,322→1,848) | WEB_CODE_SHARING.md |
| 20 Kotlin domain files have no web port (English leaf chain, `MushafPageFit`, `RepeatRewind`, …) | same |
| Settings/models are hand-mirrored and drifted (Android-only `bookTypeface`/`mushafBannerStyle`, web-only `gapless5Playback`/`mushafGlyphWiden`) | `data/SettingsRepository.kt` vs `web/src/data/settings.ts` |
| JVM tests for the engines already exist and are large (`InkEngineTest` 1,068 lines, `TajweedPacingTest` 768, `WordSearchTest` 1,043) | `app/src/test/` |
| Data sharing already works (`data/quran.db` → `web/scripts/sync-data.mjs`); Kotlin already runs offline via `kotlinc` in `tools/*.py` | keep, don't touch |

## 3. Target architecture

```text
                    ┌─────────────────────────────────────────────┐
  tools/build_db.py │ :shared  (Kotlin Multiplatform)             │
        │           │  commonMain: domain/, data/model/,          │
        ▼           │  settings contract, ink policy (§6 layer 1) │
  data/quran.db     │  commonTest: the engine tests, moved        │
        │           └──┬──────────────────┬───────────────────────┘
        │              │ androidTarget/jvm │ js(IR) → npm package    │
        ▼              ▼                  ▼                        │
  web sync-data   :app (Compose)      web/ (React + DOM)           │
  ───────────►    Android UI,         Web UI, DOM text, CSS masks, │
                  Media3, AGSL        <audio>/Gapless-5, WebGL     │
```

Package names do not change (`com.beautifulquran.domain.*`,
`com.beautifulquran.data.model.*`), so Android call sites need no import
edits when files move. The web app gains one dependency — the locally built
npm package — and loses each `.ts` engine twin as it migrates.

### Module skeleton (Phase 1 creates exactly this)

```kotlin
// shared/build.gradle.kts
plugins {
    kotlin("multiplatform") version "2.4.21"   // matches libs.versions kotlin
    kotlin("plugin.serialization") version "2.4.21"
}
kotlin {
    jvm()                 // keeps tools/*.py kotlinc flows and JVM tests working
    js(IR) {
        browser()         // also exposes common code to Vitest via the npm package
        binaries.library() // consumed by Vite like sql.js / gapless-5 today
    }
    // androidTarget() is added in Phase 2, once :app consumes :shared;
    // starting jvm-only proves the JS toolchain without touching the APK build.
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies { implementation(kotlin("test")) }
    }
}
```

`settings.gradle.kts` gains one line: `include(":shared")`. Nothing in
`:app` changes in Phase 1.

### The five platform shims (the entire `expect/actual` surface)

| Common API to declare | Kotlin side today | JS actual |
|---|---|---|
| `normalizeNfd(text)` | `java.text.Normalizer` | `text.normalize("NFD")` (built into JS strings) |
| `sha256Hex(bytes)` | `java.security.MessageDigest` | WebCrypto `crypto.subtle.digest` is async — so ship a small pure-Kotlin SHA-256 in commonMain instead; hashes here are fingerprints, not hot-path |
| `formatFixed(pattern, …)` (`FrameTimeline`, `FrameRateMeter`) | `String.format(Locale…)` | These two files are diagnostics; simplest is to keep them **out** of the JS target (jvm/android only) rather than shim `Locale` |
| Alignment cache | `ConcurrentHashMap` | Plain `MutableMap` — JS is single-threaded; Android keeps the concurrent actual |
| Serif/sans text measurement | none in `domain/` today | stays platform-side; layout engines that need measured widths take them as parameters (as `MushafPageFit` already does) |

That is the whole list. Everything else in `domain/` is `kotlin.math`,
collections and kotlinx-serialization, all common.

### JS interop rules (set in Phase 1, enforced by review)

1. Expose **pure functions and `@Serializable` DTOs**, not objects with
   identity. `HighlightEngine`, `TajweedPacing`, `WordSearch` already have
   this shape.
2. Cross the boundary with **JSON strings or flat typed arrays**
   (`IntArray`/`FloatArray` for per-word frames, §6), never Kotlin
   collections, `StateFlow`, or exceptions-as-control-flow. TS wraps each
   export once in `web/src/shared/` with a hand-written `.d.ts`, exactly as
   `web/vite.config.ts` already wraps the `sql.js` and `@regosen/gapless-5`
   UMD packages.
3. Settings cross as one JSON object: Android `Settings` (kotlinx-
   serializable) ⇄ web `settings.ts` parser. Platform-only fields
   (`gapless5Playback`, `mushafGlyphWiden` on web; `bookTypeface`,
   `highFrameRateInk` on Android) stay in platform code — the shared contract
   is the field set both sides name, listed explicitly, so drift becomes a
   deliberate edit to one list.
4. No coroutines/Flow in the JS API surface in v1. The engines are
   synchronous; playback clocks stay platform-side.

## 4. Migration phases

Each phase is one PR-sized step with its own exit gate. Stop after any phase
and the repo is still coherent.

### Phase 0 — Parity fixtures before any move (days, no toolchain change) ✅ DONE (Highlight + Tajweed + contract)

Landed: `tools/export_parity_fixtures.py` + `tools/ExportParityFixtures.kt`
generate `web/src/domain/__fixtures__/parity.json` from the production
Kotlin `HighlightEngine`/`TajweedPacing`; `web/src/domain/__tests__/parity.test.ts`
(88 tests) consumes it — verified gate: changing Kotlin `cruiseCap`
1.25→2 and regenerating turned 10 web tests red, revert restored green.
`tools/generate_web_contract.py --check` classifies Settings/models
(24 shared settings, 10 shared models, explicit platform-only lists) and is
wired into `web.yml`; `web/src/data/contract.test.ts` ties it to the runtime.
Remaining fixture engines (`WordSearch` needs an index-entry harness,
`RepeatRewind`/`MushafPageFit` have no direct TS twin to consume one yet)
move to Phase 3 prep, where each migration adds its fixture before deleting
its twin. Original text follows:

- JVM tests emit golden JSON for `HighlightEngine`, `TajweedPacing`,
  `WordSearch`, `RepeatRewind`, `MushafPageFit` into
  `web/src/domain/__fixtures__/`; Vitest consumes the same files.
- Settings/model contract generator (`tools/generate_web_contract.py`, from
  WEB_CODE_SHARING.md step 1) lands here too — it is the cheap half of the
  settings fix and stays useful even under KMP (it becomes the platform-field
  allowlist of §3 rule 3).
- **Gate:** a deliberate one-line change to `TajweedPacing.kt` constants turns
  a web test red. If it doesn't, the fixtures aren't wired.

### Phase 1 — `:shared` pilot on four small files ✅ DONE

Landed: new `:shared` KMP module (`jvm()` + `js { browser(); nodejs(); useEsModules(); binaries.library(); generateTypeScriptDefinitions() }`, Kotlin 2.4.21, kotlinx-serialization 1.13.0). `ReciterSync.kt`, `WaslByVoice.kt`, `Basmalah.kt`, `OutputLatency.kt` (plus 1-line `AudibleSilence.kt`) moved via `git mv` into `shared/src/commonMain/kotlin/com/beautifulquran/domain/` with packages unchanged; `:app` links `shared/src/commonMain/kotlin` via AGP `kotlin.directories.add(...)` until Phase 2 switches it to `project(":shared")`. `settings.gradle.kts` switched to `RepositoriesMode.PREFER_PROJECT` so Kotlin/JS can register the `nodejs.org`/`yarnpkg` distribution repos (`KT-51379`).

Thin `@JsExport` ES-module facade (`shared/src/jsMain/kotlin/com/beautifulquran/domain/JsPilotExports.kt`) uses JS `number`/`boolean`/`string`/`Float64Array`/`Int32Array` (no `BigInt`, no boxed collections). Vite/Vitest and `tsc` resolve `@bq/shared` directly from `shared/build/dist/js/productionLibrary/BeautifulQuran-shared.{mjs,d.mts}`, wrapped in `web/src/shared/*.ts`. `web/src/domain/ReciterSync.ts` is **deleted**; `web/src/shared/__tests__/pilot.test.ts` cross-checks all four Kotlin/JS exports against the remaining three TS twins. `.github/workflows/web.yml` builds `:shared:jsBrowserProductionLibraryDistribution` before `npm test` / `npm run build`.

**Measured bundle delta (Gate):**
- Emitted library: `BeautifulQuran-shared.mjs` 17 KB raw + `kotlin-kotlin-stdlib.mjs` 83 KB raw (`kotlinx-serialization-*.mjs` dead-code eliminated to 123 B each), zero npm dependencies.
- After Vite/Rollup tree-shaking: `dist/assets/index-*.js` `1,025.21 kB` → `1,056.58 kB` (**+31.37 kB raw**); total `dist/assets/*.js` `2,369,217 B` → `2,400,582 B` (**+31,365 B raw**), gzipped `802,967 B` → `813,530 B` (**+10,563 B / +10.3 KB gz**).

Original text follows:

Move (git mv, package unchanged): `ReciterSync.kt` (34), `WaslByVoice.kt` (44), `Basmalah.kt` (31), `OutputLatency.kt` (83), plus their tests to `commonTest`. Android keeps compiling them from the `jvm()` target via a
temporary source-set link in `:app` — or, simpler, `:app` does not consume
`:shared` yet and Phase 1 proves only: JS package builds, Vite imports it,
Vitest calls `ReciterSync` from Kotlin and matches the TS twin's answers,
then `web/src/domain/ReciterSync.ts` is **deleted**.

- **Gate:** bundle grows ≤ the measured Kotlin/JS runtime for these files
  (record the number in the PR), Vitest suite green, `./gradlew
  testDebugUnitTest` untouched and green.
- **Kill criterion:** if Kotlin/JS output or Vite interop fights back for
  more than the week, abandon KMP, keep Phase 0 permanently. The fixtures
  already end silent divergence; KMP is the upgrade, not the only fix.

### Phase 2 — `:app` consumes `:shared` (androidTarget) ✅ DONE

Landed: `:app` depends on `project(":shared")`, and all pure domain code plus
the models and settings it needs live in `shared/src/commonMain`. There is no
`androidTarget()`: the code is plain Kotlin, so Android consumes the `jvm()`
target and the KMP Android plugin is not needed. Release APK: 209,294,648 B,
the same as before (dex code grew 5.8 kB, absorbed by zip alignment). Python
tools find moved files through `tools/shared_kotlin.py`.

Original text follows:


- Add `androidTarget()`, point `:app` at `project(":shared")`, delete the
  copied sources from `app/src/main`. AGP is 9.5.2 / KGP 2.4.21 — use the
  KMP Android library plugin version matched to those; this is the one place
  a version surprise is plausible, so it gets its own PR with no behaviour
  change.
- **Gate:** `./gradlew testDebugUnitTest assembleRelease` green, APK size
  delta reported, R8 keeps the moved classes (they are the same packages).

### Phase 3 — Engine migrations, in divergence order (per-engine PRs) ✅ DONE

Landed in one commit rather than per-engine PRs. The web runs the Kotlin
tajweed, highlight, basmalah, English typography, fast-forward, search and
settings-default code through the wrappers in `web/src/shared/`; the TypeScript
twins are deleted. `web/src/domain/` keeps only the web-only `mushafPage.ts`.

- Old against new: 201 searches (35,053 hits) had no differences; the engines
  agree to 1.5e-7, the basmalah wash to 0.001 (whole-millisecond rounding).
- Total web JS after this phase: 2,547,571 B, 859,203 B gzipped (+45.7 kB
  gzipped over Phase 1).
- Cost: short one-word searches take 2–3 times longer, in 12 ms slices so the
  page stays responsive.
- **Added to the web since:** `RepeatRewind`, `VerseJoins`, and the English
  book: its leaves, word alignment, wash plan and conductor. The English ink
  files moved from `ui/reader` to `:shared` for it (`JsEnglishBook.kt`).
- **Shared, but not used by the web:** the Arabic Mushaf's fit
  (`MushafPageFit`, `MushafGrid`), which measures the QCF page fonts the web
  does not ship, and Android's layout-measured pagination and paragraph setter
  (`buildEnglishBookByLayout`, `EnglishJustify`): the web cuts the book by
  character count and lets the browser break the lines.

Original text follows:


1. `TajweedPacing` (928 vs 351 — web is a subset today; behaviour differs now)
2. `HighlightEngine` + `HighlightClock` + `HighlightSync` (+ `HighlightTrace` with the common SHA-256)
3. `WordSearch` + `SearchRanking` + `ArabicNormalize`
4. `RepeatRewind` + `VerseJoins` + `VerseOpening` + `BasmalahWash`
5. `MushafCatalog/Grid/Juz/PageFit/QcfLine` + `mushafPage`
6. English chain: `EnglishTypography/Contractions/Phrase/Rag/Justify`,
   `EnglishLeaf/LeafFit/Book`, `EnglishWordAlignment`,
   `ReviewedEnglishAlignment` — web gains these outright instead of
   re-implementing them
7. Settings contract + `CustomizePolicy` (already Android-free apart from
   `data.*` imports) — `web/src/data/settings.ts` and `customizePolicy.ts`
   shrink to platform extras + the JSON boundary of §3 rule 3

Each PR: move Kotlin, wire JS export, port or delete the TS twin's tests into
commonTest/Phase-0 fixtures, delete the twin. **Gate per PR:** both test
suites green, no fixture changes unless the PR is the behaviour change.

### Phase 4 — Ink policy extraction (see §6; can run parallel to Phase 3) ✅ DONE

Landed: `InkPolicy.kt` and `InkKnobs.kt` in `:shared`. Android's `InkEngine`
extends the policy; the web's `InkEngine.ts` stays as a thin wrapper over it.
`InkEngineTest` passes unmodified. Old against new web ink: 419,966 comparisons
over 13,920 words, identical but for one half-millisecond rounding. A 128-word
verse now costs about 130 µs to work out, up from about 4 µs.

Original text follows:


Extract the pure half of `ui/reader/InkEngine.kt` into
`domain/InkPolicy.kt` in `:shared`; Android `InkEngine` becomes a thin
Compose-state adapter over it; web deletes `web/src/ui/reader/InkEngine.ts`
(427 lines) in favour of the shared policy. **Gate:** `InkEngineTest`
(1,068 lines) passes against the extracted policy with zero changes to its
expectations.

### Phase 5 — Design tokens (independent, days) ✅ DONE

Landed: `tools/generate_web_tokens.py` writes `tokens.css` and `tokens.ts` from
the Android theme; `web.yml` runs it with `--check`. It replaced 172 hand-copied
values, none of which differed. Total web JS after all phases: 2,557,734 B,
861,816 B gzipped (+58.8 kB gzipped over the build before KMP).

Original text follows:


Generate CSS custom properties from `ui/theme/Theme.kt` + `Type.kt` into
`web/src/ui/theme/tokens.css`, CI-checked like Phase 0's contract. This is
how Settings *looks* the same on both platforms without sharing a single
composable — the original "port the settings to match the UI" ask is Phases
0 + 3.7 + 5, not a screen translation.

## 5. CI and budgets

- `build.yml` (Android, master-only today): add `:shared:jvmTest` — cheap,
  and Phase 2 makes `:app` depend on it anyway.
- `web.yml`: add a job that builds the Kotlin/JS npm package before
  `npm ci`/Vitest, and fails if the committed Phase-0 fixtures or
  `tokens.css` are stale (fail-closed, the `DatabaseFingerprintTest` shape).
- Size budget: record Kotlin/JS runtime + each migrated engine's JS in the
  Phase-1 PR; every later migration PR reports the delta. The wash hot path
  stays behind the existing quantized-mask caches (§6), so JS engine calls
  are per-word/per-ayah, never per-pixel.

## 6. Ink engine UI research — can the web reuse the sophisticated ink code?

Short answer: **the decisions yes, the drawing no — and a canvas-island
spike is the only deeper option worth testing.** Here is the evidence.

### 6.1 The Android ink stack is three layers, only one of which is UI

| Layer | Android code | What it is | Shareable? |
|---|---|---|---|
| 1. Policy | `ui/reader/InkEngine.kt` (1,295) minus its Compose state; `domain/TajweedPacing.kt`, `HighlightEngine/Wash`, `BasmalahWash` | `wordState()` (`InkEngine.kt:569`), `sweepMs()` (`:813`), `retainWordSweep`, `glinting`, tuning constants, tajweed letter pacing | **Yes — pure.** Proof: web already hand-ported it (`web/src/ui/reader/InkEngine.ts`, "Pure decision functions; no DOM") |
| 2. Geometry & shader contract | `ui/theme/Fade.kt` (2,227: `letterFadeIn`, `shapedWordBloom`, `inkSmootherstep`); `paperink/PaperInk.kt` driving `assets/paper-ink/ink.agsl` (255 lines) via uniforms (`progress`, `wet`, `repeatTint`, `evaporation`, `lead`, … at `PaperInk.kt:464-504`) | The smootherstep wash math and the AGSL paper-ink shader | **Math + uniform contract yes; AGSL source no** (AGSL is Android `RuntimeShader`, API 33+; web has no AGSL) |
| 3. Raster & text | Compose `Canvas`/draw scopes, `RuntimeShader` brushes, Android text layout with QCF/Hafs fonts; web: DOM text + CSS `mask-image` gradients (`web/src/render/inkWash.ts` `washMaskImage`/`paperCoverMaskImage`, quantized to 256 steps and cached) | Turning policy into pixels on shaped Arabic glyphs | **No.** Different text engines, different shader languages, different compositors |

Invariant #7 binds both platforms: the soft faded leading edge
(`letterFadeIn`/`shapedWordBloom` ⇔ `washMaskImage`) must never degrade to
whole-word opacity or hard cuts. Any sharing scheme is judged against that.

### 6.2 Options for reusing ink *UI* code on web

| Option | Reuses | Verdict |
|---|---|---|
| **A. Compose Multiplatform for web (full reader in Wasm/Skiko)** | `ReaderScreen`, `InkEngine` composables, settings screens — in theory | **Reject for the reader.** Beta web target; whole UI on one canvas → loses DOM text selection, screen-reader access, find-in-page and browser Arabic shaping that the current web reader gets free; ~3.3 MB gz Skiko before app code; QCF page-font text layout would be re-proved inside Skia. It would also orphan ~59,700 lines of working React. Revisit only for a throwaway internal tool, not the reader |
| **B. Compose/Wasm ink island** — one `<canvas>` overlay for the active ayah's wash, React keeps all text | The Compose draw code for the wash only | **Spike-worthy, not a plan.** Alignment is the risk: canvas wash must track DOM word rects through scroll, pinch-zoom and font loading at 60–120 fps, across the Wasm↔JS boundary per frame. Time-box it (§6.3); adopt only if it beats the CSS-mask wash on fidelity *and* frame budget |
| **C. Shared Skia draw list** — common Kotlin emits draw ops; Skiko (web) + Compose Canvas (Android) execute them | Layer-2 geometry as data | **Reject.** Two executors to keep pixel-identical (the invariant #7 risk concentrates exactly there), and Android's AGSL paper-ink has no Skiko-SKSL twin without a shader port anyway |
| **D. Shared policy + native renderers (recommended)** | Layer 1 entirely (Phase 4), layer-2 math (`inkSmootherstep`, feather curves) as common Kotlin functions both renderers call | **Adopt.** This is what the codebase already converged on — web `InkEngine.ts` is a port of the same policy, web `Fade.ts` of the same math. KMP deletes the porting, keeps each platform's best rasteriser: AGSL where it exists, CSS masks/WebGL where it doesn't |
| **E. One shader source, two dialects** — keep `ink.agsl` canonical; port to GLSL ES (WebGL2) with the **same uniform names/values**, generated from the shared `PaperInk` frame struct | Layer 2's actual paper-ink look on web (today web approximates it with masks) | **Adopt as a Phase-4 companion** if web wants the true paper-ink field rather than the mask approximation. The uniform contract at `PaperInk.kt:464-504` is already a spec; a golden-frame harness (fixed word, fixed `progress` steps, screenshot both platforms, diff) makes "same look" testable instead of argued |
| **F. Golden-frame parity harness alone** | Nothing at runtime; shares *evidence* | **Adopt regardless** — it is the gate for D and E and the only honest way to claim web ink matches Android ink |

### 6.3 The ink-island spike (Option B), if you want it — 2 weeks, kill criteria

1. Shared `InkPolicy` (Phase 4) emits, per frame, a flat `FloatArray` of
   per-word wash frames (state, progress, feather, tint — the `PaperInk.Frame`
   fields) for one ayah.
2. Web draws those frames on one WebGL2 canvas positioned over the DOM ayah
   (not Compose/Wasm — plain WebGL keeps the spike about *alignment*, not
   about adopting a Beta UI toolkit; CMP/Wasm can be tried after only if
   this passes and still seems worth its runtime cost).
3. Measure on the repo's own cases: 2:17 (long held letters), a repeat
   rewind, a verse join — recorded frames vs the current CSS-mask build.
4. **Kill if:** wash lags DOM scroll by a frame, text-shaping differences
   move word rects under the canvas, frame budget exceeds the current
   `useWordWash` path, or the golden-frame diff is not visibly better than
   Option D+E. Any one failure → Option D+E is the final answer and the
   spike code is deleted.

**DECIDE 2:** run the §6.3 spike after Phase 4, or close the question with
D+E (my recommendation: D+E, spike only if the mask approximation visibly
bothers you on web — it is the shipped, invariant-#7-compliant wash today).
**Closed: D+E without the spike.** The web's wash now takes its policy, plan
and edge from the same Kotlin as Android and paints them with masks on the real
text, so selection, find-in-page and screen readers keep working. A canvas over
the page could only change the texture of the ink, and would risk its place on
the words. Reopen it if the paper-ink texture itself is wanted on the web.
**Reopened and built: option E.** The owner wants Android's own ink on the web.
The words the voice is at are drawn by WebGL2 from Android's `ink.agsl` files
and the shared field, tuning and deposit code; the masks stay as the fallback
and the real text stays in the page. How the risks above were met is in
[WEB.md, GPU word ink](WEB.md#gpu-word-ink).
**And the voice.** The rules that turn a reciter's voice into light moved to
`:shared` too, and `native/quiet` runs on the web as WebAssembly; the hand-ported
detector is gone ([WEB.md, The voice](WEB.md#the-voice)).

## 7. Risks and how the plan contains them

| Risk | Containment |
|---|---|
| Kotlin/JS toolchain friction (Vite, npm, source maps) | Phase 1 pilot with an explicit kill criterion; Phase 0 fixtures survive a KMP abort |
| AGP 9.5.2 × KMP Android library plugin mismatch in Phase 2 | Its own no-behaviour PR; `jvm()` target keeps `:app` buildable if it stalls |
| Bundle growth from the Kotlin/JS runtime | Measured in Phase 1, budgeted per PR in §5; engines are called per word, not per frame-pixel |
| Async WebCrypto breaking the sync hash API | Pure-Kotlin SHA-256 in commonMain (§3) — deterministic on both platforms |
| Two-build choreography (Gradle → npm → Vite) slowing web dev | The JS package builds once per Kotlin change; `sync-data.mjs` already sets the precedent of a stamped, skippable pre-step in the web workflow |
| Scope creep into shared UI | §1/§6 are explicit non-goals; React and Compose stay platform-owned, tokens (Phase 5) are the only shared visuals |

## 8. What this plan does not do

- No Compose Multiplatform adoption, no React rewrite, no shared screens.
- No change to `data/quran.db`, `sync-data.mjs`, playback transports
  (Media3 vs Gapless-5/`<audio>` stay platform code), or the timing pipeline.
- No new runtime dependency for Android beyond the KMP plugin at build time.

## 9. Decision summary

| # | Decision | Recommended |
|---|---|---|
| 1 | Web logic target | Kotlin/JS (IR); Wasm only inside a possible ink spike |
| 2 | Ink UI sharing | Shared policy + shader contract (D+E); optional 2-week WebGL island spike; no CMP web reader |
| 3 | Sequencing | Phase 0 fixtures first, KMP pilot second, engines in divergence order; stop-anywhere gates |

Approve 1–3 and Phase 0+1 can start as two small PRs; the rest follows the
gates above.
