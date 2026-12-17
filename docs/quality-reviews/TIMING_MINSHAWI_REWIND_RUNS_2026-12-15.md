# Minshawi rewind runs — #976 (2026-12-15)

The device Lab patch for Minshawi Murattal 5:2 removes an orange repeat of
إِنَّ ٱللَّهَ (words 49–50) near the end of the ayah, and keeps the real
repeat of وَلَا ٱلۡقَلَـٰٓئِدَ (13–14). The maintainer reported that this reciter "has
some issues with repetition", so the whole voice was reviewed, not only the
reported ayah.

## Source trace

Minshawi is an authenticated QF runtime voice (app 4, QF 9). The delivered row,
the October 28 private runtime and an offline replay of master all agree. The
authenticated snapshot itself already has the shape, 360 ms later on the
chapter clock:

```text
47 [71250–73320]  48 [73320–73440]  49 [73440–73748]  50 [73748–74340]
49 [74360–76530]  50 [76530–77690]  51 …
```

ٱللَّهَ (48) gets 120 ms, and the first إِنَّ ٱللَّهَ 308 and 592 ms, all inside the
held ٱللَّهَ of وَٱتَّقُواْ ٱللَّهَ. qdc ran its labels ahead, then rewound to the
real words. Cleaning, corrections, repairs and holds pass the row through
unchanged: the labels are too long for the cleaner's 200 ms rewind-onset floor,
and a two-word loop looks the same as a genuine re-say.

## The class and the detector

Any rewind can hide this: the labels right before it may be words the reciter
has not reached yet. `tools/audit_rewind_runs.py` takes every rewind whose
preceding labels are consecutive new words, each recited again after the
rewind (its *run*). It tests every way of dropping the run's last k labels, through
the exact typed operation that ships (`discard_unspoken_rewind_onset`,
generalized from one label to a run). Same-word pairs (`14,14`) stay with the
held-word audit.

Both models force the delivered and dropped sequences against the same neural
emissions. A drop is accepted only when:

1. Arabic XLSR and MMS/uroman choose the same drop, each by more than
   0.001 log-probability per frame;
2. each dropped label's *weaker copy* (it or its returning copy) is below 0.4
   on both models — label ordinals cannot say which copy a one-copy
   transcript removed, see `tools/rewind_run_evidence.py`;
3. no kept word is voiced inside the interval the preceding word takes over;
4. several drops in one row pass as one joint sequence.

Sequence scores ignore stored boundaries, so criterion 3 guards them: a drop
that hands a voiced word's onset to its neighbour would start that word late
(in 2:14, dropping both قَالُوٓاْ ءَامَنَّا labels would have started قَالُوٓاْ
3.9 s late; the accepted drop removes only ءَامَنَّا). The weaker-copy limit
is calibrated: of 1,365 first-pass labels in
Minshawi rewinds that both models hear as genuine, 26 have a weaker copy below
0.5 on both models, 17 of them between 0.4 and 0.5, and 9 (0.66%) below 0.4.
Two candidates that passed at 0.5 (9:109, 23:27) fall in that band and stay
at baseline.

## Coverage and dispositions

| Scope | Rows | Rows with runs | Rewinds |
|---|---:|---:|---:|
| Delivered corpus, all 19 voices | 118,475 | 7,280 | — |
| Minshawi Murattal, scored on both models | 6,236 | 438 | 499 |

Every one of Minshawi's 438 rows was scored by both models with no errors.
Holds, corrections and existing verdicts were not excluded; none of the
accepted rows had one.

| Rewind disposition | Count |
|---|---:|
| Retain: both models hear the first pass | 328 |
| Uncertain: the models disagree or gain too little | 152 |
| Uncertain: both copies of a dropped label are heard | 13 |
| **Accept** | **6** |

Accepted rows (baseline → candidate occurrence sequence):

| Ayah | Shape | What the models hear |
|---|---|---|
| 2:14 | `5,6,5,6` → `5,5,6` | قَالُوٓاْ, a breath, قَالُوٓاْ ءَامَنَّا; the first ءَامَنَّا label sat in the breath |
| 5:2 | `48,49,50,49,50` → `48,49,50` | the reported run, inside the held ٱللَّهَ |
| 10:22 | `16,17,18,16,17,18` → `16,17,16,17,18` | the reciter restarts before word 18 |
| 12:31 | `7,8,9,6,7,8` → `7,8,6,7,8` | restart before word 9 |
| 18:49 | `8,9,10,8,9,10` → `8,9,8,9,10` | restart before word 10; both models give the first 10 ≈ 0 |
| 73:20 | `74,75,76,75,76` → `74,75,76` | the 5:2 shape: 75–76 inside the held 74 |

In each, only the dropped labels disappear; the preceding word's end extends
over them and no other start or end moves. The genuine repeats in the same
rows, including 5:2's 13–14, are unchanged.

## Lab boundary edits not adopted

The Lab patch also moves several starts. Both models place them as follows
(stored → Lab → XLSR/MMS forced start, ms):

| Word | Stored | Lab | Forced |
|---|---:|---:|---:|
| 47 وَٱتَّقُواْ | 71,250 | 71,636 | 72,376 / 72,356 |
| 49 إِنَّ | 74,360 | 74,970 | 75,496 / 75,556 |
| 50 ٱللَّهَ | 76,530 | 74,980 | 76,617 / 76,557 |
| 51 شَدِيدُ | 77,690 | 77,485 | 77,797 / 77,777 |

Words 47 and 49 are stored about 1.1 s early: qdc tiles the breath before them
onto the next word. The Lab's 50 and 51 are further from both models than the
stored marks. These are boundary questions of another class (onsets inside a
pause), not repeats, and remain at baseline.

## Remaining work

- The other five QF voices (2,311 rows with runs) and the independent voices
  are inventoried but not acoustically scored. This class review is partial;
  see `tools/timing_verdicts/OUTSTANDING.md`.
- 156 Minshawi rewinds are uncertain and keep their delivered timing.
- No manual listening is claimed; the evidence is two forced-alignment models
  on the exact EveryAyah recordings.

## Delivery

The release database is content-identical (every table); no asset version
changes. The six rows ship through the reviewed runtime views:
`tools/timing_corrections/Minshawy_Murattal_128kbps.json` (generated),
verdicts in `tools/timing_verdicts/qf-source-transition.json`, evidence in
`tools/timing_evidence/rewind-run-review.json`. An offline authenticated replay
changes exactly these six rows against the October 28 runtime; all other
118,469 rows are identical.

The private runtime build had failed since the own-aligned voices arrived in
November: its review gate compared them with the October baseline, which
predates them. Independent voices absent from the baseline are now left to the
release delta gate. Every voice the baseline holds is still reviewed, and
master then reproduces the live runtime exactly.
