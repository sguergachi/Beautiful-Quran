# Architecture

How Beautiful Quran is put together, and why each piece is the way it is.

## The one-sentence version

A **prepackaged SQLite database** of Quran content and independent timings,
plus **separate authenticated word/QCF and repeat-timing caches**, feed a **Compose
app** whose signature feature — words lighting up in time with the
reciter — is driven by a **pure-function sync engine** polling a **Media3
player** 30 times a second.

```
tools/build_db.py  (offline generation; committed asset verified in CI)
   quran-json (npm) ─┐
   quran-align zip  ─┼─► validate, align, pack ─► data/quran.db
   QAC morphology   ─┘   (roots / lemma / POS — see ROOT_VIEWER.md)
                                                        │
app (runtime)                                           ▼
   QuranDatabase ── copies asset once, opens read-only SQLite
   QfContentCacheDatabase ── atomic word/QCF rows and sync tokens
   QfTextRepository ── one per tafsir or translation the reader asks for, each its own file,
                       kept in parts named by their content (TextStore)
   QuranRepository ── joins authenticated cache fields with bundled reader rows
   SettingsRepository ── SharedPreferences behind a StateFlow
   PlayerController ─┬─ MediaController → PlaybackService (ExoPlayer + cache)
                     └─ PlayerUiState StateFlow (what's playing, where)
   HighlightEngine ── pure: (segments, positionMs) → active word position
   OutputLatency ── manual clock correction; AudioOutputRoutes watches the track's actual device
   VerseReading ── the verse's MP3 through native/quiet, once: pauses (EnglishPauses) and voice (TarjiVersePulse → lightGraph)
   VoiceTapAudioProcessor → VoiceEnergy ── the Tarjīʿ Lab's recorder; counts samples otherwise
   ViewModels ── HomeViewModel, ReaderViewModel, SettingsViewModel, …
   UI ── four sheets (Bookmarks, Home, Reader, Settings) + ink-bleed overlays
         (notification prompt, Root Word Viewer, Timings Lab)
```

Everything pure lives in the `:shared` Kotlin Multiplatform module. Android
depends on its JVM build; the web imports the same code compiled to
JavaScript ([KOTLIN_MULTIPLATFORM_PLAN.md](KOTLIN_MULTIPLATFORM_PLAN.md)),
and runs `native/quiet` as WebAssembly ([WEB.md, The voice](WEB.md#the-voice)).

## Principles

[HighlightEngine V2](HIGHLIGHT_ENGINE_V2_CONTRACT.md) owns runtime sync on
Android and web. One coherent playback stream feeds pure `HighlightSync`,
which projects a display-frame clock. Arabic, English, repeat, and wasl washes
use captured media windows; follow/voice retain their distinct heard-clock
policies. Normal use records nothing. Explicit developer log exports include
bounded local sample/frame replay with exact timing fingerprints. V1 remains
a diagnostic comparator. Physical speaker/Bluetooth accuracy is a separate
release acceptance check.

1. **Offline-first reader.** The released reader still has no accounts,
   analytics, or client API keys and works in airplane mode using the verified
   bundled text and word timings, and cached audio. Recitation audio uses
   a 1 GB listening cache; explicit downloads keep chapters on the phone.
2. **The data pipeline is a build step, not app code.** Everything fragile
   about data (different word segmentations, a diagnostic prefix in an upstream
   release, basmalah offsets) is resolved by the canonical Python pipeline with
   validation and logged diagnostics. Repeat topology is generated, repaired,
   and audited by the maintainer before it ships; repair logic never enters a client.
3. **Purity where correctness matters.** The sync engine (`HighlightEngine`)
   is a pure function over immutable data — trivially unit-testable, no
   Android dependencies.
4. **Small over clever.** No Hilt (a hand-rolled ViewModel factory over
   Application-scoped singletons), no Room (a 100-line raw-SQLite wrapper),
   no navigation library at all (the four sheets are a hand-rolled paper
   stack in `MainActivity`). Every dependency earns its place.

Approved English prose mappings have a separate text-free asset and full
edition manifest. The offline [alignment ledger](ENGLISH_ALIGNMENT_LEDGER.md)
compiles fully reviewed verses. The reader validates each record against its
exact typeset text and Arabic slots before caching it. The initial artifact
is empty: every verse remains a mapper fallback and semantic accuracy is
unestablished. Word-card English is a separate corpus.

The separate AI-reviewed artifact is a developer experiment, off by default.
Settings → Developer → AI-approved English mappings enables it only while
developer mode is active. Valid human-reviewed records take precedence; absent
or stale AI rows retain the mapper. Both English wash and tap/follow use the
same selection. AI decisions never count as human review or blind gold.
The AI corpus covers every An-Nur, Al-Furqan and At-Taghabun translation verse, plus three
retained regression verses, and is published incrementally as the chapter runner banks
reviews (2,526 verses / 76,178 printed tokens so far). Verses without an approved row
fall back to the mapper. Word-by-word mode keeps its existing mapping path.

### Hizb audio openings

Murattal recordings at a ۞ may contain a long opening pause, sometimes with
a fragment before it (Hani 4:58). The playback service resolves these entries
from reviewed default timings before preparing the queue. `HizbMediaSource`
changes only the timeline's default entry position, so automatic advance,
verse restart and repeats enter there before any opening PCM plays. Duration,
word timings, explicit word seeks and the file clock stay intact. The reader
does not poll and seek after playback has begun; that exposed fragments and
could interrupt or replay an attack.

The entry is known before preparation too: `HizbMediaSource` supplies its own
initial timeline instead of Media3's placeholder. With the placeholder, a
verse played directly (or seeked to before its file is prepared) starts at 0
and `MaskingMediaSource` moves it to the default entry on preparation without
reporting a discontinuity. The UI then saw 0 → 3933 ms unannounced, and the
highlight clock's settle guard snapped the first words full.

The entry leaves 350 ms before the first-word voice mark and requires at least
500 ms of removable opening. A highlight mark is not an audio edit: Hani 4:148's
quiet table says 4283 ms, while the current EveryAyah MP3 has sound from about
3991 ms (`ffmpeg -af silencedetect=noise=-40dB:d=0.08`). The pre-roll preserves
that attack. Ordinary verses, Mujawwad and Muallim retain their full openings;
Timings Lab disables the default entry adjustment so its complete file remains
available. No timing asset is rewritten by this playback policy.

> **Quran Foundation Content API.** Android and web use authenticated
> Production Content Sync through a narrow Cloudflare Worker. QF credentials
> remain server-side; the clients retain only local content and an opaque
> checkpoint. Operational and remaining content-license gates live in
> [QF_CONTENT_SYNC.md](QF_CONTENT_SYNC.md).

### Provider boundaries

```text
word/QCF: Android / web ── fixed-path Worker ── authenticated QF Content Sync
                               │
                               └─ atomic 6-day/7-day device cache

word timing: our alignment of each recording ── offline build pipeline ── quran.db / web static corpora

older app versions: authenticated QF Content Sync ── reviewed timing views ── /api/timings/<id>
```

The Worker sends no account, reading position, search, bookmark, note, or device
identifier. It exposes three fixed word/QCF resources, five fixed verse
supplements, and, for app versions from before the switch below, six fixed
complete-reciter timing views. Each client validates all 77,428 words and every QCF
page-font codepoint run before one atomic cache publication.

Repeat timing never consumes raw QDC or performs audio analysis in a client.
`tools/build_db.py` runs the canonical cleaner, clock rebase, corrections,
repairs, and physical finalizer. Android and web then read identical rows from
the bundled asset (web: one static corpus per reciter, made from it).

Until `quran-v80.db`, Alafasy, both Murattals of Al-Husary and Al-Minshawi,
Abdul Basit's Murattal, As-Sudais and Ar-Rifai were timed by Quran.com and
downloaded per device. Our own alignment replaced all six in `quran-v81.db`
(see [QF_TIMING_PARITY.md](QF_TIMING_PARITY.md#our-own-timings-replace-them)).
The Worker keeps serving the six views so installed versions go on working.

### Runtime content read path

For word gloss, transliteration, and QCF layout, both clients:

1. Restore a local snapshot only while its source age is no more than seven days.
2. Bootstrap/incremental sync in the background on launch and resource open.
   Revalidate after six days so a normal retry window remains before day seven;
   launch and network-restored hooks first inspect the local checkpoint, so a
   current cache makes zero API calls. If a due refresh fails offline, both
   clients retry automatically when connectivity returns.
   A missing or expired word/QCF cache keeps the cold-start mushaf cover up
   until a refresh succeeds, retrying transient first-load failures with bounded
   backoff; a fresh/still-readable cache makes zero API calls. The first authenticated bootstrap reports completed
   requests on the cover's gold progress rule; neither tap, back, nor a
   paper-stack swipe can expose an unprepared reader. While the cover remains closed, Android parses all
   77,428 cached QF word rows into its process-lifetime lookup maps and opens
   and verifies the complete bundled SQLite file into its native page cache;
   the first chapter therefore does no deferred cache work. Web already
   retains the complete sql.js database buffer. The cover opens only after
   local preparation and the runtime-cache decision finish. A failed due refresh
   releases the reader only while the previously committed cache remains current.
3. Validate full-corpus coverage, then commit snapshot rows, source age, and the
   new opaque token atomically. A failed page, partial snapshot, parse, or write
   preserves the prior token and rows. Android's short “Quran cache refreshed”
   system toast is emitted only after that successful atomic commit.

Android stores authenticated rows in `qf-content-cache.db`; opening/migration
and the launch checkpoint decision run on the background IO scope so the first
cover frame does not wait on SQLite. The browser uses IndexedDB. Neither cache
is part of Git, the APK, or the Pages artifact. After
bootstrap, the saved opaque Content Sync token yields native row upserts/deletes
or a snapshot only for an invalidated resource. Snapshot replacement, mapping,
full-corpus validation, and checkpoint advancement share one transaction; a
failed update leaves the prior readable cache untouched. Android spools large
snapshots to temporary files, parses them into SQLite one record at a time, and
persists a typed reader view for fast later launches; temporary files are
removed after success or failure. Five ordinary verse
supplements correct known transliteration-resource ownership errors and are
purged from persistent storage if the cache passes one week.
Developer Mode shows the selected resource's state, next refresh, seven-day
limit, last failure, and the exact number of API requests made in that process
or browser session. The cold-start cover reports requests as they start, then
switches to save status after the complete 77,428-row snapshot is validated and
while it is committed atomically.

## The data pipeline (`tools/build_db.py`)

Sources (all fetched over HTTPS, cached in `tools/.cache/`):

| Source | Provides | Why this one |
|---|---|---|
| `quran-json` (npm) | Uthmani Unicode text, Saheeh International translation, surah metadata | Tanzil-derived, verse-keyed, no auth |
| Quran Foundation authenticated Content API (runtime only) | Per-word English gloss, transliteration, QCF V2 layout, page | Three Content Sync resources are joined and validated in the device cache; never committed to `quran.db` |
| `cpfair/quran-align` release zip | Word-level timestamps per reciter, CC-BY 4.0 | One-pass reference for the private QF views and the audits; no shipped voice uses it any more |
| Qur'anic Universal Audio v3 | Repeat-aware word timestamps for Yasser Al-Dosari, CC-BY 4.0 | Whole-surah annotations rebased by exact MPEG-frame matches onto the streamed EveryAyah clips; archive digest and complete output corpus are locked |
| `tools/reciter_align` artifacts in `tools/timing_sources/` | Word times, **repeats included**, for every voice but Yasser's | Our own alignment of the exact audio streamed, by two recitation models with a third as arbiter |
| Quran Foundation `chapter_recitations` Content Sync (private) | The six views older app versions download | Nothing of it is in a release asset. Legacy QDC inputs remain an audit reference. See [QF_TIMING_PARITY.md](QF_TIMING_PARITY.md) |
| everyayah MP3 ranges | Leading-silence and duration measurements in `tools/audio_onsets/` | Some individual ayah files begin with silence. The offline scanner holds the first wash until sustained voice without moving valid later word boundaries, and records each file's length as the ceiling no timing row may cross. |
| Quranic Arabic Corpus (QAC) v0.4 | Per-word root, lemma, POS, morphology; root concordance | Standard open Quranic morphology / root dictionary. Powers the [Root Word Viewer](ROOT_VIEWER.md) |

`RECITERS` in `build_db.py` is the canonical audio catalog. A voice enters it
only when its word timings match the exact EveryAyah recording the app streams.
The 2026 expansion therefore keeps Yasser Al-Dosari, Abu Bakr Al-Shatri,
Mohammad Al-Tablawi, and the available Mujawwad / Muallim performances while
excluding popular voices whose complete timing corpus uses a different audio
clock. Seven more carry our own alignment of their audio (below), and six of the
expansion's voices were later re-timed the same way for their repeats. The result is 20
recitations, all with word highlighting. New corpora
are pinned by source SHA-256 and by one hash over all 6,236 output rows; later
edits to any shipped row still require the ordinary per-row acoustic verdict.

Yasser's QUA annotations use a whole-surah clock, while playback uses separate
EveryAyah files. `tools/timing_sources/yasser-everyayah-clock.json` records the
exact source-frame origin of 6,231 clips and retains every full or partial
occurrence physically inside each clip. Five clips that cannot be byte-matched
use committed two-model forced-alignment evidence instead.

**Tawfeek As-Sawaigh** is on no per-verse source. His public whole-surah MP3s
(mp3quran.net) are never re-hosted or re-encoded: each verse is a byte range of
the one source file, listed in the `audio_clips` table (`start_byte`, `end_byte`,
`lead_bytes`, `trim_samples`; `reciters.rangeSourced`). `tools/build_verse_index.py`
cuts only at MP3 frame boundaries, in silence where the recording has any. The
player asks the CDN for that range (`VerseClipDataSource` on Android,
`installVerseClipFetch` on web). Each range starts with the frames that seed the
bit reservoir, silenced on the fly (`Mp3LeadSilencer`; `silenceLead` on web), and
one warm-up frame decoded for real, so the verse's first frame decodes exactly
as in the surah file. On Android the stream is prefixed with an ID3 `iTunSMPB`
tag (`gaplessHeaderFor`): Media3 trims the decoded lead and the platform
decoder's 529-sample padding, and verses played back to back are the recording,
sample for sample, so a seam inside connected recitation cannot be heard. A seam
from one verse into the next of the same surah (`sampleExactSeam`) skips
`VerseSeamAudioProcessor`'s fade and bridge, which exist for separately recorded
EveryAyah files; every other seam keeps them (the basmalah into a chapter, a
repeated verse, a wrap, the pause between verses), since those end on a cut.
Media3 applies the trim only when a file starts, so after a seek inside a verse
the processor trims the same encoder delay itself (`seekTrimFrames`), or the
recording would run 40–80 ms behind the words. The web has no such trim and
silences the whole head instead, so it delays that reciter's word times by the
head (`verseClipHeadMs`). The URL pinned for each surah carries its byte size,
and playback refuses a source that has changed. `tools/verify_verse_slices.py`
proves the exactness for all 6,236 slices, and `VerseClipSeamCaptureTest` with
`tools/check_verse_seams.py` (back to back) and `tools/check_verse_seek.py`
(a seek inside Āyat al-Kursī) prove it for the real player and decoder on a
device. Cached verses are keyed by URL, so a change to the ranges or their source
(or to `VERSE_CLIP_FORMAT`) drops the cached and downloaded copies on next
launch, before a download may resume (Android `dropStaleVerseClips`; web
`dropStaleVerseClips` in `verseClips.ts`).

His word times are our own: `tools/reciter_align` (see its README) aligns the same
recordings to the canonical text and commits one hash-pinned artifact,
`tools/timing_sources/tawfeek-alignment.json.gz`. A first pass over the whole surah
(MMS-300m) found the istiadha and basmala he says at section breaks and cut the
verses; each slice was then heard on its own by the two phoneme models trained on
recitation that time every other voice, and the recording cut again from what they
heard (`reciter_align/slices.py`). No third-party timing data is
involved, so the result ships in the public repo, the APK and the web build.
Audio is from mp3quran.net, credited in-app. Run on quran.com's own whole-surah
files for three of our other reciters, it matches their word starts to a median
of 30-40 ms with no constant bias. The one systematic miss it had was idgham: the
word a tanween or nun merges into started after its ghunna, up to 0.8 s late. That
is fixed in its text form (see the aligner README).

**Saad Al-Ghamdi, Maher Al-Muaiqly, Ahmed Al-Ajmi, Fares Abbad and Ali
Al-Hudhaify** (ids 21-25) are the five most-listened reciters the app lacked, by
Assabile's listen counts (November 2026; Abdullah Al-Matrood ranked above
Al-Hudhaify but no recording of his above 22 kHz exists). EveryAyah carries some
of them only at 40-64 kbps, so four come from QuranicAudio's whole-surah
recordings (160-256 kbps, 44.1 kHz stereo) and stream exactly as Tawfeek does:
`tools/range_reciters.py` lists the range-sourced reciters, and the index
builder, the slice verifier and `build_db.py` read that list. A few of those files
start with a Xing/Info frame, which ffmpeg and the players drop, so the index skips
it too. One (Ajmi 47) also carries a gapless tag, so ffmpeg, whose decode the word
times are measured on, starts 1,105 samples into the frames; the index reads that
skip and keeps `originSamples` on the word times' clock. One (Fares Abbad 2) is VBR,
dropping to 32 kbps for two near-silent frames, and Android's MP3 extractor seeks
inside a stream by its first frame's bitrate, so a slice never holds two bitrates:
the indexer moves its start or end past them, never into the verse's words, and the
verifier fails any slice that mixes them. Where two verses run together and the first
ends in tanween said as a nasal, the seam keeps 200 ms of it (`TANWIN_TAIL_MS`; not
before lam or ra, where the n assimilates whole), but never reaches the next word's
attack: where that follows at once the n is carried onto it and already inside the
aligned word. Re-cutting a shipped reciter's seams moves no word in the recording but
re-clocks its rows; `tools/audit_slice_reclock.py` proves that and records the
two-model review the timing-delta gate needs (Tawfeek's 28 rows, 2026-11-29). Maher Al-Muaiqly's best
complete recording is EveryAyah's own 128 kbps clips, so he streams like the other
EveryAyah voices and only his timings are ours: `reciter_align join` lays a surah's
clips end to end with a second of digital silence between them, `align --clips` aligns
each clip on its own to its own verse (aligned as one recording, words crossed into
neighbouring clips: EveryAyah's 2:258 file also holds all of 2:259), and
`load_clip_alignment_timings` takes every word back to its own clip's clock.

**Noreen Muhammad Siddique** (id 26) streams and is timed exactly as Ghamdi is, from
Naqaa Studio's 2020 murattal on QuranicAudio (128 kbps, 44.1 kHz stereo). Every complete
recording of his is in the riwaya of ad-Duri ʿan Abi ʿAmr, not Hafs. The words and their
order are the same, so the aligner places Hafs words on his reading. Where the riwayas say
a word with other vowels or letters (imala, an eased hamza), the letter models still place
it: his share of weak words (3,953 of 80,033) is in the Hafs reciters' range, and all
6,236 slices verify sample-exact. Verse slices are cut at the Hafs verses the words fall
in, whatever verse count he pauses by.

### Riwayas: the words follow the reciter

`reciters.riwaya` says which reading a voice recites (`hafs`, or `duri` for Noreen), and the
reader writes the Quran's words in it, in that reading's own face, wherever they are shown:
scroll, Mushaf, bookmarks, sharing and the word viewer's heading. Changing the reciter
changes the words and their timings together.

- `tools/riwaya_text.py` takes the King Fahd Complex's ad-Duri text (`UthmanicDouri` 2.0,
  pinned by SHA-256) and lays it on the app's word slots. 77,422 of his 77,426 words sit one
  to one; the few divided otherwise are listed there. `riwaya_words` holds only the 16,326
  slots written otherwise than in Hafs, so timings, glosses, roots and pages serve both.
- Two of his words may share a slot (72:16 `وَأَن لَّوِ`, joined by U+00A0) and one may span two
  (40:26, 73:20): the second slot is then an empty string and draws nothing;
  in the word-by-word row the first carries the English of both (`wordTiles`).
- What stays the app's own: verse numbers and divisions, the 604 pages and their lines, the
  ۞ marks, search, the root viewer's occurrence lists, the verse translation and the English
  Mushaf.
- Where the reading means something else, the word's English is the reading's own (1:4 "King",
  not "Master"). It comes from Quran Foundation's Qira'at API through the Worker, never in the
  APK (QF_CONTENT_SYNC "English of another reading"). 210 slots have it. The other changed words
  mean the same, or the API has no English for them, and keep the usual gloss.
- The Latin is ours: `RiwayaLatin` spells the reading's word by the rule the downloaded Latin
  follows, and is used only where that rule gives the downloaded spelling for the Hafs word (all
  but about 500 of 77,428). It changes about 1,300 slots. Imālah and eased hamzas have no Latin sign.
- `Word.hafs` and `Word.hafsTranslation` keep what Hafs says, which the reviewed English
  alignment is bound to.
- On a Mushaf leaf the ad-Duri words are Unicode text where the print's page glyphs were
  (`MushafCatalog.writtenIn`). Web keeps one reading for the whole book
  (`repository.writeForReciter`, `:root[data-riwaya]`).

The **canonical word segmentation** is the space-split of the Uthmani text.
The other two sources are mapped onto it by position:

- QAC/canonical and QCF disagree on word boundaries for exactly **10 of 6,236
  ayahs**. Explicit span rules preserve the QCF glyph owner and gloss positions;
  any topology change fails the cache update instead of shifting later words.
- Timing files use 0-based word indices; the pipeline converts to 1-based
  positions, drops segments that point at basmalah words prefixed to
  first-ayah audio (`adjust_segments`), clamps overshoot, and **fails the
  build** if a reciter's coverage drops below 6,000 ayahs.
- The pinned quran-align Sudais file contains a build diagnostic before its
  otherwise complete JSON array. `parse_alignment_payload` accepts only that
  known narrow shape; coverage and the locked archive digest still gate it.
- **TimingEngine V1.5** gives each timing source one job: qdc supplies repeat
  topology, quran-align supplies the streamed-file clock and monotonic fallback,
  and measured audio supplies physical limits. `tools/build_db.py` runs
  `rebase_qdc_clock` and every canonical correction/repair/finalizer offline
  before the database can reach a client. Full detail:
  [REPEAT_HIGHLIGHTING.md](REPEAT_HIGHLIGHTING.md).
- `clean_qdc_artifacts` produces one topology candidate from local structural
  evidence. Generated CTC rows then change only differing spans; verified
  same-word repeats are restored per position and multi-word re-says cannot be
  flattened. Ambiguities that topology cannot decide live as small typed
  operations in `tools/timing_corrections/`, never as replacement ayah rows.
- `tools/detect_audio_onsets.py` scans up to the opening eight seconds of the
  exact everyayah files the app streams. It retries a larger byte range when
  the first range ends during silence, rather than treating ffmpeg's
  end-of-input flush as voice. Silence must sustain for 80 ms to register;
  voice onsets of at least 250 ms are committed as compact evidence under
  `tools/audio_onsets/`; `build_db.py` clamps the first wash to that onset after
  the complete row is on the MP3 clock, leaving words 2 onward unchanged. If
  word 2 itself predates the voice, a repeat-aware row is projected into its
  quran-align file-clock window; only a monotonic fallback may shift as a whole.
  The onset is recorded separately as immutable MP3 metadata.
  The repository reapplies that clock to on-device Timing Lab edits, so a saved zero-based
  row cannot restart the wash during encoded silence. `ffmpeg` is needed only
  to regenerate the evidence, never to build or run the app.
- The finalizer ships a row only when it covers every canonical word, has
  unique increasing starts and positive non-overlapping spans, begins on/after
  measured voice, and fits inside its exact MP3. It fills holes from a
  same-clock reference only when the splice preserves the source's exact repeat
  signature; otherwise it uses the complete monotonic quran-align row. If
  neither is physically valid, the row is withheld and the reader honestly
  highlights the whole ayah.

> **Changing the DB content requires a version bump.** `quran.db` is a committed
> asset (regenerated by `build_db.py`), and at runtime it is extracted from assets
> to internal storage keyed on `QuranDatabase.DB_FILE_NAME` (`quran-vN.db`). Any
> content change (new reciter, new timings) must bump that suffix or existing
> installs keep the stale cached database.

Bundled output schema (read-only at runtime):

```sql
surahs   (id, name_arabic, name_transliteration, name_translation, revelation_place, ayah_count)
ayahs    (surah_id, ayah_number, text_uthmani, translation_en)
words    (surah_id, ayah_number, position, arabic, translation_en, transliteration)   -- Hafs
riwaya_words (riwaya, surah_id, ayah_number, position, arabic)   -- only the words another reading writes otherwise
reciters (id, slug, name, style, has_timings, riwaya)
timings  (reciter_id, surah_id, ayah_number, segments)   -- segments = "[[pos,startMs,endMs],…]"
data_provenance (key, value) -- explicitly records the timing baseline and replacement path
word_morphology (surah_id, ayah_number, position, root, lemma, pos, features)
roots (root, occurrence_count)
root_occurrences (root, surah_id, ayah_number, position)
```

Morphology tables power the [Root Word Viewer](ROOT_VIEWER.md) (Quranic Arabic
Corpus). Concordance counts and jump lists come from `roots` /
`root_occurrences`.

Timing segments are stored as one compact JSON array per (reciter, ayah)
rather than one row per word: 43,641 verified app-release rows instead of
hundreds of thousands of word rows.

## The sync engine

```
ExoPlayer ──(currentPosition, polled every 33 ms while playing)──►
HighlightEngine.activeWord(segments, position)  [binary search]  ──►
StateFlow<ActiveWord?>  (distinctUntilChanged: emits once per word)  ──►
per-item derivedStateOf in the reader list  ──►  one ayah recomposes
```

- `PlayerController` wraps a `MediaController` connected to `PlaybackService`
  (a `MediaLibraryService`), mirroring player callbacks into a
  `PlayerUiState` StateFlow. Playlists are one `MediaItem` per ayah with
  `mediaId = "surah:ayah:reciterId"`, so `currentMediaItemIndex` ↔ ayah is a
  trivial mapping and ayah-repeat is just `REPEAT_MODE_ONE`. Surahs that open
  with a basmalah preface prepend a dedicated everyayah basmalah clip
  (`mediaId` ayah `0`, URI = Al-Fatihah 1:1 / `…/001001.mp3`) so chapter-start
  playback hears the basmalah before ayah 1; playlist indices shift by one when
  that lead-in is present. Using 1:1 (rather than the optional `bismillah.mp3`)
  keeps the clip inside the guaranteed ayah-per-file layout and reuses its
  word timings for the header calligraphy wash. If it still fails to load,
  `PlaybackService` skips into ayah 1 instead of surfacing a playback error.
  Range-repeat (loop ayah *m*..*n*) is enforced in the
  controller's listener: whenever the player crosses past the range's last item
  (auto-advance, "next", or end of playlist) it seeks back to the range's first
  item.
- Android Back has 2 seconds of coyote time after an actual repeat wrap:
  it restarts the loop's last verse instead of stepping before the first.
  This uses monotonic elapsed time, independent of playback speed or opening
  silence. The first press consumes it; any other seek (including one from the lock
  screen or another media controller, seen in the Media3 discontinuity
  callback), a queue replacement, or a repeat selection clears it. Only the
  echo of the app's own wrap seek survives. The reader still starts its leaf turn from the seek
  intent, so quick subsequent presses follow the requested verse.
- `ReaderViewModel.activeWord` runs the polling loop only while this surah is
  audible (`flatMapLatest` on the playing state) and publishes only *changes*
  (word boundaries), so downstream recomposition happens ~2–3×/sec during
  recitation, not 30×.
- `HighlightClock` never guesses that a large backward position correction is
  a seek. `PlayerController` publishes every authoritative Media3 discontinuity
  to the clock but identifies only seeks/repeats/playlist replacement as new
  ink performances. That Media3-owned ink generation is the word activation,
  so a seek produces one bloom while later position adjustments rebase the
  clock silently.
- `HighlightEngine` holds a word lit through inter-word gaps (karaoke
  behavior), lights nothing before the first word (covers the basmalah lead
  on first-ayah audio) and nothing after the last word ends.
- For repeat-aware reciters, `HighlightEngine.activeInfo` also reports
  `isRepeat` (the active word points back at an earlier position) and
  `highWater` (furthest word reached), which drive the orange second fade and
  keep already-recited words lit during a repeat. See
  [REPEAT_HIGHLIGHTING.md](REPEAT_HIGHLIGHTING.md).
- Word-level accuracy of the source data is ±73 ms on average — inside the
  ~150 ms window that reads as "in sync" to a human.

See [HIGHLIGHT_ENGINE.md](HIGHLIGHT_ENGINE.md) for the engine's model, the
binary search, and the repeat / high-water logic in full. See
[INK_ENGINE.md](INK_ENGINE.md) for `InkEngine`, the thin visual-policy layer
that sits between highlight timing and mode-specific text rendering (word ink
states, repeat wash membership, sweep clamps, and all the feel tuning), and
for the developer-mode Ink Lab that tunes it live.

## The focus engine

Vertical position in the reader — which verse the reader is looking at, and
how to scroll a chosen verse into view — is owned by one component so the
list is never pulled in two directions at once.

```
FocusEngine   ── pure: (viewport, verse geometry) → anchor / placement / glide delta
ReaderFocusController ── holds the LazyListState; the sole writer to it
```

- `ui/reader/focus/FocusEngine` is pure (no Android, JVM-unit-tested like
  `HighlightEngine`). It computes the **adaptive anchor** — a verse that fits
  rests fully in view with a little breathing room; a verse taller than the
  screen has its top pinned so its opening line shows — plus a verse's
  `placement` (above / below / in focus) and the exact pixel `glideDelta` to
  bring it to its anchor. The chapter-opening **basmalah** is a first-class
  focus target: `playbackFocusTarget` resolves the lead-in to
  `CHAPTER_TOP_FOCUS_AYAH` (playlist ayah 0). That key maps to a **dedicated
  LazyColumn item** (the calligraphy block above ayah 1), so lyric-follow,
  placement, and return-to-verse use the same path as any short verse.
- `ui/reader/focus/ReaderFocusController` is the Compose glue and the **single
  writer** to the `LazyListState`. Every programmatic scroll — a selector
  jump, recitation-follow (including the basmalah lead-in), the return-to-verse
  control, the initial continue-listening settle — goes through its one
  `focus()` suspend, which waits for a real viewport before measuring,
  teleports to a doorstep when the target is far off-screen, then glides the
  last stretch by exact pixels. It also exposes the shared read-out
  (`focusedAyah` / `focusedPosition`) the rail and the return control both
  consume.
- Hand-initiated jumps (selector, search, return-to-verse) pass `preRoll` to
  `focus()`. The pure `FocusEngine.planJump` owns the trajectory shape
  (near = full path; far = doorstep + distance-scaled residual up to ~48
  items / 1s). The controller then runs **one continuous home-scroll**
  (`homeScrollStep`): each frame re-aims at the live remaining distance so
  the decelerating glide stays smooth all the way onto the exact verse —
  no rush-then-settle handoff, no chunky end stutter. Recitation-follow
  leaves `preRoll` off but still uses that same continuous home-scroll
  (700 ms soft glide) — never a one-shot `scrollToItem` + animate — so the
  next verse across a mushaf page divider (often not yet laid out) glides
  instead of jumping. Concurrent `focus()` calls are serialized on a mutex
  so a sibling effect cannot cancel the slide mid-flight.
- Opening a bookmark (or another explicit verse target) inside the same paused
  playlist is a manual jump: the held verse yields focus, the playlist seeks
  to the chosen verse without playing, and the transport can then resume from
  that selection. While that chapter is being recited, the same open shows the
  verse with follow off and leaves the voice where it is, as if the reader had
  scrolled there; the return pill leads back. Opens that ask for the recitation
  (`startFollowsVoice`: the play bar, Continue, the chapter-return pill) go with
  the voice instead. A word tap supersedes any pending verse jump and its
  seek-to-zero effect before seeking to the word; a delayed jump effect checks
  that it still owns the request. Scroll, Arabic mushaf, and English leaf word
  seeks share this interaction rule.
- Display settings that reflow ayah heights (reading mode, word gloss,
  transliteration, translation, font scale) recover the pinned verse after the
  LazyColumn remasures, so the reading line stays on the ayah the reader was
  looking at instead of drifting with the resize. A Play intent supersedes any
  older manual-reading recovery. Playback-owned reflow pins the actual media
  ayah rather than the fade-led visual target; when that ayah is now taller
  than the viewport, recovery goes directly to its active word instead of first
  pinning line one.
- Word-level follow is the engine's *secondary* constraint: while follow is on,
  each active word reports its list-viewport bounds and
  `ReaderFocusController.keepWordInView` applies a **bottom-only** reading-band
  correction (pure `wordBandDeltaPx`) so the active line lifts clear of the
  player-bar fold / edge fade. Top margin stays 0 so short-verse reading-line
  anchors are not fought. A correction suspends in its word's `LaunchedEffect`:
  advancing the word, disabling follow, or pausing cancels it even while it
  waits behind a verse glide. Old words cannot queue reverse corrections after
  the next verse lands. Shaped paragraphs wait for a layout of the same text
  before measuring, so content arriving from the cache cannot apply its new
  word offsets to an older paragraph. Word tiles report their full, unclipped
  viewport bounds
  so a line below the fold clears it in one glide; empty or invalid bounds never
  drive scroll. Verse-level `anchorOffsetPx` also takes a bottom
  guard so a near-full-height verse is not parked with its last lines under
  that chrome. A repeat-aware timing backtrack to word one is a fresh verse
  focus event even though its media item and ayah key did not change, restoring
  the adaptive top anchor before the reciter walks the verse again.
- Opening or foregrounding a held session runs one exact word-position restore,
  even while paused. If the ayah is wholly offscreen the controller first
  materializes it; if a tall ayah is already attached it skips the verse-top
  anchor and moves directly to the held word. The request is consumed after a
  real measurement, so normal paused state and end-of-playlist resets cannot
  keep driving scroll. Display reflow issues the same restore directly for a
  visible tall playback ayah, or after the verse-level pin when materialization
  is still needed. The interaction arbiter still makes all of these yield to
  hand scrolling, search, annotation, pending jumps, and the Ink Lab focus
  freeze.
- Re-enabling follow (Play or return-to-ayah), including during a display
  reflow, while the actual playing ayah is tall and still has live geometry
  skips the verse-top anchor entirely and restores the active word directly.
  The verse-first path remains only for wholly offscreen targets that must be
  materialized before their word can be measured.
- Annotation editing uses the same secondary-focus path: the field reports live
  viewport bounds as it grows; `imeAnimationTarget` supplies the keyboard's
  completed geometry before the first focus movement,
  `keyboardOverlapPx` removes any bottom chrome already outside the list before
  `annotationFieldDeltaPx` anchors its bottom on the keyboard-safe line, and
  `ReaderFocusController.keepAnnotationInView` continuously remeasures through
  one slow, direction-locked glide serialized with every other reader scroll.
  Playback continues while writing, but lyric auto-follow yields until the
  editor closes so it cannot pull the field back under the IME.

## Playback

`PlaybackService` is a `MediaLibraryService`: lock-screen and notification
controls, audio focus, becoming-noisy handling, wake mode for streaming, plus a
browsable/searchable catalog of all 114 surahs for Assistant, Android Auto, and
other media clients. Search requests are expanded into the same complete ayah
queue used by the reader. Audio flows through a `CacheDataSource` backed by a
1 GB LRU `SimpleCache` for listening (`cacheDir`) plus a non-evicting keep
tree (`filesDir`) for chapters the reader asked to download. Playback reads
keep first, then listen, and writes only listen. A downloaded ayah is
dropped from listen so the one storage total does not count it twice.
Leftover `filesDir/audio` from the old listen LRU moves onto `cacheDir` once,
before either `SimpleCache` opens; if both trees already contain audio, the
current listening cache wins and the legacy evictable copy is discarded. The
completion marker is written only after relocation succeeds, preventing later
explicit downloads from ever being reclassified as cache. Delete all empties
the live caches in place so playback keeps the same instances. Settings →
Reciters (which absorbed the Download manager, #952) shows total audio storage plus the listening-cache share, but
its chapter catalog reads permanent keep storage only—ordinary listening never
appears as a download. Chapter and reciter Delete preserve the evictable
listening cache; Delete all intentionally clears both trees. Every reciter
starts collapsed; only an explicit tap opens
one. Loading and loaded facts reserve the same row heights, so applying the
initial cache scan changes the ink without moving the page. Each voice is
its select row (name, then style · riwāya, the share kept as a
`keptRing` round the portrait) with,
while open, an All chapters row and then each chapter, all one composable
(`DownloadRow`): a `KeptWheel`, the ring that is also the button, then a name over
its facts. `allChaptersAction` and `chapterActionLabel` pick the wheel's one next
step: Pause while anything fetches, Resume when paused (or, for a chapter, part
kept), Delete once whole, else Download. Nothing on the page is a word to press.
Deleting asks first: a tap on the bin sets `pending`, which turns the bin and
`deletePrompt`, now where the facts were, red; a tap on either deletes. Left
alone, `pending` clears after 4 s (longer if accessibility settings ask). A
part-kept or paused chapter's tap is Resume, so a hold puts up its red bin
(`chapterCanLetGo`), as it does on a part-kept voice's All chapters. The storage
line ends in a bare bin (`ClearMark`), which asks the same way and clears both trees. A
closed voice is its name and its facts, nothing to press. A tap on the voice
selects it; only the chevron opens its chapters (`ReciterChoiceRow`'s `onOpen`,
which the player's picker leaves unset). The
page lists people, not recordings: `reciterGroups` gathers the catalogue by name,
and a reciter with several recordings is a `ReciterRowKind.Group` row over a
`ReciterRowKind.Style` row for each. Everything stored, starred, chosen or
downloaded is still keyed by the recording's own id; a group owns nothing. What
unfolds is a `PaperFold`: the rows stay items of the one lazy list, each asking
its fold how much room and ink it has; while a fold moves the list holds only a
screenful of its chapters, and the rest join, out of sight, once it is still. The
right edge is `ReciterChoiceRow`'s `trailing` column — the disclosure
chevron, centred on the voice — and every line keeps clear of it; the star
is a mark right after the name. The bitrate comes
from the catalogue slug (every slug's rate was measured against its files); the
source is everyayah.com, or the site of a range-sourced voice's `audio_clips`
URL. Open catalog is flush with the names' column,
each chapter's wheel under the portrait
and no rules between them. While a chapter downloads, its line
counts completed/total verses and a percentage in dark page ink, based only on
ayahs already complete in permanent storage. Completed chapters keep their facts
in that dark ink; pausing freezes the count at the last fully stored ayah.
A chapter row is bodyMedium name, then labelSmall verses · size · status.
Every ring glyph is
green, and only a bin that is asking turns red. Pause keeps ayahs
already fetched. Chapter Pause parks only that chapter and the worker continues
with the next waiting chapter. Reciter Pause parks only that reciter’s active
and waiting chapters; queued work for other reciters continues. Each paused
chapter keeps its own progress clock. A Resume that races the cancelled writer
prepends a full retry of that chapter, so the interrupted ayah cannot be skipped
or stranded behind the queue. Disk scans use one serialized refresh path, so
an older concurrent scan can never restore stale controls. Explicit chapter
ownership keeps the shared basmalah while any downloaded chapter still needs it
and removes it after the last owner is deleted.
The voice's Resume continues
paused chapters only and never starts an empty one; the Resume verb already
communicates pause, so the progress line does not repeat “Paused.”
Collapsing a reciter does not reopen it because a download is running.
An ayah counts as complete only when Media3 records its content length and the
cache holds that full length; partial spans stay resumable. A chapter download
also keeps the shared basmalah clip when its playback queue begins with one. Playback
strips Media3's `FLAG_DONT_CACHE_IF_LENGTH_UNKNOWN` so streamed ayahs stay
on disk the same way Download all / Wi‑Fi prefetch already did. Storage
changes and the catalog scan form one visible transition: the affected ring
fades and takes no taps until the post-operation scan is applied. Completion tokens
are revisioned, so an older scan cannot uncover a stale Download / Resume /
Delete state or acknowledge a newer disk change. Delete also cancels and waits
for the affected blocking `CacheWriter` before removing its spans. Pause and
Resume are already authoritative live state, so they remain visible while the
catalog scan catches up; a parked chapter also stays visible through the
resume-to-worker handoff instead of flashing its older catalog action.
An in-flight ayah therefore cannot put bytes back after the refreshed state is
shown.
The first catalog scan likewise shows reciter names with an ellipsis instead
of a false empty state. Chapter rows are lazy, so opening an expanded reciter
does not compose its full 114-row catalog in one frame.

## Android voice / Assistant

Voice support is entirely OS-facing; there is no microphone, speech recognizer,
or Assistant UI inside the app. Three Android surfaces deliberately remain
separate:

- `PlaybackService` exposes the 114-surah Media3 catalog and media-session
  controls, including legacy `MEDIA_PLAY_FROM_SEARCH` fulfillment.
- `shortcuts.xml` exposes classic Google Assistant App Actions that resolve to
  `beautifulquran://` deep links parsed by `AssistantIntents`.
- `QuranAppFunctions.kt` exposes global Android 17 agent actions, while
  `ForegroundAppFunctions.kt` registers activity-scoped navigation and current
  verse context only while `MainActivity` is visible.

All three feed the same repositories, player, settings, and hand-rolled paper
stack used by touch input. They do not create a parallel voice state machine.
Developer-only timing tools are intentionally not agent-controlled.

The implementation inventory, deep-link contract, deterministic ADB tests,
Assistant preview steps, Gemini availability gate, troubleshooting guide, and
definition of full support live in
[`docs/ASSISTANT.md`](ASSISTANT.md). Keep that document current whenever an
Assistant, media-catalog, deep-link, or AppFunctions contract changes.

Continue Listening (`settings.lastSurah` / `lastAyah`) is keyed on the
**playing media item**, never on the reader's fade-led focus target: that target
names the next verse up to `InkEngine.fadeLeadMs` before a note of it is heard.
Writes go through `SettingsRepository.updateListeningPosition`, which touches
only the two position keys and no-ops when the position is unchanged. Those
same keys are the green ribbon's sole source: Home's Continue row, green chapter
mark, chapter-row return, Reader ribbon, and green rail tick share one target.

A reader visit snapshots the stored last ayah: the full green ribbon and green
rail tick remain parked there instead of following bare scroll or focus. Once a
real pause holds past Media3's brief transition dip, that media verse becomes
the stored last ayah and the thinner passive ribbon unfurls onto it. Resuming
leaves the newly placed marker there. The parked state retains both chapter and
ayah, so an in-place mushaf or continuous-reader chapter handoff cannot inherit
the old chapter's same-numbered verse. Green owns the screen-edge
lane while the bookmark cloth or outline stays fixed in a reserved inner lane.
That reservation is Reader-only; Home bookmark ribbons retain their original
chapter-document position. Reader green is inset 4 dp farther toward the edge.
Chapters observes the new stored place after the reader sheet covers it, and a
tap on that marked chapter returns to its parked ayah. This makes silent
reading leave the last-heard marker untouched.
Once a return to Chapters commits and its outer ribbon lane nears the screen
edge, that parked cloth unfurls into the row; an abandoned back swipe does not
spend the reveal.

## UI structure

Four full-screen "sheets", one visible at a time. Navigation is a
hand-rolled **paper stack** (`PaperStackApp` in `MainActivity`): the sheets
sit on top of each other like pages of a book, and moving between them is a
horizontal page turn — draggable, fling-able, with page-turn audio
(`PageTurnSounds`) tracking the live sheet position:

- `bookmarks/BookmarksScreen` — a left-hand index revealed by swiping right
  from Chapters or tapping its exposed ruby ribbon; saved verses are searchable
  and sectioned by collapsible surah headings, and each result jumps directly
  back into the reader.
- `reader/` — verse sheet (scroll) or 604-page mushaf pager (`ReadingLayout`).
  Mushaf pages keep the 604 `qcf_page` boundaries, then balance each page's
  words from `qcf_line` over two additional visual lines (17 on a full leaf)
  for the larger hand; chapter openings remain hard boundaries. Arabic carries
  its page number in the left running head and spends the former lower folio
  band on text. They use the same Hafs +
  `InkEngine` wash as Arabic-only scroll. The pager virtualizes
  to the settled page ±1; ink clocks run on the settled page and, only during
  an automatic turn, the page that owns the voice. Only the current leaf
  accepts a word tap; the pager then holds that leaf against follow until
  the seek lands. Scroll and mushaf hand one another their visible ayah/leaf
  when the reading layout changes.
- `home/HomeScreen` — surah list with search (surah names / `surah:ayah`
  references, plus Quran-wide word hits sectioned by surah with truncated
  expand-in-place lists), a continue-listening card, and a floating playback
  control (paper-native transport) while a verse is loaded in the session;
  opening a word hit flashes that Arabic (and English gloss) word twice with
  the orange repeat wash (directional wash in, dissolve out) on the reader. The reader's
  scrolling `PlayerBar` stays mounted beside the stack: beneath Home until
  playback creates a session, above Home thereafter. It moves away with the
  reader when Settings opens.
- `reader/ReaderScreen` — the follow-along view. Scroll layout is
  `SurahHeader` + one `AyahBlock` per ayah in a `LazyColumn`. Mushaf layout
  is `MushafPager` (604 Madinah pages, same ink). `AyahBlock` renders
  `WordUnit`s (Arabic mode, RTL flow) or one annotated
  `ResponsiveEnglishAyah` (English mode, LTR prose with word ranges for ink
  and taps; repeated source labels for one multi-word English phrase are
  coalesced there, while genuine repeated Arabic words remain repeated);
  `PlayerBar` sits flat at the
  bottom. Floating Back-to / return-to-ayah ornaments share
  `FloatingPaperControl` (enter/exit + bottom inset) with the cover float. All scrolling and verse-position logic routes through the
  focus engine (`reader/focus/`, see below).
- `settings/SettingsScreen` — favorite reciters plus three detail leaves in the
  app's physical paper stack: the full Reciters catalog, Customize, and Download
  manager, reached by tap or horizontal page turn. The catalog independently
  selects a voice with a calligraphic qalam nuqta and gilds favorites; removing
  a favorite removes it only from the main Settings leaf, never from the full
  catalog.
  Customize owns text size, translation visibility, view, verse and
  page numbers, theme, annotations, ayah-selector side, word-by-word gloss,
  with a pinned faded-leaf preview, a full-bleed paper dissolve under it,
  and the collapsed ayah rail on the chosen edge;
  mushaf hides view, annotations, the rail
  side, word-by-word, and verse-number script — the preview is 21:91–92
  as three printed QCF lines scaled to the measure). The main Settings page
  keeps only navigation rows and attributions;
  developer mode unlocks the Timings Lab, the [Tarjīʿ Lab](TARJI_LAB.md), and
  the experimental Mushaf layout (off by default; Customize stays Scroll-only).

Ink-bleed overlays soak **the sheet they belong to**, not a full-screen
layer above the stack: the repeat question and the
[Root Word Viewer](ROOT_VIEWER.md) (default word long-press) live on the
reader sheet; the [Timings Lab](TIMINGS_LAB.md) and the
[Tarjīʿ Lab](TARJI_LAB.md) (developer mode) stay
stack-level because Settings can open them too. Shared primitive:
`InkRevealOverlay`. Media-session notifications are platform-exempt from
`POST_NOTIFICATIONS`, so playback never gates on a notification-permission
prompt.

On a cold start the whole stack sits behind the **entrance cover**
(`entrance/EntranceCover` on Android; `web/src/ui/entrance/` on web) — the
closed mushaf: gilded ornament concentric with the display's corner radii,
the title, and the isti'adha fading in as text, before the cover swings open
onto chapter selection. It is a one-shot ceremony, not a sheet in the
stack; see the entrance section of [DESIGN.md](DESIGN.md).

ViewModels get their dependencies from `QuranApp` (Application) through
`AppViewModelFactory`. Settings changes propagate reactively: e.g.
`ReaderViewModel` observes `reciterId` and reloads timings / restarts the
current ayah in the new voice when it changes on the settings sheet.
The shared reader poll checks that the installed timing publication belongs to
the audio item's reciter before publishing word or follow state. Replacing the
timings ahead of the asynchronous playlist switch therefore cannot expose the
new table on the previous voice; superseded queued publications are rejected.

## Code conventions

- Kotlin official style; Compose function-per-component; one file per screen
  plus a components file where a screen has several.
- KDoc on every non-obvious public type/function; inline comments only where
  the code can't say it (e.g. *why* a state read is deferred to the draw
  phase, *why* lintVital is off for release).
- UI state flows down as immutable data classes; events flow up as lambdas.
- No ripple indications anywhere — taps respond with content motion, not
  Material ink, to preserve the paper feel (see docs/DESIGN.md).
- Tests live where logic lives: the pure engine and the segment parser have
  JVM unit tests; UI correctness is kept reviewable by keeping composables
  small and stateless.

## Build & delivery

CI (`.github/workflows/build.yml`) on every push: verify the committed
`data/quran.db` asset → unit tests. On `master` only, it
continues with **assembleRelease** (R8-minified, resource-shrunk; see
docs/PERFORMANCE.md) → upload artifact → publish the APK to the rolling
`latest` GitHub release. Release builds are signed with the repo's debug
keystore so sideloaded installs update in place; swap in a real keystore
before any store release.
