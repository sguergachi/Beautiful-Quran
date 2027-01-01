# Tajweed-paced ink

**Status: implemented on Android, on by default and tunable behind the Ink Lab's
"Tajweed pacing" toggle (playbar → Ink Lab → Tajweed tab). The web port now uses the same gate/cruise/hold engine and tuned defaults,
including basmalah bands and connected-word carry-in. Measured letter widths
remain a follow-up on both platforms.**

The shipped model is the **gate / cruise / hold** design in §3. The first
revision spread every letter by its raw tajweed counts; because word timings
carry no slack, that made the ordinary letters *faster* than the plain sweep
and (via a narrowed feather) sharper too — losing the whole-word breath the
reveal is built on. §3 explains what replaced it and why.

Today the active word's ink wash sweeps across the word at a constant (eased)
rate: `sweepMs` is the word's dwell time, and progress maps linearly to
horizontal position. But recitation is not linear *within* a word. Tajweed
prescribes how long each letter is held — a madd lazim is six counts, a
ghunnah two, a plain haraka one — and reciters follow those rules closely.
That means the word-level timing we already have can be subdivided: if we know
what fraction of a word's utterance each letter occupies, the ink edge can
dwell on the letter the reciter is actually holding and glide quickly over the
rest. The follow-along stops being word-karaoke and starts tracking the voice
letter by letter — with **zero new timing data**.

## The worked example

`ٱلضَّآلِّينَ` (1:7, last word) is typically held ~2 s by a murattal reciter.
Counting in harakāt:

| Letters | Rule | Counts |
|---|---|---|
| `ٱ` hamzat wasl + assimilated `ل` | silent in context (ad-Duri's print has no `ٱ`: there it is a plain alef whose first mark is a vowel) | 0 |
| `ضَّ` | shadda + haraka | 2 |
| `آ` | madd lazim (maddah, next letter mushaddad) | 6 |
| `لِّ` | shadda + haraka | 2 |
| `ي` | madd tabiʿi | 2 |
| `نَ` | haraka | 1 |

Of ~13 counts, the `آ` alone carries 6 — the ink edge should spend nearly half
the word's dwell crawling across one letter near the middle, then release. The
current linear sweep is furthest from the truth exactly on the words listeners
notice most: the long, held ones.

## Why this works without new data

The word-level segment already tells us *how long this reciter actually spent*
on the word — elongation styles, speed, and qirāʾah differences are all baked
into `endMs − startMs`. Tajweed weights only *distribute* that measured time
across the letters. A reciter who stretches the madd spends longer on the
word, and the weights put that extra time on the madd letter. The two sources
correct each other: measured total, rule-based shape.

## Architecture

One **pure** module in `:shared`, compiled once for both platforms like the
other engines:

```
shared/src/commonMain/kotlin/com/beautifulquran/domain/TajweedPacing.kt
web/src/shared/tajweedPacing.ts      (thin wrapper over the Kotlin/JS build)
```

It sits beside `HighlightEngine` (which word, for how long) and feeds
`InkEngine`/renderers (how the ink moves). No Android/DOM types, JVM/Vitest
unit-tested, same purity invariant as `HighlightEngine`.

```
word.arabic (Hafs Uthmani, committed DB) ──► letter events + tajweed weights
                                                    │  time fractions  t₀..tₙ
shaped layout (per platform) ──────────────► width fractions  x₀..xₙ
                                                    │
                              TajweedPacing.Curve: monotone u∈[0,1] → position∈[0,1]
                                                    │
        sweep animates *linear* time; draw maps through the curve
```

Three stages:

### 1. Letter events and weights (pure, shared)

`words.arabic` carries full Hafs orthography — shadda, maddah (ٓ), dagger
alef (ٰ), sukūn marks (ۡ), hamzat wasl (ٱ), quiescent-zero (۟) — so the rules
are deterministic from the string. Tokenize into **letter events** (base
letter + its combining marks), then weight each event in harakah counts:

| Case | Detection | Counts |
|---|---|---|
| Short vowel / tanwīn | fatha, damma, kasra, tanwīn marks | 1 |
| Sākin consonant | sukūn mark | 0.5 |
| Qalqalah sākin | sukūn on ق ط ب ج د | 0.75 |
| Shadda (gemination) | ّ | +1 |
| Ghunnah mushaddadah | shadda on ن or م | +2 instead of +1 |
| Word-internal ikhfāʾ / idghām-ghunnah / iqlāb | ن sākinah or tanwīn before the rule letters | 2 |
| Madd tabiʿi | alif after fatha, و sākinah after damma, ي sākinah after kasra, dagger alef, small و/ي | 2 |
| Madd muttasil / munfasil | maddah ٓ, next base letter *not* mushaddad/sākin | 4 |
| Madd lazim | maddah ٓ, next base letter mushaddad or sākin | 6 |
| Silent letters | hamzat wasl mid-flow, ۟-marked alif, definite-article ل before a sun letter (next letter mushaddad) | 0 |

Normalize to cumulative time fractions `t₀=0 … tₙ=1`. Zero-weight letters
merge into their neighbour's glide (see the curve section). Cross-word **nūn
rules** (idghām / iqlāb / ikhfāʾ) use same-ayah `prevArabic` to hold on the
next word's first letter. The donor keeps its ordinary sweep while the
separate prefix bloom carries ink across the junction; Wasl never accelerates
the donor. Iẓhār (ءهعحغخ) is not connected; across a verse end only where the
reciter is known to join ([below](#join-across-a-verse-end)). Madd ʿāriḍ
letter choice at waqf force-weights the final letter, unless the caller asks
for `Hold.maddAaridWaqf` (see Waqf below).
Counts live as named constants in `TajweedPacing`.

**The counts pick the moment, not the tempo.** An earlier revision spread
every letter by its raw counts and then softened the ratios with a `contrast`
exponent. Both were wrong, for the same reason: see "No slack" below. The
counts now decide only *which* letter is worth holding and *how much* of the
dwell budget it earns relative to other holds in the same word.

**Orthography facts baked into the parser** (verified against every word in
`quran.db` — this text is the QPC Hafs encoding, and two conventions are
easy to get wrong):

- The **voiced sukūn is U+06E1** (small dotless khah, `ۡ`). The round
  **U+0652 marks a letter that is written but never voiced** — the plural-waw
  alif of `قَالُوٓاْ`, the waw of `أُوْلَٰٓئِكَ` — same role as the
  rectangular zero on `أَنَا۠`.
- Tanween has **two families**: the sequential forms (U+064B/C/D, iẓhār) and
  the un-sequenced trio **U+0657/U+065E/U+0656** (`ٗ ٞ ٖ`, ikhfāʾ/idghām
  tanween — thousands of occurrences). Both weigh one count.
- Ikhfāʾ/iqlāb noon is written **bare** (no sukūn mark): `كُنتُمۡ`'s noon
  carries its ghunnah precisely because it is unmarked before `ت`.
- The 2-count small madds: dagger alef U+0670, small waw/yeh U+06E5/U+06E6,
  and small *high* yeh U+06E7 (`إِبۡرَٰهِـۧمَ`).

### 2. Width fractions (uniform in v1; measured is the follow-up)

**v1 ships uniform widths** — each letter event takes an equal slice of the
word box. That keeps the entire feature pure and free of layout plumbing, and
it already delivers ~90 % of the effect: the *timing* (dwell on the madd,
glide over short letters) is exact, only the *position* of the edge is
approximate, and the feathered wash absorbs letter-width error. Silent
letters keep their width slice but no time of their own — their slice is
folded into the adjacent letter's glide (leading silents ride the letter
after them, trailing silents the one before), so the wash crosses the
article of `ٱلضَّآلِّينَ` in motion during the `ضّ` rather than teleporting.

Letter positions are distinct from mask travel: the renderer sweeps across
the word **plus the feather**. `Curve.forWash` maps each interior breakpoint
`x` to `(x + feather / 2) / (1 + feather)`, centring the faded edge on the
held letter. The unread and fully inked endpoints stay 0 and 1, and the
hold's times stay unchanged. Without this conversion, a late madd such as
the alif of `أَوۡلِيَآءَ` (4:144) holds at the end of the word instead.

**Opening ramp.** That centring shifts every interior point by half a
feather while the origin stays at 0, so the curve's first glide had to cross
the half feather *plus* its own letter in a sliver of time. On a wasl-entry
hold (3:7 Alafasy `زَيۡغٞ فَيَتَّبِعُونَ`, a 1.92 s word) the edge reached ~30 %
in ~100 ms and then parked: the opening snapped half-inked instead of fading
in. Every paced word (madd, waqf) had a milder version of the same steep
opening. `forWash` therefore replaces the opening with a straight ramp from
the origin (`openingRamp`): slope = max(plain linear rate, whatever rejoins
the curve by 30 % of the word). After it rejoins, holds, cruise and the waqf
park are untouched; a curve that already opens gently (word-initial madd
crawl) is unchanged. The ramp is in word-time fractions, so longer words get
a longer opening fade. Paper's liquid ink reads `atLetters` (no half-feather
lead-in) and is unaffected. The web runs the same code.

If the Ink Lab audition shows the edge visibly missing letters on long words,
the measured upgrade is:

- **Android** — both Arabic modes already own a shaped `TextLayoutResult`
  (the ayah's, for Arabic-only `shapedWordBloom`; the word's, in the gloss
  grid). `getHorizontalPosition(offset)` at each event-boundary offset gives
  exact shaped x-positions — ligatures like لا simply collapse two boundaries
  to the same x, which the curve handles (zero-width step). Cache per word per
  layout.
- **Web** — one `Range.getBoundingClientRect` per event boundary on the
  mounted glyph span, measured once at Active entry and cached per
  (word, font size). Browsers return correct cluster geometry for shaped
  Arabic where `measureText` on prefixes would not.

### 3. The pacing curve — gate, cruise, hold

**No slack.** Word timings are contiguous: only **0.2 % of segments have any
breath gap at all** (`end == nextStart` everywhere else). So the time inside a
word is strictly zero-sum — every count handed to a madd is taken from its
neighbours, which then run *faster* than the plain sweep. The first revision
spread all letters by their counts and, at `contrast = 0.7`, left the ordinary
letters running **~1.3× the plain rate**: the feature made most of each word
quicker, which is precisely how it read.

The model is therefore a **gated hint**, built from four parts:

- **Gate.** A word is paced only if it holds a genuinely dramatic letter.
  Otherwise `curve()` returns null and the renderer takes the plain sweep, so
  the page is untouched almost everywhere. Measured over the corpus, the
  default (madd only) gates **6.8 % of word tokens** — about one word in
  fifteen — plus every verse-closing word. Enabling ghunnah roughly doubles it.
- **Cruise.** Non-hold letters move at one constant speed, never the raw
  ratios, bounded by `Hold.cruiseCap` as a multiple of the plain rate. **This
  is the honest dial: hold length and ordinary-letter speed are the same
  number.** At a cap of 1 the ordinary letters are never hurried, which also
  means a mid-word madd can buy no dwell — leaving waqf as the only drama.
- **Hold.** The freed time parks the wash on the held letter, entered at the
  midpoint of its own width slot (`HOLD_ANCHOR`) so the glyph is caught
  mid-bloom rather than sustained before or after itself. It creeps through
  `Hold.creep` of that slot while holding, so the ink breathes instead of
  freezing dead. Multiple holds in one word split the budget by excess counts.
  A **word-initial** madd/ghunnah (not a wasl-entry) *crawls* to
  `OPENING_HOLD_MIN` (0.28) over its dwell instead of parking: first-slot mid
  is ~0.10 and stays at resting alpha, but a visible freeze at 0.28 reads as
  start-stop. That is not a wasl connection; iẓhār `ه` after `إِلَىٰ` does
  not join.
- **Waqf.** A verse's closing word is held **2.9× longer** than a mid-ayah word
  (median 2983 ms vs 1040 ms; `ٱلضَّآلِّينَ` in 1:7 runs 6505 ms). That slack is
  real rather than borrowed, so it is budgeted separately (`Hold.waqfShare`)
  and spent on the final letter — the madd ʿāriḍ li-s-sukūn the reciter is
  actually sustaining. This is the one case that deliberately cruises past
  `cruiseCap` (up to ~2.2× the word's own uniform rate, still slower in
  absolute terms than an ordinary word because the word is so much longer).
  `Hold.maddAaridWaqf` moves that park onto the **madd letter the stop
  lengthens** — the ي of "ar-raḥīīīm", with the closing م crossed after the
  park — which is what madd ʿāriḍ actually is. Off by default: the two letters
  are adjacent and the wash feather blurs most of the difference, so flipping it
  page-wide is a pacing change that wants its own review. The basmalah preface
  (`BasmalahWash`) opts in, where that one park is over half the clip.
  This fixed share now paces only the basmalah preface, and closers with
  **Waqf by voice** switched off.
- **Waqf by voice** (`Tuning.waqfByVoice`, Ink Lab → Tajweed, default on). How
  long a reciter holds a closing word is theirs to choose, so a share of the
  word cannot say it: Al-Husary's 5 s `لِّلۡمُتَكَبِّرِينَ` (39:60) was fully inked
  over 3 s before his voice ended. Instead the letters before the stop are inked
  at the **beat the reciter keeps in the rest of the verse**
  (`TajweedPacing.beatMs`: the median time per count over its other words, a
  sākin letter taking a full count), and the hold is **whatever is left of their
  voice** (`closerHoldShare`). It lands on the letter the stop lengthens: the
  madd before the closer, or the alif of a closing fatḥatān (`كُفُورٗا`), silent
  in connected speech. The voice's length is the silence gate's
  (`HighlightWashWindow.voicedMs`). With under three usable words in the verse
  the word's own counts share out its time, the hold counting 4.

  Checked against phoneme CTC on 410 closers that end in a madd and a
  consonant (six reciters, 95 random verses and 39:60): the moment the closing
  letter is half inked, against when it is heard.

  | | median | median error | 90th percentile |
  |---|---|---|---|
  | fixed share | 561 ms early | 561 ms | 1168 ms |
  | by voice | 50 ms early | 98 ms | 193 ms |

  Every other word ends where the next begins, as far ahead of the voice as it
  started (`highlightLeadMs`), but the last word has only the voice to end with,
  so it is held that much longer (`ActiveWord.inkLeadMs`, `closingQuiet`).
  English reading keeps its own clock and the fixed share.
- **Wasl connect (nūn rules).** When the **previous** word ends in nūn sākinah
  or tanwīn and **this** word starts with idghām (`يرملون`), iqlāb (`ب`), or
  ikhfāʾ (the fifteen letters), the nūn is absorbed under wasl and the
  reciter sustains **this word's opening letter** (e.g. `مَن يَقُولُ`,
  `مِن قَبۡلُ`, `نُوحٖ وَٱلنَّبِيِّـۧنَ`,
  `رُّسُلٗا مُّبَشِّرِينَ`). `prevArabic` arms that entry hold. The donor's
  main wash keeps its normal timing and may overlap the connected carry-in;
  it is never compressed to make room for Wasl. During the donor tail, the
  next word's ordinary ink wash begins early: window time
  over the tail maps onto a short main-wash segment (`waslWashProgress` →
  `waslContinuationStart`) with the same feather as the active word, not a
  one-glyph wipe. The soft edge therefore breathes at the main wash rate and
  hands off on the same spatial leading edge when the timing boundary
  arrives. Window progress is **smoothstepped**, and a **speed ceiling**
  stretches short wasl donors (see [Short wasl donors](#short-wasl-donors--speed-ceiling)
  below). When the donor is too short to fit that ceiling, its first 25 %
  remains untouched and only the progress honestly reached is handed to the
  active sweep; the incoming word finishes the same fade instead of snapping
  its opening letter on. That continuation is armed only on a natural adjacent-word
  handoff, never a seek. Same-ayah neighbours (`Hold.connect`, default on), and
  a verse's first word where the reciter ran into it
  ([below](#join-across-a-verse-end)). Iẓhār is left alone.
- **Hum into the next word.** An idghām merges the nūn into the next word's
  first letter, but before an ikhfāʾ or iqlāb letter it is hummed first, and
  the next letter is not heard until the hum is over. The word timings are our
  own hearing of the audio, so that hum is the **donor's** time. Over eighteen
  voices (700 verses each) the last letter of an ikhfāʾ or iqlāb donor is heard
  with 60 to 70 % of the word still to run, against 28 % for other words. The
  plain sweep spread the letters over all of it: As-Sawaigh's `عَاقِرٗا` before
  `فَهَبۡ` (19:5) lasts 2.16 s with its letters said in the first 0.9, and its
  ʿayn was half inked 0.8 s late. So `curve` takes the word the reciter runs on
  to (`nextArabic`, null at a stop or before a repeat) and paces the donor as
  Waqf by voice does a closer: the letters at the verse's beat, the hold on the
  nūn for the rest (`humsInto`, `drawnOutVoice`).

  | 15,764 letters of donors | first letter, median late | every letter, median error |
  |---|---|---|
  | plain sweep | 435 ms | 340 ms |
  | hum held | 180 ms | 135 ms |

  The **next** word keeps its entry hold after an ikhfāʾ or iqlāb, though
  measured there its first letter is no longer than any other (240 ms against
  224). Taking it away was tried: that word fell back to the plain sweep and its
  first letter came 0.25 s later against the voice. A donor of two letters
  (`مِن`) is too short to pace and keeps the plain sweep. An earlier donor curve
  (`1a207c8bc`, removed in #590) squeezed the word to make room for the next;
  this one runs at the reciter's own beat.
- **Waqf length scale.** `Hold.waqfLengthScale` (Ink Lab: **Waqf length
  scale**, shipped default 1) multiplies `waqfShare` by a letter-count ramp: 0 =
  full share on every closer; 1 = linear from ~0 at 3 letters to full share
  at 8+ pronounced letters. Medium closers like `عَظِيمًا` keep a readable
  run-up when the hold slider is high; long closers still park hard.

### Short wasl donors — speed ceiling

**Product case.** Short nūn donors (`مَن`, `مِن`, and similar ~400–600 ms
holds) feed idghām / ikhfāʾ / iqlāb into the next word. The reciter is already
on the **next** opening letter during the donor's tail, so ink must start
blooming that opening **before** the word-timing handoff. Concrete audition
pairs:

| Pair | Where | Rule |
|------|--------|------|
| `مَن يَشْرِى` | 2:207 | idghām (ن + ي) |
| `مِن رَّبِّكُم` | 5:68 | idghām (ن + ر) |
| `مِن قَبۡلُ` | e.g. 2:26 | ikhfāʾ (ن + ق) |

**What went wrong without a ceiling.** The carry-in is a main-wash segment
over the donor's freed tail (`waslWashProgress` → `waslContinuationStart`),
not a full-word sweep. Mapping that segment only onto the last ~18 % of a
~500 ms donor left ~90–250 ms of motion — the next opening **popped** while
wasl **off** still looked soft (whole-word min-sweep). Users correctly
reported: wasl-aware mode looked *worse* than plain wash on these pairs.

**Speed ceiling.** `TajweedPacing.waslPrefixStart(sweepMs, minPrefixMs)` chooses
when the next-letter bloom begins. The reader passes its shipped tuning
explicitly; the no-argument helper default remains the conservative reference
used by the pure pacing tests:

| Constant / knob | Role | Value |
|-----------------|------|-------|
| `DEFAULT_WASL_PREFIX_MS` | Standalone helper / test reference | **480 ms** |
| `Tuning.waslPrefixMs` | Reader target wall-clock for the bloom | **120 ms** |
| `MAX_WASL_PREFIX_WINDOW` | Max fraction of a short donor spent on the bloom | **0.75** |
| `MIN_WASL_PREFIX_WINDOW` | Floor (= final 18% junction) for long donors | **0.18** |
| `DEFAULT_WASL_HANDOFF` / `Tuning.waslHandoff` | Max bloom clock laid before activation | **0.45** |

Ink Lab → **Tajweed** → **Wasl prefix ms** (120–900) live-tunes
`waslPrefixMs`; **Wasl pre-ink** (0–1) controls how much may arrive before
activation. Both persist with the other lab numbers and **Copy values**
includes them.

With the selected reader tuning, a ~500 ms `مَن` claims its final 120 ms for a
smoothstepped fade into `يَشْرِى` / `رَّبِّكُم`; an 800 ms donor uses its final
18 % (~144 ms), and longer donors stay at that late junction.
No connection completes its prefix before activation: the shipped 0.45 clock
cap becomes roughly 0.43 after smoothstep, leaving most of the word's ordinary
wash visible. This matters for wrapped connections such as Alafasy 2:231
`بِمَعۡرُوفٖۚ → وَلَا`: its 2.22 s donor easily fits the old 480 ms bloom and
used to present the opening of `وَلَا` fully formed across the line break.

The default Alafasy timing at 2:207 is shorter still: `مَن` has a 220 ms
segment (254 ms after the sweep floor). Its final 120 ms reaches the shipped
0.45 clock cap (roughly 0.43 after smoothstep), and the active `يَشۡرِي` sweep
continues from exactly that edge. It is never normalized to 100 % merely
because the timing boundary arrived.
An earlier 50 % cap made the old 320 ms floor **unreachable** on short holds
(only ~250 ms actual) — do not reintroduce that without re-checking 2:207.

**Handoff.** When the next word becomes Active on a natural adjacent pass,
the main sweep starts at the prefix edge actually reached. Donors with at
least the target window reach `waslContinuationStart`; shorter donors carry a
partial `waslWashProgress` and finish softly inside the incoming sweep. The
opening letter is neither replayed nor forced complete. Seek / activation bump
does not arm continuation.

**Regression checks.** With Tajweed + Connect on: play 2:207 through
`مَن يَشْرِى` and 5:68 through `مِن رَّبِّكُم` — the next opening must
*ease* in during the donor's end, not snap; the rest of the second word then
continues the same soft edge. With Connect off, behavior matches a plain
word wash (no early prefix). JVM: `TajweedPacingTest` short/long
`waslPrefixStart` cases and connection bloom tests.


Breakpoints `(tᵢ, xᵢ)` — time fraction → width fraction, two per hold and one
per plain letter — are evaluated as a **monotone piecewise-linear** map (a
dozen points; binary search per frame, allocation-free). Monotonicity holds by
construction: both lists are cumulative. Silent letters emit no breakpoint,
which folds their width into the neighbouring glide instead of a same-time
position step. The smootherstep feather softens the remaining corners
spatially; Fritsch–Carlson monotone cubic is a later polish if the corners
ever read mechanical.

Two refinements built into the curve, not the callers:

- **Spoken span vs hold.** `sweepMs` runs to the karaoke hold (`holdEndMs`),
  which would include a breath gap. The curve lays the letters over the
  *spoken* span (`endMs − startMs`) and appends a plateau at
  `(spoken/hold, 1.0)`, so the ink settles when the voice stops. With
  contiguous timings this is almost always a no-op, and correct when it isn't.
- **End easing.** The global cubic-bezier sweep ease is *dropped* for paced
  words (composing it with the curve would distort the hold — the whole
  point). The soft toe and shoulder come from the feather profile, which
  already has zero slope at both ends.

### Silence gate — silence is not part of a word

Word timings are contiguous, so a breath or waqf pause sits *inside* the word
on one side of it: Minshawi's 5:2 times إِنَّ from 74.36 s, but ٱللَّهَۖ's
echo dies away by ~74.45 s and he breathes until 75.48 s. Spread over the
timed span, the ink crept through the silence and then hurried the voiced
letters, and every pacing curve above was laid over time no letter is said in.

The word's clock (`HighlightWashWindow.progressAt`, `VoiceGate`) therefore
counts **audible time only**: progress is audible milliseconds so far over the
word's audible milliseconds. The ink stands still in a pause, starts when the
word's sound starts and finishes when the voice stops; the tajweed curve maps
that audible clock as before. The pauses are the verse's own, read from its
MP3 by the native engine (`native/quiet`, no decode) and the same rules English reading uses (`EnglishPauses`:
median-filtered loudness ≥ 180 ms at 20 dB under the verse's 95th percentile,
plus shallow stops at waqf marks) and pinned once the verse's voice begins, so
a late detection reshapes only words still to come, never the running one.
Short closures (a shadda's held stop, qalqala) stay under 180 ms and keep
moving; a held تّ long enough to read as a pause stands still, which is what
the voice does.

Two guards: a scrap of sound under 250 ms at the very start of the word that
runs straight into a pause is the **previous word's echo** (the timing
boundary fell on it) and counts as silence; and if the pauses would leave
under 80 ms or 15 % of the word audible, the detection is not trusted and the
timed clock is used. Both guards judge only the word's own timed voice
(`HighlightWashWindow.voicedEndMs`): a short word's wash stretched past its
timing reaches into the next word's voice, and a "scrap" that would leave the
word nothing of its own is the word itself, not an echo. A paced word stops
the gate at its spoken end, since its letter curve already rests through the
timed gap. A verse whose audio is not analysed yet also keeps the
timed clock. Ink Lab → Tajweed → **Silence gate** (default on) compares.

**On web** a browser cannot run the native engine, so the loudness comes from
the PCM the tarjīʿ worker has already decoded (`voicePauses.ts`, 13 ms hops,
the same rules; `silence-parity.txt` holds both to the same answers). The gate
is `WashClock`. Each word captures its pauses when it starts, so nothing needs
pinning, and English words keep the timed clock. On 220 verses of five reciters
it found 461 of the 472 pauses the native engine found, with median edges
within 7 ms.

### Join by voice — a written join is drawn only if it is heard

The text is written for wasl, so every nūn sākinah or tanwīn before an
idghām / iqlāb / ikhfāʾ letter reads as a join. But a reciter may stop there,
and then nothing merges: the next word starts afresh. The same pinned pauses
decide it (`WaslByVoice`): a silence within 120 ms of the next word's timed
start is a **stop**, and the join is not drawn. That means no cross-word
bloom, no wasl entry hold on the opening letter, no hum out of the word
before, and neither of them in the English tempo.

At a waqf sign any detected pause there counts. Elsewhere it must last
350 ms or more. Measured on 400 verses each of Alafasy, Husary, Minshawi,
Shuraym and Hani (`native/quiet` levels, the app's pause rules):

- **Marked junctions:** reciters stop 65–100% of the time. Their silences
  run from 180 ms (Shuraym) to over 3 s (Husary).
- **Unmarked junctions:** reciters join 97–99% of the time. The quiet spots
  there split cleanly:
  - 180–300 ms of nasal ikhfāʾ or a voiceless opening (`فَ`, the closure
    of `طَ`). These are the join itself.
  - 390 ms and up of real breath. These are stops.

Until the verse's audio is analysed, the written join stands. Ink Lab →
Tajweed → **Join by voice** (default on) compares.
Web follows the same rule (`WaslByVoice.ts`), for Arabic ink only.

### Join across a verse end

Verses end on a stop unless the reciter is known to run on. Some do: As-Sawaigh
stops on `وَلِيّٗا` (19:5), says it again and joins it, *waliyyay-yarithunī*
(19:6). There the closing word is a word like any other: no waqf hold, and the
next verse's first letter blooms over its tail and takes the wasl entry hold,
exactly as inside a verse. A join with no nūn rule only loses the waqf hold.

**Where** is heard ahead of time, not at playback. Pauses cannot tell: verse
files are cut close to the voice, and most of As-Sudais's full stops have no
pause after them. `tools/build_verse_joins.py` puts the end of each verse and
the start of the next together and has the two recitation models of
`tools/reciter_align` spell the sounds, vowels included. A verse is listed in
`assets/joins/<reciter>.txt` when the last letter is heard with the vowel a stop
drops, going straight into the next word. One model must hear that, the other
must not hear a stop, and the pause between them must be 250 ms at most. In
doubt it is left out and the ink stops as before.

**The held letter.** When the nūn rule applies, the sound the two verses meet on
is a held one, and most of it lies in the *first* verse's file: 19:5 closes on a
whole second of the next verse's yāʾ (El-Minshawi's mujawwad joins, a median
0.6 s). The table gives that span, `surah ayah met end` in ms of the verse's own
clip. The closing word ends where it begins (`ActiveWord.meetingMs`; `finished`
from there on, so its glint and a repeat's orange let go), and the next verse's
first letter is inked over it, in `MEETING_BLOOM_MS`. The ordinary bloom cannot
do that: its feather is nearly two words wide, so a completed one leaves the
letter at 0.4 ink. The letter has a coat of its own (`WaslPrefix.heldProgress`,
`HELD_LETTER_FEATHER`) that stands through the handoff while the word's wash
passes over it. The word then takes no second entry hold. `VerseMeetingInkTest`
reads this off the drawn lines, scroll and page, dark and paper. Inside a verse
the hold is already the next word's own time, so nothing changes there.

**Across the change of file.** The player gives every file a new ink generation
(`PlaybackPositionEvents.inkId`), as it does a seek, so a changed number alone
does not end a join. `playedOn` says the voice got there by playing on; only then,
and only in the very next generation, does the next verse keep the ink it was
lent (`VerseArrival.carries`). Between the files no verse has an active word for
up to half a second, and the lent letter must stand through that too. A test that
feeds both files one generation, or leads the first word in, shows neither.

**At playback** (`VerseJoins.runsOn`) a listed verse runs on only if the next one
follows at once: not with a pause between verses, not when a repeat turns back
there, not at the chapter's end. `ActiveWord.runsOnFrom` then marks the closing
word, and the next verse holds a `VerseArrival` from that word, across the
moment between the two files, to the end of its own first word. A seek, a tap or
another reciter drops it. Arabic ink only, on the scroll and the page; the
**Join by voice** switch turns it off too. On the web the corpus carries the
list (`joins` in `timings/<id>.json`) and the closing word lends through the
shared `WordMotionRegistry`.

## Integration — what changed where (Android, implemented)

- **`InkEngine`** — `sweepMs` unchanged.
  `InkEngine.pacing(arabic, activeWord, isAyahFinal, prevArabic)`
  returns the nullable curve (gated on `Tuning.tajweedPacing`, default on)
  and assembles a `TajweedPacing.Hold` from the tuning, then converts letter
  positions to wash travel with `forWash(pacedFeather)`;
  `InkEngine.pacedFeather()` supplies the paced edge. Knobs on the Ink Lab's
  **Tajweed** tab: the `tajweedPacing` master toggle, `holdMadd` /
  `holdGhunnah` / `holdWaqf` / `holdConnect`, and the `cruiseCap`,
  `waqfShare`, `waqfLengthScale`, `holdCreep` and `pacedFeather` sliders.
  `drawnOutVoice` gives a closing word, or one that hums into the next, its
  `TajweedPacing.Voice`.
- **`ActiveWord`** — carries `spokenMs` (segment end − start) alongside the
  karaoke-hold `durationMs`, so the curve can rest after the voice stops.
- **Renderer** — `AyahBlock` computes the active word's curve next to
  `sweepMs` and threads it the same way (`WordUnit`, `ResponsiveHafsAyah`).
  With a curve, `rememberLetterSweep`'s `Animatable` animates **linear** time
  0→1 over `sweepMs` and the returned state is `derivedStateOf
  { curve.at(clock) }` — the bezier sweep easing is dropped for paced words
  (it would distort letter timing; the feather profile keeps the soft
  toe/shoulder). Pacing costs one curve lookup per frame, zero extra
  recompositions. The clock is captured at Active entry like `sweepMs`, but
  the curve itself is tracked live (`rememberUpdatedState`), so every Ink Lab
  knob reshapes the word already on screen instead of waiting for the next
  activation. `AyahBlock` also passes `isAyahFinal` (the active word's position
  vs `ayah.words.last()`), which arms the waqf hold, and the previous word's
  `arabic` for wasl nūn entry. A detected connection separately
  drives a main-feather wash overlay on the next shaped word over the prior
  word's wasl window (default final 18%; short donors stretch earlier via
  `waslPrefixStart`), advancing only to `waslContinuationStart` (not a full
  wipe); on handoff that edge holds and the main wash resumes from the same
  progress, so the wāw/other target never dims or restarts.
- **Feather** — the make-or-break visual change, and the one the first
  revision got wrong. `letterFadeIn`'s wide edge is *what makes the reveal
  ethereal*: at 1.6× the word width the wash reads "closer to a whole-word
  breath than a moving edge" (its own comment in `ui/theme/Fade.kt`). Ratio
  pacing was too subtle to see at that width, so it narrowed the edge to
  0.3–0.8 — up to 3× sharper — and the softness went with it. A hold does not
  need a sharp edge: the bloom visibly *stopping* is legible at any feather.
  So `pacedFeather` ships slightly sharper than `washFeather` (1.1092 vs 1.6)
  so holds stay legible without a hard edge, and remains a slider for
  auditioning. `ShapedWordBloom.InkReveal` keeps its optional per-bloom
  `feather` override for that path.
- **Web renderer (pending)** — `runWash` accepts a `(t: number) => number`
  easing in place of the bezier tuple (Motion supports custom easing
  functions); the active-word wash passes the curve, everything else keeps
  the bezier. The 48-step mask quantization is applied *after* the curve, so
  plateaus render as repeated identical masks — free.
- **Repeat wash** — a repeated active word captures the same curve and paced
  feather as first-pass ink. Its live clock follows the raw spoken dwell with
  no visual minimum, so short segments cannot accumulate delay; `repeatSweepMs`
  is only the fallback when no active timing clock exists. Each word owns its
  residual finish independently, while long madd/waqf repeats visibly sustain.
  `secondaryAlpha` gloss/translit tracking (it reads the paced sweep value,
  so the gloss breath follows the dwell), all `HighlightEngine` semantics,
  the 33 ms poll.

**No DB or pipeline change.** Weights derive at runtime from `word.arabic`
(a one-pass scan of ~10 chars per word boundary), so there is no
`DB_FILE_NAME` bump, both platforms read the same committed text, and the
count constants stay tunable without a data rebuild.

## Failure modes and fallbacks

The curve is nullable end-to-end; `null` means "today's behavior" (bezier
sweep, 1.6 feather). Fall back when: the toggle is off, the word has fewer
than three pronounced letters, or nothing tokenizes. A full-DB sweep of the
implementation over all 77,429 words: zero failures, zero monotonicity
violations, 63,313 words (82 %) get curves, and the 14,116 fallbacks are
exactly the short function words (`فِي`, `مِن`, `مَا`, `ٱللَّهِ`…) where a
constant sweep is already right.

Known approximations, accepted for v1:

- Counts assume uniform tempo within a word; real reciters also glide.
- Widths are uniform per letter event (see the width-fractions section).
- Cross-word nūn rules (idghām / iqlāb / ikhfāʾ) are implemented; iẓhār is
  not. Hamzat wasl is
  always treated as elided (true mid-flow, slightly early at an utterance
  start).
- Word-level `startMs`/`endMs` are themselves ±73 ms — letter pacing inherits
  that, which is fine: the feathered edge is a wash, not a cursor.

## Validation and the data-driven v2

The `~/qasr` CTC pipeline (wav2vec2 forced alignment) emits
**character-level token times** — exactly letter-level ground truth. Before
shipping, use it offline to:

1. **Calibrate** the count constants: fit average ms-per-count per rule class
   across a sample of reciters (is Hafs muttasil closer to 4 or 5 for our
   reciter set? how long is a real qalqalah?).
2. **Regression-test** the heuristic: compare predicted letter fractions
   against CTC letter times on a few hundred long words; a mean fractional
   error target (say < 10 % of word duration) decides whether v1 ships.

If the heuristic proves too coarse for some reciters, v2 ships *measured*
per-word letter fractions as a compact DB column (per reciter, quantized
bytes) — same `TajweedPacing.Curve` consumer, different producer, and only then does
the DB version bump. The engine design is identical either way, which is why
the curve, not the weights, is the module boundary.

## Testing

- `TajweedPacingTest` (JVM, implemented) is a spec for the **gate** as much as
  the hold: `صِرَٰطَ` and `أَنۡعَمۡتَ` carry nothing dramatic and must return
  null; `ٱلضَّآلِّينَ` must all but stop on its madd while an equal slice of
  cruising covers real distance; `ٱلنَّاسِ` holds only when ghunnah is enabled;
  `cruiseCap = 1` refuses a mid-word hold but still allows waqf; the closing
  letter of a verse-final word swallows over half the sweep; a bigger
  `waqfShare` buys a longer stillness and `waqfLengthScale` protects short /
  medium closers' run-up;
  wasl entry (`مَن`→`يَقُولُ`, ikhfāʾ, iqlāb) parks on the next opening letter
  without changing the donor's own pacing; the exact 4:163
  `نُوحٖ`→`وَٱلنَّبِيِّـۧنَ` pair blooms its wāw over the prior-word tail
  (smoothstepped; reader-tuned to 120 ms while the standalone helper keeps its
  conservative 480 ms reference); no segment anywhere outruns the cruise cap;
  and every
  knob combination stays monotone and bounded with exact endpoints. **The
  golden literals must stay byte-identical to the DB** — an
  editor or tool that NFC-normalizes the file fuses `ا + ٓ` into precomposed
  `آ` (U+0622) and silently changes the weights (the parser now unfuses U+0622
  defensively, but the DB itself is always decomposed).
- **Full-corpus sweep** — all 21,216 distinct words (77,429 tokens) ×
  `cruiseCap {1, 1.25, 1.6}` × `isAyahFinal {false, true}` ×
  `spokenFraction {0.5, 1}`, with ghunnah on: **zero monotonicity violations,
  zero cap breaches, exact endpoints throughout**; the default gate admits
  6.8 % of tokens and the waqf rule produces a hold for 81.8 % of words when
  they close a verse (the rest are too short to pace). Run against the
  compiled implementation as a temporary test and deleted — JVM unit tests
  have no SQLite driver (invariant #5).
- **On-device audition** — playing 1:7 with pacing on and sampling the frame
  luminance over `ٱلضَّآلِّينَ` at 15 fps gives the intended three-act shape:
  the wash cruises from 24 % to 68 % ink over 0.87 s, holds between 68 % and
  70 % for **1.73 s**, then releases to full over the last 0.8 s.
- Existing `HighlightEngine`/`InkEngine` tests untouched — nothing upstream
  changed.

## English follows the tempo, not the letters

The full design, its measurements and fences: [ENGLISH_PACING.md](ENGLISH_PACING.md).

English ink follows the reciter's tajweed tempo too — the reciter recites at
that pace, so a steady English wash drifts against the voice. It cannot take
the letter map itself: that parks on a held madd and then races, because
prose has no letter being held (29c47d4e9 measured 35% of recitation time on
paced words, the English up to 1.0 s ahead or 0.7 s behind). So English reads
`Curve.tempo(strength, spokenFraction)`: the letter map's speed blended with
the steady clock, `strength` of the former (`Tuning.englishTajweedTempo`,
Ink Lab "English tajweed tempo", default 0.6, 0 = steady). It slows on held
letters (0.4x at 0.6, never zero) and quickens through short ones, keeps
exact endpoints, and rests at the voiced end through a breath.

Both joins of a word count, as they do for the Arabic
(`InkPolicy.englishTempo`, one function for Android's scroll and leaf and the web's leaf): the wasl
entry from the word before, and the hum into the word the reciter goes on to.
On عَاقِرٗا فَهَبۡ (19:5) "barren" is laid on the verse's beat while the
letters are said, then slows over the tanwīn's hum and leads into "So give". A
heard stop or a jump back joins nothing.

- **Scroll English** reads one verse clock (`EnglishScrollClock`): each gloss
  is anchored to its Arabic word (or the words it was merged across), follows
  that word's tempo inside it, finishes at the voiced end and holds through a
  real pause, and the whole track is speed-smoothed (`EnglishSmoothTrack`,
  Ink Lab "English smoothing", σ 100 ms). Word-by-word windows changed speed at
  every boundary — p90 3.6x, p99 7.6x over 4,236 real fills — and read as
  jerks; smoothed they are 1.3x / 1.5x, with no fill under 100 ms and about a
  fifth of a character of drift inside a pause.
- **Mushaf English** keeps its continuous verse clock; `EnglishTempoWarp`
  maps each spoken Arabic word's media span onto itself through its tempo
  before the audible clock, the literal-finish pace and every inverse read it.
  Word boundaries, pauses and deadlines land at the same media time. Words
  overlapping a neighbour or holding measured quiet keep the steady clock.
  Its ink distance is then speed-smoothed the same way (before blank space is
  mapped back, so spaces still take no time): on Hani 64:1 the largest speed
  change in 60 ms falls from 2.4x to 1.25x.
- **Heard pauses.** Word timings rarely mark a stop — 96% of word boundaries
  leave under 20 ms — so a breath or waqf sits inside the word before it and
  the English ran straight through it. `EnglishPauses` reads the verse's own
  audio (the tarjīʿ decoder's cache) for stretches ≥180 ms whose
  median-filtered loudness is 20 dB under the verse's 95th percentile: 26 of
  27 of Hani's measured pauses on a 25-verse sample, a little early (the
  voice's tail). Both English clocks take that time out of the word, so its
  English lands as the voice stops and stands still for the whole silence;
  the smoothing narrows to nothing at a pause (and at the verse's ends), so
  the stop is crisp. Pauses are pinned once a verse's voice begins (a late
  detection never rebuilds a running clock); this verse and the next two are
  decoded ahead. On Hani 64:1 the leaf now holds on "[all] praise," through
  the 9.44–9.80 s breath instead of drifting on.
  At a word the Mushaf marks for a stop (ۖ ۗ ۚ ۘ ۛ, saktah ۜ; never ۙ) a pause
  can be shallow — Alafasy after رَبِّنَاۗ in 3:7 sits only 15–19 dB under his
  voice — so next to a marked word −12 dB for ≥150 ms counts
  (`EnglishPauses.MARKED_DB`). At 3:7's four marked boundaries he holds below
  −12 dB for 400–850 ms. It is applied only at marked words: the same window
  around unmarked ones finds up to 440 ms. See docs/ENGLISH_PACING.md. A word timed to
  start a breath before the silence keeps no sliver (<120 ms) of ink ahead of
  it: that sliver read as flowing on into the next word.
- **Lead.** In English reading the highlight clock runs
  `Tuning.englishLeadMs` (Ink Lab "English lead", 200 ms) ahead of the voice.
  A reader takes in a word's meaning as it is heard; ink that only finishes as
  the Arabic word ends reads as behind. It is a shift, not a shortened sweep,
  so nothing stops at a word. At a pause the ink lands that much early but
  holds on until the voice returns (at most 60% of the speech after it), so
  the next word leaves with the reciter, never before him.
- Web English Scroll does not follow the tempo yet.

## Non-goals

- No tajweed *color-coding* of letters (this is motion, not annotation — the
  paper metaphor stays monochrome ink).
- No per-reciter rule variation in v1 (qirāʾāt differences, personal madd
  lengths) — that is exactly what the measured v2 is for.
- No changes to word-level sync, repeats, or the poll cadence.
