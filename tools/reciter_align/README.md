# reciter_align: word timings from a reciter's own audio

Aligns whole-surah recordings of any reciter to the canonical Quran text in
`data/quran.db`, with no third-party timing data. It exists so a reciter who
has no published word timings can still get karaoke-style highlighting, and so
that the result is ours to ship.

```
whole-surah audio ──► CTC emissions (MMS) ──► route resolution ──► word times
                                              (openings, repeats)      │
                      second model (XLSR) ◄── audit every verse ◄──────┤
                      energy edges ───────────────────────────────────►┘
                                              ▼
                                  one hash-pinned artifact (json.gz)
```

## Using it

Needs `torch`, `transformers`, `uroman`, `numpy`, `ffmpeg`, and
`ctc-forced-aligner` from GitHub (see `requirements.txt`). A GPU makes the
models ~100x faster; the alignment itself is CPU.

```sh
cd tools
python -m reciter_align align  --audio DIR_OF_SURAH_AUDIO --work WORKDIR          # resumable
python -m reciter_align report --work WORKDIR
python -m reciter_align pack   --audio DIR --work WORKDIR \
       --reciter Some_Reciter_128kbps --out timing_sources/some-reciter-alignment.json.gz
```

For a reciter published as one file per verse (EveryAyah's `SSSAAA.mp3`),
first join each surah's clips, then align and pack the joins:

```sh
python -m reciter_align join  --clips DIR_OF_SSSAAA_MP3 --audio JOINED
python -m reciter_align align --audio JOINED --clips --work WORKDIR
python -m reciter_align pack  --audio JOINED --clips --work WORKDIR --reciter SLUG --out FILE
```

The join puts one second of digital silence between clips and records where
each begins (`clips.py`); `build_db.load_clip_alignment_timings` subtracts it.
`align --clips` aligns every clip on its own, to its own verse's text, and
writes the surah's record on the joined clock. Aligning the join as one
recording let words cross into neighbouring clips, which the player never
plays together (EveryAyah's Maher 2:258 file also holds all of 2:259).

`--pattern` names the per-surah file (default `{surah:03d}.mp3`). Re-running
`align` skips surahs already in `WORKDIR`; `--force` redoes them. On a GPU shared with
other work, `--swap-models` keeps the three models in RAM and moves each onto the GPU only
while it computes (and the primary one window at a time), so ~2.5 GB of free VRAM is
enough. Same models and precision; fp16 kernel choice can move a boundary by a 20 ms frame.
`python3 tools/test_reciter_align.py` runs the offline tests (synthetic
audio, no models).

## What it does, and why

* **Text, not transcription.** Forced alignment of the *known* verse text keeps
  words in canonical order and names every word. `text.py` reduces words to
  bare letters (marks removed, hamza folded), which is what both models know.
* **Windows.** Hours of audio don't fit one CTC trellis. `windowed.py` aligns
  overlapping 4-minute windows and commits only words far from a window's end.
  Each window's text is sized for a deliberately slow reciter so it always
  fits. A wildcard ("star") absorbs audio outside the text at each window
  edge. Stars *between* words are off: they let a word slide to a look-alike
  sound far away at no cost. A later window's leading star normally skips a
  phrase said again (the route search then inserts it), but it could also skip a
  whole reading whose words are said again later (Ajmi reads 63:10-11, then both
  again). When it swallows speech, the window is also aligned without it, and
  that placement wins if it costs at most 2 log-prob per skipped second (a
  genuine reading: ~1.1/s; a skipped repeat: 3.5-12/s).
* **What was actually said.** Recordings contain speech the text lacks: an
  istiadha/basmala at the start *and* at section breaks inside long surahs,
  and phrases or whole verses said twice. `route.py` finds audio that the
  aligned words leave unexplained (or words squeezed into the wrong place)
  and scores competing explanations against the same audio by CTC
  likelihood: nothing extra, an opening (3 variants), or "the previous N
  words again", tried at every nearby insertion point. Speech none of those
  explains is then tried as whole verses said again, inserted at each verse end
  up to `max_back` words on: a reciter going back over two verses leaves the
  first reading unexplained far before the one place the repeat can go.
  Overlapping whole-verse repeats from one round keep only the strongest, and a
  round whose whole-verse repeats leave more text than the audio holds has them
  undone. The best wins only if
  it beats "nothing extra" by a clear margin. Re-aligns and repeats until
  stable. Whatever stays unexplained is reported, never forced.
* **Edges.** CTC marks the surest frame of a token, a little inside the sound.
  `acoustics.py` finds where sound physically starts and stops from 10 ms
  energy, for cutting audio at verse seams.
* **Audit.** `crosscheck.py` re-aligns each verse with a different model
  (XLSR-53 Arabic) inside that verse's acoustic window and lists every word
  whose start differs by more than 200 ms. Disagreements are listed for review,
  never averaged.

## The record

Per surah (`artifact.py`): `words` `[ayah, pos, startMs, endMs, meanLogProb]`
in spoken order (repeats included, so positions can go backwards); `runs`
(one per consecutive stretch of one ayah, with acoustic `onsetMs`/`offsetMs`);
`openings` (istiadha/basmala heard, with where they fall); and `review`
(insertions, unexplained speech, weak words) plus `check` (audit summary).
Word `endMs` is the model's last token, not the end of the sound; use the
run `offsetMs` for audio edges.

## Known limits

* A short repeat of one tiny word can score below the acceptance margin and is
  left in `review.unexplainedSpeech`.
* Accuracy on word starts is a CTC spike, typically 20-30 ms from a second model; ~1-2 % of words
  disagree by over 200 ms, mostly where one word ends in the letter the next
  begins with.
* Measured against quran.com's segments for Hani Ar-Rifai, Alafasy and Husary
  (10 surahs, ~4,000 words, their own whole-surah files): word starts inside a
  verse agree to a median of 30-40 ms, ~80 % within 100 ms, with no constant
  bias. Verse starts sit on the acoustic onset; quran.com's begin in the pause
  before. Most larger differences are quran.com tiling a pause into the next word.
* Idgham into a following word is said as one merged sound. The letter models
  give it one consonant, so `text.py` passes the shadda on a word's first letter
  as a doubled letter and drops the bare nun before it. Without that the word
  started after its ghunna, up to 0.8 s late. The check and arbiter models hear
  it late too, so the arbiter never moves such a word's start. Idgham into ي/و
  (no shadda written) is unchanged.
* `ctc_forced_aligner`'s native Viterbi crashes, or silently corrupts memory, on
  windows barely longer than their text (fuzzed: up to ~1.3 frames per token).
  `viterbi.forced_align` sends anything under 2 frames per token to the numpy path.
* Only Arabic through `ara` uroman (MMS) and Arabic letters (XLSR).
