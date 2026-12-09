# Profiling and precompilation

Beautiful Quran uses two complementary systems:

- **Baseline and Startup Profiles** optimize release installs. ART precompiles
  critical methods, while R8 uses the startup subset to improve DEX layout.
- **Android 17 `ProfilingManager`** captures local Perfetto traces in debug
  builds. It is development instrumentation, not analytics, and no trace is
  uploaded.

## What ships

`app/src/main/baseline-prof.txt` is the committed Baseline Profile seed. It
covers the application and first sheet, reader/focus/ink hot paths, database
load, and playback startup. `app/src/main/generated/baselineProfiles/` holds the
narrow startup-only DEX layout profile.

`androidx.profileinstaller` installs the packaged profile for the rolling GitHub
APK as well as distribution paths where the store does not compile it during
installation. A release APK must contain:

```text
assets/dexopt/baseline.prof
assets/dexopt/baseline.profm
```

Verify this with:

```bash
unzip -l app/build/outputs/apk/release/app-release.apk | rg dexopt
```

For a local release-like precompiled install, force ProfileInstaller to copy
the embedded profile and ask ART to merge and compile it:

```bash
adb shell am broadcast \
  -a androidx.profileinstaller.action.INSTALL_PROFILE \
  -n com.beautifulquran/androidx.profileinstaller.ProfileInstallReceiver
adb shell cmd package compile --force-merge-profile -f -m speed-profile \
  com.beautifulquran
adb shell dumpsys package com.beautifulquran | rg -A5 "Dexopt state"
```

The final command should report `status=speed-profile`. This applies to the
release APK: the normal debuggable APK intentionally has no packaged Baseline
Profile and runs with JIT so development traces retain debug fidelity. Use the
Macrobenchmark module for comparative precompiled measurements.

## Regenerate on stable hardware

The `:baselineprofile` module has two deliberately separate profile-generation
journeys:

- `startup` contributes to both Baseline and Startup Profiles;
- `readerAndPaperNavigation` contributes only to the broader Baseline Profile.
  It chooses **Mushaf + Arabic + Mishary Rashid Alafasy** explicitly, waits for the
  mushaf reader (`Chapters` plus `Mushaf page N, …`), and plays Al-Fatihah
  from a **pre-cached Alafasy fixture with network off**. It does not stream.
- `homeSearch` also contributes only to the Baseline Profile: a cold `peace`
  query (word index, concept asset, ranking, the results' first layout), a
  fling through the results, then a second, warm query. It needs no fixture.

This keeps reader and scrolling code from bloating the primary DEX. Connect a
stable API 33+ device, preferably the Android 17 physical device used for
release performance checks.

### Offline Alafasy fixture (required for recitation)

Recitation in both profile generation and `longAyahRecitation` is offline.
The harness does **not** download chapters. Prepare the listen/keep cache once
while online, then freeze the network:

1. On the physical device, Settings → **Mishary Rashid Alafasy**.
2. Play **Al-Fatihah** through (profile generation).
3. Open **2:282** in Scroll and play that verse through
   (`longAyahRecitation`). Do **not** tap a Download (All chapters or one chapter).
4. Turn Wi-Fi and mobile data off before running. The harness leaves device
   connectivity settings alone; the argument below acknowledges this preparation.
5. Pass the acknowledgement argument — without it recitation tests fail closed:

```bash
-Pandroid.testInstrumentationRunnerArguments.offlineRecitationFixture=true
```

Physical runs of these journeys are **still pending**. Do not invent frame
times, and do not regenerate `baseline-prof.txt` from an emulator or from a
run that mixed network buffering into recitation.

```bash
./gradlew :app:generateBaselineProfile \
  -Pandroid.testInstrumentationRunnerArguments.offlineRecitationFixture=true
```

The app plugin uses `mergeIntoMain` and `saveInSrc`, so successful generated
rules land under `app/src/main/generated/baselineProfiles/` and should be
reviewed and committed. Replace the conservative seed only after comparing the
generated profile against it on the same **physical** device.

### Reader interaction Macrobenchmarks

`ReaderBenchmark` measures frame timing. Every iteration `killProcess`s, then
sets **layout + Arabic view + Mishary Rashid Alafasy**. Scroll is ready on `Back`
(there is no `Chapters` control). Mushaf is ready on `Chapters` plus
`Mushaf page N, …`. Settings is ready on **Reciter**, not the Customize title.

| Test | Layout | Setup ready | Measured |
|---|---|---|---|
| `longAyahRecitation` | Scroll | `2:282` playing (`Pause` = `isPlaying`), network off | ~2 s karaoke frames |
| `mushafPageTurn` | Mushaf | page description present | four rightward swipes, through full text leaves; assert each advances exactly one page, and let the leaf come to rest (plus a 1 s reading pause) before the next |
| `mushafRapidFlip` | Mushaf | page description present | eight short rightward flicks 180 ms apart, each landing while the last turn still slides; assert at least four pages advanced after a 1.5 s rest |
| `MushafPictureFidelityTest` | Mushaf | page description present | not a timing journey: pages 2 and 3 screenshotted live, then forced onto their turn pictures (sRGB, then P3) through the benchmark build's `MushafPictureProbe`; fails if a picture differs from the live leaf by more than 3/255 or was never drawn |
| `distantDialJump` | Mushaf | page description present | dial swipe; assert the visible page moves at least 10 pages |
| `coldSearch` | Scroll | cover already open, process-cold index | focused field, type `peace` → `In the Quran`; auxiliary latency log |

`StartupTimingMetric` is **not** used for search — it would measure process
start, not query-to-results. The duration is an auxiliary
`BeautifulQuranBenchmark` log line (`SystemClock.elapsedRealtime`), not a
shipped metric and not a phone claim until a physical run exists. It includes
UI Automator input/detection overhead. Focusing the field happens in setup and
warms the compact concept asset, but the full word index remains cold.

Page turns and dial jumps size the swipe from the display (no 400 px
constants). They never click a guessed pixel for the return roundel.

How the journeys find things (`Journeys.kt`), so a UI change can be matched:

- **Cover.** A fresh install holds the cover until its first content fill
  lands; the board's description names the download until it reads
  `The Noble Quran — touch to open`. The harness waits for that (up to 3 min),
  taps it, and waits for the cover to leave. It never taps into the splash.
- **Settled taps.** The paper stack keeps neighbouring sheets composed, so a
  sheet's rows are in the tree while it still turns. Every tap first waits for
  its target's bounds to hold still (`waitForStable`), and a node the UI
  replaces meanwhile (search results arriving) is looked up again.
- **Section labels** are set in small caps (`SectionLabel` uppercases the
  string), so `RECITER` / `LAYOUT` / `VIEW` are matched case-insensitively.
- **Choices are confirmed.** Reciter rows and the Customize choice words carry
  `selected` semantics (reported to accessibility as checked); each pick waits
  for it. View's `Arabic` is found below the `VIEW` label, scrolling Customize.
- **Search field.** `Search` is a contentDescription on a field that merges its
  descendants, so Compose reports it on a child node of the EditText, not on
  the EditText itself (true before and after the state-based field migration).
  The harness sets text on the EditText that holds the label.
- **Dial.** The mushaf dial's grab strip carries test tag `mushafPageDial`,
  surfaced as a resource id (`testTagsAsResourceId` on the activity root); the
  swipe runs along its centre line.

Every measured and collected journey takes an iteration override. For a quick
end-to-end check of the harness itself (emulator numbers are not evidence):

```bash
./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest \
  -Pandroidx.benchmark.enabledRules=Macrobenchmark \
  -Pandroid.testInstrumentationRunnerArguments.iterations=1 \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR
```

Gradle uninstalls the app after a run, which drops any recitation cache. To
smoke-test `longAyahRecitation` on an emulator, install both APKs and drive it
with `adb shell am instrument -e iterations 1 -e offlineRecitationFixture true …`
so the 2:282 cache from a first, online play survives to the measured run.

```bash
./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest \
  -Pandroidx.benchmark.enabledRules=Macrobenchmark \
  -Pandroid.testInstrumentationRunnerArguments.offlineRecitationFixture=true
```

Limitations, on purpose:

- Physical hardware only. Emulator timings measure the host.
- Recitation fails without the fixture argument and without Alafasy 1:1–1:7
  and 2:282 already on disk.
- These tests do **not** rewrite `baseline-prof.txt`.
- Debug `DevProfiling` spans are debug-only; release benchmarks cannot use
  them as `TraceSectionMetric`. Search latency is the log line above.

Cold-start-only (no recitation fixture):

```bash
./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest \
  -Pandroidx.benchmark.enabledRules=Macrobenchmark \
  -Pandroid.testInstrumentationRunnerArguments.class=com.beautifulquran.baselineprofile.StartupBenchmark
```

Benchmark a release-like build on physical hardware. Emulator timings measure
the host and are not release evidence.

### Comparing two revisions with `gfxinfo`

```bash
./gradlew assembleRelease
adb install -r app/build/outputs/apk/release/app-release.apk
adb shell dumpsys gfxinfo com.beautifulquran reset
# Perform repeated cover ↔ reader and reader ↔ settings turns.
adb shell dumpsys gfxinfo com.beautifulquran > gfxinfo.txt
```

Hold everything constant across both revisions: same device, refresh rate,
thermal state, release APK, navigation path, and gesture duration. `gfxinfo`
confirms frame timing but cannot attribute Compose work — capture a Perfetto
system trace with frame timeline (and Compose tracing where available) when you
need to know *which* work missed the budget.

`scripts/emu.sh perf` on a pool emulator (host GPU, AOT-compiled install) now
runs this app steadily — hundreds of frames, no renderer exits — and is good for
comparing two revisions on the same host load. The failure
below was seen on the old software-rendered, display-less setup. Still never attach a numerical
frame claim from an emulator as release evidence; the CPU side is the host's.

That setup's renderer terminated mid-gesture (both `swiftshader_indirect` and
`swiftshader` have exited with status 139 after rendering, and the host backend
cannot create an EGL display in a headless session), which yields `No process
found` rather than a measurement. Emulator-renderer instability is not an app
regression, and a fabricated before/after must not enter the performance record.

## Local log export

Developer → **Log export** is available in debug and release builds on every
supported API. Tap it to start, reproduce the issue in the reader, then return
to Settings and tap **Stop and share log**. Recording stops and offers the share
sheet automatically after three minutes. **Share latest log** reopens the
chooser if it was dismissed. Nothing is sent until a destination is chosen.

The single `bq-log-*.txt` attachment contains build/source and device metadata,
reader mode/layout/font/theme, output-device type (without its personal name),
calibration/tuning, reciter changes, taps, playlist/discontinuity events and
Paper shader/fallback choices. While recording, the playback service samples
its actual player every 100 ms on the same monotonic clock as the reader's
MediaController and V2 sample/frame replay. Exact used timing triples and their
fingerprints are embedded; a provider fetch is not needed to replay the log.
Settings at both endpoints and relevant changes during capture are retained.

This capture starts no ART method sampling or system trace, and records no
microphone audio or screen video. Its clocks can identify an internal mismatch;
they cannot measure when sound reaches a speaker or headset. Pair a log with an
audio screen recording when physical output timing needs verification.
Recording is bounded to 6,000 samples, 24,000 highlight frames and 12,000 named
events, with truncation counts reported. Encoding and file writing run off the
main thread. Only the three newest log files are retained in the share cache.

Every export ends with **frame timing**, measured by the platform per frame
(`FrameMetrics`, via `FrameLog`): for the recording, and for the **launch
window**, the first 60 s of the process, which is recorded without being asked
so a cold launch and its first chapter open are in the export even when Log
export is only pressed afterwards. Each section gives percentiles and missed
deadlines, one line per page turn (`stackSettleStart` to 400 ms after
`stackSettleEnd`), the slowest frames split into UI thread (delay, input,
animation/recomposition, layout, draw), render thread (sync, command issue —
where shader compiles and glyph uploads land — swap) and GPU, each with the
event just before it, then every frame as one CSV line. To capture a slow cold
open: force-stop the app, launch it and open the chapter within a minute, then
go to Settings and tap **Log export** twice (start, then stop and share); the
launch window is kept for the life of the process. Outside the launch window
and a recording nothing listens to frames.

1. Enable Developer by tapping the app mark three times.
2. Tap **Log export**, return to the reader, and reproduce the discrepancy.
3. Include natural verse transitions, a first-word tap, or a reciter change
   when those distinguish the problem.
4. Return to Settings, tap **Stop and share log**, and choose a destination.

Normal use records no log, and notes, bookmarks and credentials are excluded.

## System profiling

`DevProfiling.recordSystemTrace` remains available to development tools for a
ten-second performance capture with frame callback intervals, main-thread
stacks and named marks. API 35+ requests a system trace through Jetpack
`SystemTraceRequestBuilder`; older versions use ART method sampling. Platform
rejection still allows the text report to share. Trace delivery has a bounded
30-second wait after recording ends.

Release captures are opt-in. Automatic ceremony traces and Android 17
cold-start / fully-drawn triggers remain debug-only. On API 37,
`TRIGGER_TYPE_COLD_START` records until `Activity.reportFullyDrawn()` or its
timeout; `TRIGGER_TYPE_APP_FULLY_DRAWN` captures that milestone. Automatic
trigger capture depends on the system background trace being active.

Named milestones (`coverReady`, `warmStack`, stack drag/settle, …) correlate
interactions with the log. Synchronous `DevProfiling.trace` spans attribute
startup, search, and English pagination while tracing is enabled; never wrap
suspend points because `beginSection` is thread-local. Release stack names
are obfuscated: retain the matching build's `mapping.txt` for retracing.
Frame callback intervals indicate missed callbacks, not GPU render duration;
use Perfetto's frame timeline for a full attribution.

During recitation, explicit captures also sample the live tarjīʿ tap and active
eligible word at most ten times a second. `tarji tap` records the PCM hop count,
gain, output delays and tuning switches; `tarji word` records acoustic ownership,
the admitted crest, the light the voice asks for and its smoothed glow — all
read at the ear's position, as the paint is. To diagnose a missing glint,
return to the reader and replay that word during the recording window.

Open a system trace from the advanced performance capture in
[Perfetto](https://ui.perfetto.dev/).

Result paths and errors also appear in `adb logcat -s BeautifulQuranProfile`.
For repeated local requests, disable
rate limiting and keep temporary results:

```bash
adb shell device_config put profiling_testing rate_limiter.disabled true
adb shell device_config put profiling_testing delete_temporary_results.disabled true
# API 37 cold-start triggers also need a running background trace:
adb shell device_config put profiling_testing \
  system_triggered_profiling.testing_package_name com.beautifulquran
```

Restore after the session:

```bash
adb shell device_config delete profiling_testing rate_limiter.disabled
adb shell device_config delete profiling_testing delete_temporary_results.disabled
adb shell device_config delete profiling_testing system_triggered_profiling.testing_package_name
```

Profiles remain on the test device until removed. They must never be committed
because they can contain detailed execution data.
