# Repeat Highlighting (the orange second fade)

This note describes how the reader highlights words a reciter **repeats**, why
the *original* timing source couldn't express repeats, where the repeat-aware
data comes from, and the traps we hit making it ship.

> **Most of this document is history, in chronological order.** Sections below
> narrate a dataset that has since been replaced. Read **Current state** next,
> before you measure `data/quran.db` against any number further down.

## Current state

HighlightEngine V2 derives orange progress from each occurrence's captured
media window. Pauses/buffering freeze active and residual ink; speed changes
continue from the same edge. Consecutive re-says of one word have separate
windows, with no queue or accumulating animation delay. The underlying base
wash remains continuous and completes before its repeat overlay. See
[the V2 contract](HIGHLIGHT_ENGINE_V2_CONTRACT.md).

An old repair can reintroduce a disconnected label the source cleaner already
removed. Repair application now rejects that stale topology after protecting
peer repeats. The Alafasy 28:9 audit reproduces the visible chain jump from word
10 back to 6 and separately reviews the false word-16 lead; see the
[source trace, acoustic proof and corpus dispositions](quality-reviews/TIMING_ALAFASY_28_9_2026-10-28.md).

As of `quran-v81.db` every voice's repeats are bundled and heard by our own
aligner (`tools/reciter_align`); see [QF_TIMING_PARITY.md](QF_TIMING_PARITY.md#our-own-timings-replace-them).
From `quran-v83.db` the last seven that a general speech model (MMS) had timed are heard by the same two
recitation-tuned models as the rest.
What follows describes the six QF voices from `quran-v66.db` to `v80`, whose
views older app versions still download.

The six QF voices obtained reviewed repeat-aware timings
from authenticated Content Sync through the app's Worker. The canonical Python
pipeline combines those ordered occurrences with the EveryAyah clock, existing
corrections/repairs, onset evidence, and physical gates. Every changed canonical
row is acoustically reviewed against the private v65 baseline; rejected or
ambiguous rows retain that reviewed baseline. Clients perform no timing repair.

The complete-reciter copies are committed atomically to Android SQLite or web
IndexedDB and revalidated after six days. They remain readable through provider
outages; explicit withdrawal/access rejection purges the appropriate content.
A first online download is required. Release assets exclude all 37,411 QF timing
rows; 43,648 independent timing rows remain unchanged. The pure highlight and
ink engines still consume the same segment representation and repeat policy.
See [QF_TIMING_PARITY.md](QF_TIMING_PARITY.md) for the transition evidence and
[QF_CONTENT_SYNC.md](QF_CONTENT_SYNC.md) for backend maintenance.

The historical v57 timing table had:

| Fact | Value |
|---|---|
| Timing rows | 43,641 |
| Genuine backtracks (`position < maxBefore`) | 8,947 |
| Segments returning to the historical high-water (`position == maxBefore`) | 4,111 |
| Consecutive same-position pairs | 1,026 |
| Rows with a pair but no lower backtrack | 838 |

**`HighlightEngine`'s repeat test is `position <= maxBefore`, and the `<=` is
load-bearing. Do not "tighten" it to `<`.** Two things depend on it:

1. A genuine **single-word** repeat is two same-position segments — that is the
   only shape it can have. Ear-confirmed example: Hani
   **4:163 word 20** (1180 ms + 1510 ms).
2. A multi-word chain's **final** word returns to the high-water rather than
   below it (Mishary 2:14 replays 7…11; that closing `11` equals `maxBefore`).
   Under `<` the chain would drop its last word.

Alignment artifacts that *would* read as false repeats are stripped by the
**offline build normalizer**, by duration and ratio rather than adjacency — see
[Cleanup](#false-repeats-the-qdc-artifacts-we-scrub). Anything surviving into a
release database is data the pipeline judged real. If a specific row is wrong,
ear-check it and fix its class in `tools/build_db.py`; never with an engine-wide
heuristic or a client-side repair.

## What it is

Reciters often repeat a word or phrase — most obviously in teaching (*muallim*)
recitations, but also in ordinary *murattal* for emphasis or breath. The normal
follow-along highlight is a one-way karaoke sweep: each word lights once, in
order, and holds. It has no way to say "he just said that again."

The repeat feature adds a **second, orange fade**: when the recitation jumps back
to re-recite an earlier word, that word blooms in orange (`QuranAccents.repeatInk`)
as it is said again, riding on top of the already-lit ink, and then **dissolves
back to the standard ink** once the recitation moves past the repeated stretch.
Nothing dims backward; the orange is a transient overlay that marks "this is a
repeat," then fades.

## The data problem: quran-align can't encode repeats *(history)*

Our original timing source is [`cpfair/quran-align`](https://github.com/cpfair/quran-align):
a **one-pass forced aligner** that maps each Quran word to exactly one time span,
in order. A repeat would have to appear as a segment whose word index goes
*backward* (`… 9 10 11 7 8 9 10 11 12 …`). A one-pass aligner structurally cannot
emit that.

We confirmed this empirically **against the DB as it stood in July 2026** (37,415
rows, quran-align only): a real repeat shows a segment `position` dropping below a
previously-seen position, and there were **zero** such backtracks. (The only 30
non-monotonic rows were a benign tokenization artifact — a duplicated final word,
time-contiguous, identical across all reciters.) So the orange fade was a **data**
problem, not a rendering problem.

> **Every number in that paragraph is dead.** It describes the pre-qdc dataset,
> and it is kept only to explain *why* the qdc import happened. The current
> counts are in [Current state](#current-state); a same-position pair in today's
> data is a real repeat, not the old artifact. Reading this section as live state
> and then "fixing" the engine's `<=` deletes ear-confirmed repeats — that has
> already happened once in review.

## The data solution: quran.com `qdc` segments

The quran.com audio API preserves repeats. Its per-verse segment data uses the
same `[word_index, start_ms, end_ms]` shape we already parse, **except the word
index backtracks** when the reciter repeats.

```
GET https://api.quran.com/api/qdc/audio/reciters/{id}/audio_files?chapter_number={n}&segments=true
```

Two facts make this a drop-in source rather than a new recording to license:

1. **Same audio.** The `qdc` audio for these reciters is the *same everyayah
   recording the app already streams*. We verified by duration: everyayah
   `Alafasy_128kbps/002014.mp3` is 23.71 s and quran.com's 2:14 window is
   23.77 s; Hani 2:16 is 18.89 s vs 19.15 s. The small delta is gapless-file
   silence trimming.
2. **The repeats are real.** quran.com's murattal backtracks are not alignment
   noise: the repeated words occupy substantial, contiguous, non-overlapping
   time. This was **ear-confirmed** for Mishary — in `002014.mp3` he audibly
   recites words 7–11, then says 7–11 again (ayah-relative ~6.4–10.6 s, then
   ~10.6–16.5 s).

### Per-reciter availability

Sampled backtrack counts across ~765 ayahs per reciter (quran.com recitation id
in parentheses). "Encodes repeats" = has backtracks. Enabled reciters were
ear-verified (Mishary 2:14, Hani 2:16); **verify the rest before enabling.**

| Our reciter | qdc id | Encodes repeats? |
|---|---|---|
| Mishary Alafasy (murattal) | 7 | ✅ enabled, ear-verified |
| Hani ar-Rifai | 5 | ✅ enabled, ear-verified |
| Al-Husary (murattal) | 6 | ✅ enabled (not ear-verified) |
| Al-Husary — **Muallim** (teaching) | 12 | yes, unused: our own alignment (below) |
| AbdulBaset (murattal) | 2 | ✅ enabled (not ear-verified) |
| Minshawi (murattal) | 9 | ✅ enabled (not ear-verified) |
| Minshawi (mujawwad) | 8 | yes, unused: our own alignment |
| Al-Shatri | 4 | yes, unused: our own alignment |
| As-Sudais | 3 | ✅ enabled (not ear-verified) |
| Ash-Shuraym | 10 | no (one-pass): our own alignment |
| AbdulBaset (mujawwad) | 1 | no (one-pass): our own alignment |
| Al-Tablawi | 11 | no (one-pass): our own alignment |

Yasser Al-Dosari is separate from this qdc table: his QUA v3 whole-surah clock
is byte-matched onto the exact EveryAyah clip. Every occurrence physically in
that clip is retained, including the full or partial re-says found in 163 clips.

### Voices we hear ourselves

Every other bundled voice carries our own alignment of the audio it streams, so its repeats
come from listening, not from anyone's data. Six of them (`CLIP_ALIGNED_RECITERS`: Ash-Shuraym,
Al-Shatri, both Mujawwads, the Muallim and Al-Tablawi) shipped one-pass quran-align rows until
December 2026 and never showed a repeat. All are heard by two phoneme models trained on
recitation. A repeat ships when both support it, or when the first hears it plainly, the second
writes nothing there, and a third bears the first out. See
[tools/reciter_align](../tools/reciter_align/README.md#phoneme-models---model-muaalem---check-hafs).

## How a repeat is detected

Given an ayah's segments sorted by start time, a segment is a **repeat pass** if
its word position is ≤ the maximum position already seen earlier in the ayah.
`HighlightEngine.activeInfo` computes this at the current playback position and
returns:

- `isRepeat` — the active word points back at an earlier position;
- `highWater` — the furthest word reached so far in the ayah;
- `repeatStart` — the first word of the **current repeat chain** (the word the
  reciter jumped back to). Equals the active position when not repeating.

`highWater` is what keeps the display sane during a repeat: when the active word
jumps backward, every word up to the high-water mark was *already recited*, so it
must **hold full ink** instead of reverting to the dim "upcoming" state.

`repeatStart` is what makes the highlight a **chain, not a flash**. While a
reciter re-recites a stretch, every word from `repeatStart` through the word now
being said is a member of the chain and holds orange together; the chain releases
only when the recitation advances past `highWater` onto new, unread words. The
chain start is found by walking back from the active segment over the contiguous
run of backtracked segments and taking the minimum position (see `activeInfo`).

## TimingEngine V1.5 (`tools/build_db.py`)

TimingEngine is deliberately not a source-voting system. Each input answers one
question it is qualified to answer:

- qdc supplies repeat topology;
- quran-align supplies the streamed-file clock and monotonic fallback;
- measured audio supplies the playable opening and ending;
- CTC repairs and typed verdicts resolve only evidence-backed exceptions.

The engine does three things in order: clean topology from local positive
evidence, anchor it to the audio file, then enforce completion and physical
safety. Uncertainty never grows another heuristic branch: it falls back to the
monotonic reference, or withholds word timing when even that is unsafe.

Repeat-aware reciters are listed in `QDC_REPEAT_RECITERS` (map: our `reciter_id`
→ quran.com recitation id). `load_qdc_timings()` fetches and hash-verifies their
offline build inputs, then `tools/build_db.py` produces the bundled rows:

- `load_qdc_timings()` rebases each verse's gapless-file offsets to ayah-relative
  ms (`start − timestamp_from`) and preserves repeats. A normal build includes
  this path; `--quran-align-only` exists only for explicit fallback audits.
- `adjust_qdc_segments()` clamps word positions to our canonical word count,
  drops zero-length spans, keeps repeats, and counts the repeat spans.
- `rebase_qdc_clock()` translates the complete repeat-aware row by the upper
  median of matching later-word starts plus the first-word end. Quran-align
  supplies the exact everyayah MP3 clock; qdc continues to supply repeat
  topology. Excluding the first start prevents a malformed opening from
  dragging every later word behind the voice; conflicting two-word witnesses
  prefer the offset closest to zero. The translation is refused outright when
  the witnesses disagree by more than `MAX_CLOCK_DISAGREEMENT_MS`, or when the
  result would run past the recording's measured duration — quran-align
  sometimes stretches a word across a long pause and every later boundary in
  that row drifts, and no median of scattered witnesses is a real clock.
  When no translation reconciles a qdc row with its recording but the
  quran-align row does fit inside it, that ayah falls back to quran-align: it
  was aligned against the very file the app streams, so it tracks the voice.
  The trade is that ayah's repeat topology — a repeat drawn on a clock that
  outruns the audio is worse than no repeat at all.
- `clean_qdc_artifacts()` scrubs aligner artifact classes that would otherwise
  render as repeats the reciter never made (see below). New structural classes
  go here — not into one-off overrides — and each is locked by a case under
  [`tools/timing_patch_cases/`](../tools/timing_patch_cases/README.md).

After cleanup, generated CTC evidence is sequence-diffed onto only the changed
structural spans. Substantial same-word re-says are restored per position, so
an unrelated missing-word repair can still land; a repair cannot flatten a
multi-word re-say. Shapes that topology and CTC cannot safely decide use narrow
typed operations under `tools/timing_corrections/`.

The finalizer then enforces four corpus laws:

1. Every shipped row covers every canonical word; repeats may add occurrences.
2. Starts are unique and increasing; spans are positive and non-overlapping.
3. The row uses the exact everyayah file clock, starts on/after measured voice,
   and fits inside the MP3 duration.
4. A same-clock reference may fill missing words only when the splice preserves
   the source's exact repeat signature. Any new backtrack falls back to the
   complete monotonic quran-align row; if that is also unsafe, word timings are
   withheld and the reader highlights the whole ayah.

The committed database audit checks all reciters for full word coverage, repeat
topology, file duration, voice onset, non-overlap, provenance, and exact known
fixtures. The Hani 5:2 two-pass phrase is pinned explicitly so a one-pass build
cannot silently ship again.

### The small heuristic set

The cleaner defaults to **preserving a repeat**. It changes topology only when
one of these local shapes supplies positive evidence:

- a same-position half is a short/dwarfed split fragment;
- a forward jump immediately retreats, making it a premature label;
- disconnected positions inside one backtrack run are relabeled onto its
  near-high-water component;
- a backtrack run occupies a skipped forward gap;
- a duplicated forward destination exactly accounts for words absent
  everywhere else in the row;
- a sub-word first-pass label is stamped on the instant of a rewind to a word
  the row recites again later.

A real re-say does **not** have to return to the previous high-water tip. If a
skipped word appears later, the duplicate-gap rule abstains. Acoustics alone
also cannot erase a qdc repeat: same-word split versus re-say is ambiguous
without topology or an explicit ear-verified verdict. Once a skipped gap is
filled, its new positions advance the same high-water state as ordinary input,
so a later heuristic cannot adjudicate that gap a second time.

### Production boundary and Timing V2

**TimingEngine V1.5 is the production engine.** [Timing V2 PR
#617](https://github.com/sguergachi/Beautiful-Quran-/pull/617) explores the
right longer-term model: occurrence structure is separate from the audio
clock, and letter keyframes can drive a more faithful within-word wash. That
model has a higher quality ceiling, but its current implementation is a
developer research lane rather than a replacement for V1.5.

The distinction is evidence, not ambition:

- V1.5 has one small, auditable heuristic set, has been checked across the
  complete Alafasy and Hani corpora, and fails closed when topology and the
  exact everyayah MP3 clock cannot be reconciled.
- V2's full QUA lane preserves valuable word and letter structure, but currently
  makes QUA's surah-audio timestamps verse-relative and scales an overflowing
  row to the everyayah duration. Duration fit is not clock alignment: without
  same-take proof, waveform correlation, or fixed-sequence alignment against
  the exact streamed file, precise-looking keyframes may follow a different
  recording.
- V2 still uses V1 repeat topology and runtime fallback where a lower lane
  flattens a re-say. That is a sound safety net, but also means V2 does not yet
  supersede V1.
- Replaying Lab gold proves those rows were reproduced; it is not independent
  validation. The frozen independent V2 evaluation set must be labeled before
  it can support a production accuracy claim.

V2 should therefore grow as a precision layer over V1.5's safety contract:

```text
independent occurrence topology (QUA / qdc)
        ↓
fixed-sequence alignment against the exact everyayah audio
        ↓
word and letter keyframes
        ↓
V1.5 completion and physical-safety finalizer
        ↓
V1.5 row whenever any evidence gate fails
```

V2 may become the production default only when all of these are true:

1. Every accepted row is genuinely reclocked to the exact file the app streams;
   scaling a foreign clock to fit its duration is not sufficient.
2. A frozen, independently labeled structure-and-onset set meets its declared
   thresholds. Inputs reused as output priorities are reported separately.
3. V2 is compared with V1.5 on the same corpus and the same timing patch cases,
   with accepted, rejected, and fallback rows counted separately.
4. An Alafasy-only precision lane is described as per-reciter enhancement, not
   as an engine replacement, until it matches the production coverage it
   claims to replace.
5. Timing-data correctness and subword rendering remain separable changes, so
   neither needs the other to be reviewed or shipped safely.

The intended destination is not a larger rule set. It is V2's richer structural
model constrained by V1.5's smaller laws: use each source only for what it can
prove, align against the audio that actually plays, and abstain rather than
manufacture precision.

### Fused-token phrase restores

The repair CTC can omit a space while still preserving the spoken letters. A
one-token/one-word aligner used to truncate such repeats: Alafasy 20:58 decoded
the second `فَٱجۡعَلۡ بَيۡنَنَا` as `فجعلبيننا`, assigned the whole token to
`بَيۡنَنَا`, and shipped `[4,5,5]` instead of `[4,5,4,5]`. The generator now
splits only the exact `A, B, fused(A+B)` alignment at the current high-water
mark, and only when the token matches the joined canonical words unambiguously
better than `B` alone. Those gates are load-bearing: ordinary first-pass joined
speech and later rewinds cannot create a repeat.

## False repeats: the qdc artifacts we scrub

The raw qdc segments are aligner output, and some of their apparent backtracks
are **not audible repeats**. Artifact classes scrubbed in `clean_qdc_artifacts`
(see also non-contiguous span phantoms in
[tools/timing_repairs/README.md](../tools/timing_repairs/README.md)):

1. **Split slivers.** The aligner sometimes emits a word's onset or tail as a
   tiny extra segment sharing that word's position (`… [18, 0, 1410],
   [18, 1410, 1500], …` — a 90 ms tail). The sliver satisfies
   `position <= maxBefore`, so it bloomed orange as an instant one-word
   "repeat." Fix: merge a same-position, time-contiguous neighbour when it is a
   fragment rather than a full utterance. A span is a fragment when it is either
   **shorter than `QDC_SPLIT_FRAGMENT_MS` (200 ms)** — too short to be any spoken
   word — **or shorter than `QDC_SPLIT_FRAGMENT_CEIL_MS` (700 ms) *and* under
   `QDC_SPLIT_FRAGMENT_RATIO` (0.40) of its neighbour's length** — dwarfed by the
   word it split off from. The flat floor alone missed slivers in the 200–450 ms
   band (Hani 4:143 word 10 = a 210 ms onset + 1290 ms body, issue #123, which
   bloomed as a false repeat); the ratio clause catches those while the warning
   below keeps the rule from eating real single-word repeats. A prior CEIL of
   500 ms left dwarfed 500–700 ms tails classified as peers (Alafasy 4:171
   إِلَىٰ = 1600+600 ms, issue #634), so `preserve_peer_repeats` also blocked
   the matching CTC unsplit — the CEIL/ratio pair now covers that band.
2. **Mislabeled strays.** A single segment carrying a wrong, *earlier* word
   index — often a sound-alike (49:9 goes `… 7, [1], 9 …`: word 8 فَإِن was
   tagged as word 1 وَإِن) — then the recitation continues forward past the
   high-water mark. A real repeat never does this: it walks forward again as a
   chain. Fix: drop an isolated backjump segment whose successor jumps past
   the high-water mark, folding its span into the previous word. This is the
   class behind the original "single word flashes orange but isn't repeated"
   report.
3. **Forward spikes.** The same mislabel in the other direction (`… 2, [8],
   3, 4, 5 …`). Worse than it looks: the spike inflates `highWater`, so every
   normal word after it (3–7 here) satisfied the backtrack test and a long
   false orange chain appeared. Fix: drop a segment that jumps ≥
   `QDC_SPIKE_JUMP` past the high-water mark and immediately retreats. A +2
   jump is also a spike only when the aligner duplicates that premature
   position and the retreat immediately walks forward through it: Alafasy
   16:106 emitted `…12, 7…11, [14,14], 12,13,14…`; dropping the premature 14s
   preserves the real 7…11 re-say and prevents the normal 12…14 continuation
   from appearing as a second repeat.
4. **Non-contiguous span phantoms.** The aligner stamps an early function-word
   index at the *onset* of a real near-high-water re-say (Alafasy 5:54:
   `… 21, 22, 23, [4], 21, 22, 23, 24 …` — long يُجَٰهِدُونَ labeled as مَن).
   CTC span protection trusts the multi-position run; the reader paints orange
   from 4 through 23. Fix: within each backtrack run, keep the position
   component nearest the high water and relabel orphan components onto it
   (`QDC_SPAN_CONNECT_GAP`). Locked by `tools/timing_patch_cases/noncontiguous-*.json`.
5. **Backtrack-gap phantoms.** A backtrack run followed by a resume that skips
   first-pass words occupies those missing words' time (`…11,8,9,13…`, word 12
   absent). A one-segment backtrack (`…2,1,4…`) is retried as a coverage-only
   recovery only when no reference or CTC repair completes the row; it then
   relabels onto word 3 rather than losing the sole coverage witness as a
   stray. A real earlier re-say that resumes at `highWater + 1` is untouched.
6. **Forward-gap duplicates.** A duplicated destination exactly accounts for
   an otherwise absent gap (`1,3,3,4` becomes `1,2,3,4`). If the skipped word
   appears anywhere later, the rule abstains; Alafasy 16:106 locks that
   counterexample.
7. **Rewind onsets.** qdc tiles an ayah gaplessly, so where a reciter stops
   and goes back it stamps the *next* word's index on the instant of the
   rewind: a first-pass label shorter than any spoken word, followed at once
   by the rewind (Hani 21:63 `…6, [7 for 60 ms], 6, 7…` — فَسۡـَٔلُوهُمۡ said
   twice). The row then reads as a two-word phrase re-say: إِن flashes for
   60 ms and washes orange on its only real utterance. Fix: when such a label
   is shorter than `QDC_REWIND_ONSET_MS` (the 200 ms fragment floor) and the
   row recites that word later, fold its instant into the word being
   finished. Across the shipped corpus 39 rows had this shape; both forced
   aligners preferred the cleaned row on every one
   (`tools/timing_verdicts/qdc-rewind-onset-class.json`). The label must be
   re-said later, so the rule can never erase a word's only span.

   This class was fixed once before and silently regressed. In July the
   Hani 21:63 row carried a CTC `restore` (c0c1d7f6); #562 (3c35b94e) then
   taught the generator to treat "qdc repeats `{6,7}`, CTC repeats `{6}`" as a
   per-position split question, found no same-position pair to unsplit, and
   dropped the restore. Scrubbing the instant in the cleaner removes the
   shape before any repair logic has to reason about it. It also retired a
   wrong typed verdict: Alafasy 4:19 `17,[18],17,18` had been collapsed with
   `one_utterance`, deleting a real إِلَّآ restart and leaving 2.1 s of
   recitation unlit.

> **⚠️ A genuine single-word repeat looks exactly like a split sliver — same
> position, ~0 ms gap — so the merge must key on *duration*, not the gap.**
> When a reciter says a word and immediately says it again, qdc emits two
> same-position segments with no gap between them, identical in shape to a
> split. The only reliable difference is that a real repeat's two halves are
> both *full, comparable utterances* (across all six reciters the shorter half's
> median is ≥ ~1.2 s; ear-confirmed peers like Hani 4:4 = 1710+1120 ms sit well
> above the dwarfing gate), whereas a split's extra piece is a sub-word sliver
> or dwarfed tail (a fragment: < 200 ms, or < 700 ms and under 0.40 of the word
> it split from). An earlier version of this cleanup merged on the gap alone and
> silently ate real repeats — e.g. Hani **4:163 word 20** (1180 ms + 1510 ms,
> ear-confirmed via a Timings Lab correction). The duration/ratio fragment test
> is what fixes that: only slivers and dwarfed tails fold; two substantial,
> comparable utterances stay a repeat. The ratio clause keys on the split being
> *dwarfed* by its neighbour, so it can never touch two peer utterances however
> the absolute floor is tuned.

### Flattened re-says

The opposite failure has no shape at all. When a reciter says a word twice
and qdc labels it once, qdc's gapless tiling hands the second utterance to the
*next* word, which then lights a whole utterance early (Hani 21:46
يَٰوَيۡلَنَآ, #779). The row is ordinary and monotonic, quran-align cannot
express a repeat, and CTC often fuses the rewind into one token, so no cleaner
rule can see it. The audio can:
[`tools/find_flattened_resays.py`](../tools/find_flattened_resays.py) takes
every pair where quran-align opens the next word at least 600 ms after qdc
(3,731 rows), forces both `…p, p+1…` and `…p, p, p+1…` through Arabic XLSR and
MMS/uroman, and accepts a re-say only when both models prefer the repeat and
hear each occurrence as the word. Calibrated on the #748 false leads — a held
madd, the look-alike — it rejected all 169, and it accepted 14 of 16 known
flattened re-says. On quran-v64 it found three: Sudais 39:75 يُسَبِّحُونَ,
Hani 2:54 يَٰقَوۡمِ and Hani 39:49 قَالَ. Accepted rows land as generated
`restore_flattened_resay` corrections pinned to their source pair.

### False same-position lead

The duration test above asks whether both halves are full utterances. That is a
question about qdc's *labels*, and there is one shape it cannot answer: qdc
tiles an ayah gaplessly, so every stretch of audio must carry some word's index
— including the tail of a long vowel. When a reciter holds a madd, the aligner
sometimes closes the word early and gives the held vowel to the **next** word,
which then appears twice, both halves substantial:

```
Alafasy 19:48   عَسَىٰٓ أَلَّآ أَكُونَ
qdc   … [9, 8510, 9040]  [10, 9040, 10640]  [10, 10640, 12710] …
                ^ عَسَىٰٓ cut at 530 ms   ^ its madd, labelled أَلَّآ
```

Both halves clear the fragment gate (1600 + 2070 ms), so `preserve_peer_repeats`
restored the pair over CTC's `unsplit` and the reader washed أَلَّآ orange as a
re-say the reciter never made. This was the class behind issues **#721** and
**#748**.

The witness that settles it is **quran-align**: it is monotonic, so it cannot
show a repeat, but it does say where each word *begins*, from an alignment of
the very MP3 we stream. That turns the question into one it can answer:

| quran-align's onset for the word | reading | action |
|---|---|---|
| on the **first** occurrence (Hani 4:4: qdc 13220, align 13250) | it spans both utterances because it is monotonic — corroboration | keep the pair |
| on the **second**, ≥ `PEER_ONSET_CORROBORATION_MS` later, with the previous word still running through the lead (Alafasy 19:48: align opens أَلَّآ at 10650 and keeps عَسَىٰٓ to 10640) | qdc's first occurrence is the previous word's tail | give the lead back to the previous word |

Measured across the corpus the two shapes are cleanly bimodal — 310 pairs agree
within 150 ms, 208 disagree by ≥ 430 ms, only 15 land in between — so the exact
threshold is not load-bearing. `false_same_position_leads` requires **both**
witnesses (CTC must also have heard one utterance, via an `unsplit` repair, the
one kind that edits qdc's segments in place) and abstains whenever quran-align
is missing or the row never rebased onto the everyayah clock. A pair whose
halves are separated by ≥ `CTC_REPEAT_MIN_PAUSE_MS` is never touched: qdc tiles
gaplessly, so a hole between the halves cannot be a labelling artifact and is
the same evidence of a second utterance CTC itself requires.

The class fix retired the hand-written `discard_false_same_position_lead`
verdict for Hani 66:6 — the rule reproduces that row byte-for-byte from
evidence. Locked by `tools/timing_patch_cases/false-lead-*.json`.

The same stolen-tail shape can have a short second occurrence. The fragment
cleaner then correctly merges the duplicate but retains its false early start.
`fragment_same_position_leads` inspects the original pair after clock rebase:
only an exact merged occurrence, an adjacent preceding owner, tiled source
spans, and quran-align corroboration of the second onset permit returning the
lead. The existing fragment and genuine-repeat guards stay intact. Alafasy
64:11 is this case: the next owner began at 7,010 ms; its witnessed second
source onset is 8,910 ms. The authenticated acoustic gate separately accepts
or holds each resulting row. See the
[complete fragment-lead review](quality-reviews/TIMING_FRAGMENT_LEADS_2026-10-23.md).

> **Why the previous word, not a gap.** The Timings Lab expresses the fix by
> deleting the false segment, which leaves a hole. The audio has no hole: the
> reciter is still sounding the previous word through that interval. Six other
> reciters agree — before the fix the previous word ran at **0.60×** the
> cross-reciter median length for that same word in 160 of 170 rows, and
> **1.21×** after. Being robbed of its tail is exactly what that signature
> means.

Each rule has a paired survival fixture. Real repeats need not revisit the
previous high-water tip, and substantial same-word peers survive even with a
zero gap. The ear-verified repeats (Mishary 2:14, Hani 2:38's
`12,13,14 — 12,13,14`, Hani 4:163's doubled word 20) survive cleanup. The
cleanup runs to a fixpoint because dropping a spike can reunite a word with its
stray sliver (9:51: `4, [7], 4` → `4, 4`, then merged only if one `4` is a
sliver).

When evidence remains ambiguous, preserve the source repeat and require a
typed ear/acoustic verdict. A false orange bloom is visible, but silently
deleting a genuine re-say is not an acceptable default either.

When a real repeat is still missed or a false one slips through:

1. **Systematic first.** If the shape is a class (spikes, non-contiguous
   phantoms, false splits), extend `clean_qdc_artifacts` or the CTC repair
   generator and add a unit test under
   [`tools/timing_patch_cases/`](../tools/timing_patch_cases/README.md) whose
   expected output is the Timings Lab / ear-verified fix. Run
   `python3 tools/test_build_db.py`.
2. **Narrow ambiguity only.** If topology cannot decide, add the smallest typed
   operation under `tools/timing_corrections/` with evidence provenance.
3. **No one-off shipping.** A Timings Lab override may reproduce the issue
   locally, but it must be deleted before commit.

## The rendering path

```
HighlightEngine.PreparedTimings.activeInfo(positionMs)
    → ActiveWord(wordPosition, durationMs, isRepeat, highWater, repeatStart)   (ReaderViewModel, ~30/s)
    → InkEngine.wordState(...) uses highWater to hold already-recited words lit;
      InkEngine.inRepeatChain(position, activeWord) = repeatStart..wordPosition membership
    → renderers wash chain members in QuranAccents.repeatInk, from full ink
```

- `InkEngine.wordState` adds a `position <= activeWord.highWater → Recited`
  clause so a backward jump doesn't dim the words ahead of the active one.
- **Chain membership, not a single word.** `InkEngine.inRepeatChain(position,
  activeWord)` is true when `repeatStart ≤ position ≤ wordPosition`. Every
  member holds orange until the
  chain releases together, so a repeated *section* stays highlighted as one unit.
  When Active advances to the next member, the previous member only dries its
  glimmer; its completed orange sweep is held and must not restart. Only chain
  entry or a genuine non-zero seek activation while that same word remains
  Active can begin that sweep. A session's older seek generation must not
  queue a second wash as each later chain member becomes Active.
- **Audio-bound residual wash (law).** On Android, every live member begins at
  its own spoken boundary and uses its measured audio dwell. A predecessor may
  finish its soft residual edge concurrently, but can never queue ahead of the
  word being spoken. `Tuning.repeatSweepMs` is only a fallback when no active-
  word clock exists. Seeking into the middle of a chain marks earlier inactive
  members complete and reveals only the current word; replaying the already-
  heard prefix would manufacture seconds of lag. Web, pending its tajweed
  pacing port, uses `repeatSweepMs`. Active handoff must **not** cancel
  an in-flight wash (no `LaunchedEffect(activation)` cancel; no snap
  incomplete→full). Release finishes any residual progress by animating the
  remainder, then dissolves alpha (web: `runRepeatReleaseAsync`).

  This replaced a serialized 450 ms minimum that could not stay on the audio
  clock: short words accumulated queue debt even though their database
  boundaries were correct. A corpus replay of the removed policy found visual
  delay in 499 timing rows (70 reached at least 250 ms and 10 reached at least
  450 ms). Shuraym 7:146 was 670 ms behind by repeated word 18; Minshawy 18:16
  reached 215 ms at its final repeated word. The full Shuraym boundary chain is
  an executable regression in `InkEngineTest`.
- **The orange blooms from the read (full-ink) colour, not the dim unread one.**
  A repeated word was already recited, so its base ink stays full strength and
  the orange arrives as its **own directional wash on top** — it does not re-run
  the base layer's dim→ink sweep, and it is not a colour tween either. Both
  renderers use the same soft feathered edge as first-pass ink:
  - Layered Arabic + gloss word units: `Modifier.repeatInkLayer` =
    `glyphLayerAlpha { wash.alpha }` over `letterFadeIn(progress = wash.progress,
    restingAlpha = 0f, feather = Tuning.washFeather)`.
  - Continuous English and Arabic-only Hafs:
    `ShapedWordBloom.ColorReveal` — re-draw the shaped run,
    `BlendMode.SrcIn`-tint it, then `DstIn`-wash it.

  Android timing lives once in the ayah's per-word `InkMotion`
  (`rememberRepeatWash` is its internal repeat clock), shared by gloss, Hafs,
  and English; web uses `WordUnit` / `HafsWord`. On Android, chain entry captures the active
  word's measured sweep duration, tajweed curve, and paced feather;
  `Tuning.repeatSweepMs` (450 ms by default) is used only without a live timing
  clock. Each word owns that captured animation, so an Active handoff cannot
  erase its pacing and a prior residual cannot delay the new word. On release,
  residual progress finishes independently, then alpha dissolves over
  `Tuning.repeatFadeOutMs` (1,800 ms on Android and web). Existing Ink Lab
  profiles adopt this slower release once, retaining their camera and other
  ink settings. A live chain member's displayed progress is pinned
  at 0 until its retained animation clock resets, preventing a one-frame full-
  orange/glimmer flash before the directional edge begins.
  On Nightfall, each newly active repeat word also
  replays the white-gold glimmer over that orange bloom: the repeat is a new
  event even though the word's base ink was already revealed. This includes
  same-word repeats and repeat-chain re-entry — every Active entry glints, with
  no replay suppression to override. Repeat glimmer normally uses the
  same dark terracotta as the orange wash. When a single word enters its repeat
  before the first-pass white-gold glimmer has released, that existing glimmer
  instead dries away as the directional terracotta wash replaces it—there is
  no hard colour swap at the repeat boundary, and the old gold stays gone while
  the orange ink dissolves after handoff to the next word. See
  [GLIMMER.md](GLIMMER.md) for the lifecycle, layer order, and artifact rules.
- `repeatInk` is defined per theme in `QuranAccents` — `#C25F3B` (light),
  `#FF8948` (Nightfall + Royal Green; Light ink reshapes it through its own
  Oklab dials). Peak overlay strength is `InkEngine.Tuning.repeatInkAlpha`
  (default 1; Ink Lab **Repeat ink** slider). Ink Lab **Repeat wash
  saturation** and **Repeat wash brightness** (`repeatInkSaturation`,
  `repeatInkBrightness`, default 1) scale the wash colour's Oklab chroma and
  lightness around its theme (or Light ink) colour; both at 1 leave it
  untouched. They apply to the wash, glint and paper-ink repeat colour across
  Android's reader paths, not to search-hit marks.

Worked example (Al-Baqarah 2:14, `… 7 8 9 10 11 [7 8 9 10 11] 12 …`): the first
pass 1–11 is normal white karaoke. On the jump back to 7 the chain opens
(`repeatStart = 7`); as the reciter re-says 7, 8, 9, 10, 11 each turns orange
**and stays orange**, so by word 11 the whole phrase 7–11 glows. When the voice
reaches word 12 (past `highWater = 11`) the chain closes and 7–11 dissolve back to
read ink together while 12 fades in white as a new word.

## The rewind wash

Before a reciter goes back to repeat words there is a silence,
and in it a reader cannot tell where the voice will come back in. The rewind
wash fills that silence: one soft edge washes **backwards** over the words
already read, the forward wash run in reverse, undoing their coat (taking
them back to their unread look) newest first and reaching the first letter of
the word the voice returns to as the voice does. The orange repeat
wash is then the fresh coat: it washes over the unread words as they are
re-said, exactly as a first wash would but orange, and fades into ordinary
read ink.

(The first cut faded each word whole on a stepped beat; on device it read as
too fast and abrupt, so it became this single continuous edge.)

- **Pure policy:** `domain/RepeatRewind.kt` (`RepeatRewindTest`). `plan` finds
  every jump back of at least `Tuning.rewindMinWords` words *from the furthest
  word reached* (a jump from inside an earlier repeat would fade words behind
  still-lit ones, a gap invariant #10 forbids). `shade` is how much of one word,
  from its start, still shows full ink at one frame (`UNTOUCHED` when the
  rewind leaves it alone).
- **The silence is the audio's.** Word timings are contiguous: of 4,056
  bundled jumps back of two or more words, the median gap between the held
  word's end and the repeat's start is 0 ms (90th percentile 370 ms), so the
  pause sits inside the held word. The run starts at the audible pause
  (`EnglishPauses`, read by the native silence engine, in every reading mode
  while the wash is on: `InkEngine.readsPauses`) that ends within 350 ms of
  the jump or starts within 300 ms after it, bridged back over an audible breath (an
  earlier pause within 350 ms of it is the same silence: taking only the quiet
  after the in-breath gave the rewind a sliver of the silence); otherwise at a
  timing gap of 120 ms or more. The deep rule (−20 dB for 180 ms) missed most
  of some reciters' breaths before a repeat, which are short or shallow: over
  246 sampled jumps back across 8 bundled reciters it found 60% (Maher
  Al-Muaiqly 6/35, Ahmed Al-Ajmi 6/30, Tawfeek 12/28). So at each jump back,
  and only for the rewind, a quiet of −12 dB for 120 ms starting from 1.5 s
  before the jump (never before the held word) to 300 ms after also counts,
  followed past the jump to its end (1.5 s, or to the end of the re-said word
  if that is later)
  (`EnglishPauses.Loudness.quietBeforeJump`, pinned as `rewindQuiet`; English
  holds keep the deep rule): 91% found (Maher 31/35, Ajmi 22/30, Tawfeek
  25/28), with longer runs, since the shallow quiet starts as the voice trails
  off. With neither (contiguous timings, the verse's audio not read yet,
  often the first verse played) there is no rewind.
- **A breath off the mark still counts.** The timed jump can sit up to a second
  before or 1.5 s after the breath that is heard. When no quiet touches the
  jump, `RepeatRewind.breathOffMark` takes one of at least 300 ms nearby,
  inside the held word or before the re-said word ends. Over 620 jumps by 15
  reciters this took the jumps with no rewind from 33 to 28; most of those 28
  have no breath before the repeat at all, and stay without one.
- **A pause beside a short word is not at the mark** (`RepeatRewind.atMark`).
  Those reaches (350 ms before, 300 ms after) can cross a whole short word. A
  pause starting after the jump must lie nearer the jump than the end of the
  word re-said (Hudhaify 3:114 says it in 140 ms, then stops); one ending more
  than 120 ms before the jump must leave more of the held word before it than
  after. Over the 620 jumps this drops that one plan and changes no other.
- **The run is laid on what is heard.** Two things made it look out of step
  with the silence, by a different amount each time (reported on Al-Afasy 2:17
  and 2:23). The ink clock runs ahead of the voice on purpose
  (`HighlightCalibration.wordLeadMs`: per reciter and per output), and the plan
  compared the audio's silence with it directly, so the edge set off that much
  before the voice was heard to stop. The plan now adds the lead back
  (`Settings.leadMs`): the run begins where the voice is heard to stop on
  any output and reciter. And −12 dB is crossed while a held word is
  still trailing off: 14 ms before it is gone in 2:17, 118 ms in 2:23, 100 ms or
  more in 115 of his 705 rewinds. The quiet now begins once the level is within
  4 dB of its own middle level (`EnglishPauses.REWIND_SETTLE_DB`), less the last
  150 ms of the tail. The later start often falls after the timed jump, so until the
  edge sets off the words keep the coat they wear, orange included.
- **The held word's wash finishes first.** Word timings run the held word's
  forward wash up to the jump, so the rewind began over a word still washing
  in and the two fought there. When a word holds a rewind, its forward wash now
  ends as the voice stops (`RepeatRewindInk.heldWashMs`, read once as it
  becomes active), and the rewind starts at that moment from its far end. A
  tajweed-paced word's curve is cut with it (`TajweedPacing.Curve.cutTo`), not
  shrunk: its letters keep their time and only the rest after them goes.
- **It fills the silence the audio hears, end to end.** The run starts when
  the voice stops, never over a word still being said, and lands where the
  same silence ends: where the audio hears the voice come back, not the timed
  jump, which can fall early inside the silence (the target's own wash then
  stands still there under the silence gate) or just after the voice has
  resumed. The landing stays inside the target's timed span; with only a
  timing gap to go on it lands on the timed jump. A long
  silence plays it slowly; a short breath plays it quicker. (Earlier cuts
  borrowed the held word's tail to keep at least 170, 280, then 420 ms a word;
  on device the owner preferred waiting for the silence to the extra time.)
  `rewindLandMs` (default 0) can land the edge later than the voice's return,
  at most half the target's voiced span after it, finishing its crossing under the orange's fresh coat.
  It shipped briefly at 300 ms to give a slow rewind more time; once the
  orange became the fresh coat over unread ink, the edge vanishing under it
  read wrong, so it lands with the voice again.
- **A breath in** (the owner's call, 2026-12-25). The rewind should feel like
  the reciter inhaling before he speaks. The held word's ink finishes as the
  voice falls and the edge sets off there, so gently that the eye still ends the
  word (about 50 ms before anything shows), draws hardest at `rewindEaseIn`
  (35%), and is still moving at 45% of that when it gets home, 50 ms before the
  voice is heard again (`Settings.landEarlyMs`). `ease` is a quarter sine up and
  part of one down. An explicit 60 ms rest, a peak at half way and a start only
  once the word had wholly trailed off were tried first: 2:17 read "a hair too
  slow" and 2:23, with 118 ms of tail, did not start soon enough. Now only a
  tail's last 150 ms counts as quiet (`EnglishPauses.REWIND_TAIL_MS`).
- **The word out is the reciter's.** Only the inhale is ours to animate: the
  re-said word is an ordinary repeat wash and ends when it always would. (For
  one build it was pushed out faster by the breath; the owner asked for it left
  alone.) But an ordinary wash spends about a third of the word before any ink
  can be seen, which the word before it covers for; after a rewind there is
  none, and 2:23's orange showed 150 ms after the voice and read as delayed. So
  it opens past that unseen part as the edge gets home (`Plan.landMs`,
  `InkEngine.unseenShare`, `HighlightWashWindow.openShare`).
- **Judge it on frames, not on the plan.** The first cut passed its tests and
  looked wrong when 2:17 and 2:23 were recorded: three words went in about
  200 ms of a 417 ms silence, then the line stood blank. The edge had eased to
  rest, which looks finished long before it is, and the speaker's 100 ms lead
  was cut from the breath.
- **The fresh coat.** Once the repeat is under way a rewound word is unread
  (`shade` 0) until its orange coat comes; the renderer reveals it under that
  coat (`InkMotion.rewindInk` = the greater of the old coat left and the orange
  wash's `repeatProgress`, with the orange's own edge once it leads), so the
  orange feathers into unread paper, as a first wash does, and when it fades
  the word is plain read ink. History: an earlier cut inked each re-said word
  back on its own clock (first the orange's progress a frame late, which
  flickered; then the voiced span, which ran ahead of the orange so its
  feather lay over full black ink). Reading the orange's progress in the same
  draw as the orange itself cannot drift. On Paper ink the shader itself keeps
  the old coat as a dry underprint beneath every repeat (orange tints read
  ink; ahead of its front, and as it fades, the word is black), so for a
  rewound word `InkMotion.rewoundUnderCoat` sets the shader's `underUnread`:
  the underprint and the waiting ink ahead of the front are unread, and the
  rewind's own cover is not drawn over it. When the rewind lets go (the chain
  has re-said every word at full orange) the underprint is read ink again,
  which is what the orange fades into. `PaperInkShaderTest` (androidTest)
  compiles the shader with its uniforms. A depth ramp and a partial depth
  (`rewindDepth`) were removed with it: behind the edge the word is simply
  unread.
- **Drawing.** A paper cover like every other dim, never glyph alpha on the
  Arabic: an `InkReveal` (the forward wash's soft-edged cover) with its own
  sharper edge, `rewindFeather` (0.6 of the word; at the forward wash's 1.8
  every word dimmed nearly evenly and the backward motion could not be seen),
  whose revealed share shrinks from the word's end, resting at the unread
  look behind the edge, in Arabic-only Scroll and the Mushaf (on Paper ink, drawn
  after the shader); in the Arabic + gloss tiles, a fade of the glyphs
  themselves (a paper gradient missed marks leaning out of the tile). The gloss and transliteration lines are left alone: the
  word-by-word translation stays readable through the rewind (an earlier cut
  faded it, whole and then with a moving edge). The shade reads the shared media clock
  (`LocalHighlightTimeline`) only for the playing verse and only while a plan
  exists, and its frame value compares equal outside a rewind, so idle verses
  never redraw for it. Pausing playback freezes it.
- **English reading text** (the owner's call, 2026-12-27: every view).
  English-only Scroll prints its glosses in Arabic word order, so it takes the
  Arabic line's rewind as is; the edge crosses each gloss by its own printed
  letters. The English Mushaf page is a sentence in meaning order, where a
  rewind by Arabic position jumps about (why it was skipped at first), so there
  the edge runs back **along the printed line** over exactly the words about to
  be said again (`englishRewindRun`, `RepeatRewind.travel`), stepping over any
  between them that are not. It gets home as the voice returns, at the first of
  those words in print, which is not always the first one said. Then each word
  is unread until its orange, on the orange's own geometry
  (`englishRewoundUnderCoat`).
  The English holds read only deep pauses, so in a shallow breath its ink ran on
  under the rewind: both English clocks now take the held word as ending where
  the voice falls (`RepeatRewind.heldToBreath`), and a front still inside a word
  turns round there.
- **Ink Lab → Repeat:** Rewind wash (on), Rewind edge (0.6), Rewind from words back (1), Rewind lands after ms (0), Rewind breath
  peak (0.35).
- **Travelling or settled.** While the edge travels (`RepeatRewind.running`) it
  lies over all a word shows, its orange and glimmer included
  (`InkMotion.rewindOverInk`); only once it has landed does a word being re-said
  switch to unread-under-its-coat. Passing the shader a partial `underUnread`
  instead dimmed the target evenly, with no edge, whenever the silence outlasted
  the timed jump. The target's orange waits for the voice
  (`RepeatRewindInk.openingHold`): the silence gate reads only deep pauses, so
  in a shallow breath the two edges crossed the word together.
- **Repeats of repeats.** A phrase said three times ends one plan on the
  occurrence that holds the next rewind; `planAt` hands it over as the next edge
  sets off, and that word's orange finishes by then. The words turn over in
  composition a poll behind the frame clock, so the edge counts as travelling
  until they have, and the target keeps its old orange until the edge takes it
  (`Plan.targetInOrange`). After a further jump back
  inside one chain, words already re-said stay read ink (`Plan.recoated`).
- **No black first letter in a repeat.** A wasl bloom or short-word lead brings
  the next word's first letter in as black ink. Under words already read it
  could not be seen; over words a rewind has washed back it can, so it is left
  out for a word being re-said and for a next word read before
  (`ayahWaslPrefixes`). A word turned Upcoming by a tap back wears its own
  unread cover only, never the rewind's as well.
- **The Mushaf** washes the rewind on each word's own layer, outside its paper
  ink, not with a paper rectangle: QCF tails and high marks leave their box, and
  the ink draws in place of anything inside it.
- **Seeing it in every view:** `RepeatRewindViewsTest` (instrumented) plays 2:17's
  repeat on its own clock through the tiles, Arabic-only Scroll, the Mushaf leaf,
  English-only Scroll and the English Mushaf page in three themes (`-e views` picks some), checks that the ink leaves and returns, and keeps the frames
  under the app's `files/rewind/`. No player or network voice is needed.
- **Is it firing?** `adb logcat -s RepeatRewind` logs, per verse, how many far
  jumps it has and how many found a silence to rewind in, with their windows
  (`from->to start-land (timed jump)`).
- **On the web** the plan is the same Kotlin (`JsRewind.kt`, wrapped by
  `web/src/shared/RepeatRewind.ts`); `highlightTimeline` samples it once a frame
  and each word paints its own cover. Every reading mode and both Mushaf
  languages have it. The silences come from the bundled per-voice files, or from
  the verse audio once its loudness has been read.

## Traps we hit (read before touching this)

- **Do not replace the pinned repeat rows without full-corpus parity.** Change
  the canonical pipeline, run its regression suite, and prove the replacement
  matches the accepted topology before shipping. The timing delta gate stays
  fail-closed.
- **Bump the DB version when bundled fallback content changes.** `QuranDatabase.DB_FILE_NAME`
  (`quran-vN.db`) is the extraction key: the bundled asset is copied to internal
  storage only if that file doesn't already exist. Changing the DB's *content*
  without bumping the suffix means existing installs keep the stale cached copy —
  which is exactly why the orange first "didn't appear" in the historical
  bundled implementation. Always read the live value rather than trusting a
  number here; every timing change requires a database bump and app release.
- **quran.com timestamps are gapless-file offsets**, not per-ayah. Always
  subtract the verse's `timestamp_from`. (The build does this; noted here because
  it's the first thing that looks wrong if you inspect the raw API.)
- **First-ayah bismillah.** For a surah's ayah 1 the audio includes the bismillah;
  quran.com's window covers it, and single-word first ayahs (e.g. الٓمٓ) simply
  span the whole window. Not a problem in practice, but don't expect a separate
  bismillah segment.
- **Enabled reciters are ear-verified; the rest are not.** Mishary (2:14) and
  Hani (2:16) were confirmed by ear. The other reciters' backtracks are almost
  certainly real (contiguous, realistically timed) but haven't been listened to.
  Verify before enabling — a false positive would flash orange where the reciter
  didn't actually repeat.

## Adding another repeat-aware reciter

1. Add `our_reciter_id: qdc_id` to `QDC_REPEAT_RECITERS` in `tools/build_db.py`.
2. Run an audit build and check repeat-span, coverage, physical gates,
   and exact reader parity without committing the audit database.
3. Ear-verify flagged ayahs, add regression fixtures, rebuild `quran.db`, bump
   `DB_FILE_NAME` and the fingerprint, then ship it through an app release.
