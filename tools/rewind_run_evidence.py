"""Two-copy proof for labels dropped before a rewind (#976).

``discard_unspoken_rewind_onset`` drops labels qdc ran ahead of the reciter:
Minshawi 5:2 ``48,49,50,49,50`` becomes ``48,49,50``. The two transcripts differ
by one copy of the run, so a CTC label ordinal cannot say which copy is
removed. Forced through the delivered row, XLSR hands the real إِنَّ ٱللَّهَ to
the FIRST copy (0.50, 0.67) and starves the second (0.02, 0.00); the ordinary
removal gate reads the first copy's confidence as a heard deletion.

The question the audio can answer is whether there are two copies. Each
dropped label is paired with its returning copy, and the weaker of the two is
the copy the model found no speech for. Every pair's weaker copy must stay
below ``MAX_WEAKER_COPY`` (0.4) on the model, recomputed from raw emitting frames. A reciter who
really said the run twice gives both copies their own speech, so both are
confident and the repeat stays.

The preceding word takes the dropped interval, so no retained word may be
voiced inside it. Minshawi 2:14 fails this: both models prefer one قَالُوٓاْ
ءَامَنَّا, but still voice قَالُوٓاْ at 4.66 s, inside the 4.56–8.51 s run the
drop would give to ءَامَنُواْ. Its stored timing would start 3.9 s late.

An exact frame-for-frame ownership proof (as for held-word merges) is too
strict here: canonical transcripts omit word-final vowels, and a starved copy
can claim one (MMS 5:2 frame 3880, the fatha of ٱللَّهَ before شَدِيدُ, 0.94)
that no candidate token emits.
"""
import math

import build_db as build

# Calibrated on Minshawi's 1,365 first-pass labels of rewinds both models hear
# as genuine (2026-12-15): 26 have a weaker copy below 0.5 on both models, 17
# of them in 0.4–0.5; 9 (0.66%) fall below 0.4. A drop also needs both models'
# sequence preference, which those genuine rewinds do not have.
MAX_WEAKER_COPY = 0.4
# Forced starts this close to the end of the dropped interval are boundary jitter.
ONSET_TOLERANCE_MS = 250


def _mean(word):
    frames = word["labelFrames"]
    if not frames or len({f for f, _, _ in frames}) != len(frames):
        raise ValueError("missing or duplicated emitting frames")
    if any(type(f) is not int or f < 0 or type(t) is not int or t < 0 or
           type(p) not in (int, float) or not math.isfinite(p) or not 0 <= p <= 1
           for f, t, p in frames):
        raise ValueError("invalid emitting frame")
    mean = sum(p for _, _, p in frames) / len(frames)
    if not math.isclose(word["meanLabelProbability"], mean, rel_tol=1e-6, abs_tol=1e-9):
        raise ValueError("confidence differs from raw frames")
    return mean


def _segments(words):
    return [[w["position"], w["storedStartMs"], w["storedEndMs"]] for w in words]


def run_groups(before, windows):
    """``[(owner, dropped, returning)]`` baseline indices for each exact window."""
    groups = []
    for window in windows:
        matches = [i for i in range(len(before)) if before[i:i + len(window)] == window]
        if len(matches) != 1:
            raise ValueError("rewind window changed or is ambiguous")
        owner = matches[0]
        dropped = list(range(owner + 1, owner + len(window) - 1))
        rewind = owner + len(window) - 1
        returning = [next(j for j in range(rewind, len(before)) if before[j][0] == before[i][0])
                     for i in dropped]
        groups.append((owner, dropped, returning))
    return groups


def apply_windows(before, windows):
    out = [list(s) for s in before]
    for window in sorted(windows, key=lambda w: next(
            i for i in range(len(before)) if before[i:i + len(w)] == w)):
        out = build.discard_unspoken_rewind_onset(out, window, True)
    return out


def _speakers(before, groups, group):
    """Candidate indices of the owner through the word after its returning run."""
    removed = {i for _, dropped, _ in groups for i in dropped}
    index = {old: new for new, old in enumerate(i for i in range(len(before)) if i not in removed)}
    owner, _, returning = group
    last = len(before) - len(removed) - 1
    return list(range(index[owner], min(index[max(returning)] + 1, last) + 1))


def voiced_inside(group):
    """Retained words whose forced onset falls inside the dropped interval."""
    lo, hi = group["droppedIntervalMs"]
    return [w for w in group["candidateWords"][1:]
            if lo <= w["forcedStartMs"] < hi - ONSET_TOLERANCE_MS]


def build_proof(before, windows, baseline_words, candidate_words):
    """What the gate recomputes, from the delivered row's and candidate's forced words."""
    groups = run_groups(before, windows)
    out = []
    for group, window in zip(groups, windows):
        owner, dropped, returning = group
        pairs = [[baseline_words[i], baseline_words[j]] for i, j in zip(dropped, returning)]
        speakers = [{k: candidate_words[i][k] for k in
                     ("position", "storedStartMs", "storedEndMs", "forcedStartMs")}
                    for i in _speakers(before, groups, group)]
        out.append({"window": [list(s) for s in window], "copies": pairs,
                    "weakerCopyMaxLabelProbability": max(min(_mean(a), _mean(b)) for a, b in pairs),
                    "droppedIntervalMs": [before[dropped[0]][1], before[dropped[-1]][2]],
                    "candidateWords": speakers})
    return out


def rewind_run_problem(before, after, model):
    """Validate dropped pre-rewind labels by their weaker copies, or explain why not."""
    try:
        proof = model["rewindRun"]
        if proof["transcriptPolicy"] != "canonical":
            return "unknown acoustic spelling"
        windows = [group["window"] for group in proof["groups"]]
        if not windows or apply_windows(before, windows) != after:
            return "not exactly the reviewed rewind-run drops"
        dropped_confidence = []
        groups = run_groups(before, windows)
        for (owner, dropped, returning), group in zip(groups, proof["groups"]):
            if group["droppedIntervalMs"] != [before[dropped[0]][1], before[dropped[-1]][2]]:
                return "stale dropped interval"
            if _segments(group["candidateWords"]) != [after[i] for i in _speakers(
                    before, groups, (owner, dropped, returning))]:
                return "stale candidate words"
            if any(type(w["forcedStartMs"]) is not int for w in group["candidateWords"]):
                return "invalid candidate onsets"
            if voiced_inside(group):
                return "a retained word is voiced inside the dropped interval"
            pairs = group["copies"]
            if [_segments(pair) for pair in pairs] != [[before[i], before[j]]
                                                      for i, j in zip(dropped, returning)]:
                return "stale run copies"
            weaker = max(min(_mean(a), _mean(b)) for a, b in pairs)
            if not math.isclose(weaker, group["weakerCopyMaxLabelProbability"], rel_tol=1e-9, abs_tol=1e-12):
                return "stale weaker-copy summary"
            if weaker >= MAX_WEAKER_COPY:
                return "both copies of a dropped label are heard"
            dropped_confidence.extend(_mean(a) for a, _ in pairs)
        if not math.isclose(max(dropped_confidence), model["removedOccurrenceMaxLabelProbability"]):
            return "stale removal confidence"
    except (KeyError, TypeError, ValueError, IndexError, StopIteration):
        return "invalid rewind-run proof"
    return None
