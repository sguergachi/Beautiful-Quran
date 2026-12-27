#!/usr/bin/env python3
"""Offline tests for tools/find_late_tails.py and retime_late_tail (no models, no audio)."""

import json
import sqlite3
import sys
import tempfile
from pathlib import Path
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))

import find_late_tails as f  # noqa: E402
from build_db import retime_late_tail  # noqa: E402

# Hani 109:6 as delivered: دِينِ timed 3780-4135 after the voice stops (~3630).
ROW = [[1, 110, 660], [2, 660, 1430], [3, 1430, 3780], [4, 3780, 4135]]
KEY = (7, 109, 6)
XLSR = [(110, 742, 0.9), (742, 1565, 0.94), (1745, 2167, 1.0), (2387, 3631, 0.65)]
MMS = [(120, 742, 0.8), (742, 1605, 0.69), (1705, 2147, 0.57), (2387, 3631, 0.53)]
XLSR_MODEL = "jonatasgrosman/wav2vec2-large-xlsr-53-arabic"
MMS_MODEL = "MahmoudAshraf/mms-300m-1130-forced-aligner"


def audit(row, forced, model, key=KEY):
    return {
        "reciterId": key[0], "surahId": key[1], "ayah": key[2], "model": model,
        "audioSha256": "a" * 64, "audioDurationMs": 5016,
        "words": [{"position": seg[0], "storedStartMs": seg[1], "storedEndMs": seg[2],
                   "forcedStartMs": s, "forcedEndMs": e, "meanLabelProbability": p}
                  for seg, (s, e, p) in zip(row, forced)],
    }


def review(row=ROW, xlsr=XLSR, mms=MMS, baseline=None, onset=0):
    """Run the review on one row in throwaway databases; return its disposition record."""
    with tempfile.TemporaryDirectory() as tmp:
        tmp = Path(tmp)
        for name, rows in (("live.db", row), ("base.db", baseline or row)):
            with sqlite3.connect(tmp / name) as db:
                db.execute("CREATE TABLE timings (reciter_id INT, surah_id INT, ayah_number INT, "
                           "segments TEXT, audio_onset_ms INT)")
                db.execute("INSERT INTO timings VALUES (?,?,?,?,?)", (*KEY, json.dumps(rows), onset))
        for name, forced, model in (("x.jsonl", xlsr, XLSR_MODEL), ("m.jsonl", mms, MMS_MODEL)):
            (tmp / name).write_text(json.dumps(audit(row, forced, model)) + "\n")
        with patch.object(f, "EVIDENCE", tmp / "evidence.json"):
            f.main(["review", "--xlsr", str(tmp / "x.jsonl"), "--mms", str(tmp / "m.jsonl"),
                    "--db", str(tmp / "live.db"), "--baseline-db", str(tmp / "base.db")])
            records = json.loads((tmp / "evidence.json").read_text())["dispositions"]
    return records[0] if records else None


def test_the_last_word_timed_after_the_voice_moves_onto_it():
    record = review()
    assert record["disposition"] == "accept"
    assert record["baselineWindow"] == [[3, 1430, 3780], [4, 3780, 4135]]
    assert record["candidateWindow"] == [[3, 1430, 2390], [4, 2390, 4135]]
    assert record["starts"] == [2390]


def test_the_correction_hands_the_gap_to_the_word_before():
    assert retime_late_tail(ROW, [[4, 3780, 4135]], [2390], True) == [
        [1, 110, 660], [2, 660, 1430], [3, 1430, 2390], [4, 2390, 4135]]


def test_a_row_on_the_voice_is_never_a_candidate():
    on_voice = [[1, 110, 742], [2, 742, 1745], [3, 1745, 2387], [4, 2387, 3640]]
    assert review(row=on_voice) is None


def test_a_last_word_still_heard_where_it_is_timed_is_left_alone():
    # Late against the model's start, but the voice is still going at its timing.
    heard = XLSR[:3] + [(2387, 4100, 0.9)]
    assert review(xlsr=heard) is None


def test_an_unsure_model_cannot_trigger():
    unsure = XLSR[:3] + [(2387, 3631, 0.3)]
    assert review(xlsr=unsure) is None


def test_the_second_model_must_hear_it_too():
    assert review(mms=MMS[:3] + [(3700, 4100, 0.6)])["disposition"] == "models_disagree"


def test_a_row_with_a_repeat_is_left_for_the_rewind_audits():
    repeat = [[1, 110, 660], [2, 660, 1430], [2, 1430, 1800], [4, 3780, 4135]]
    assert review(row=repeat)["disposition"] == "repeat_row_unresolved"


def test_a_row_off_before_its_tail_is_left_for_a_whole_row_review():
    early = [(1110, 1742, 0.9), (1742, 1965, 0.9), (1985, 2167, 1.0), (2387, 3631, 0.65)]
    assert review(xlsr=early, mms=early)["disposition"] == "row_off_beyond_tail"


def test_a_row_changed_since_the_reviewed_baseline_needs_its_own_review():
    changed = [[1, 110, 660], [2, 660, 1500], [3, 1500, 3780], [4, 3780, 4135]]
    assert review(baseline=changed)["disposition"] == "prior_change_unresolved"


def test_a_one_word_verse_is_an_onset_question():
    one = [[1, 1104, 5174]]
    record = review(row=one, xlsr=[(300, 900, 0.9)], mms=[(300, 900, 0.9)])
    assert record["disposition"] == "single_word_onset_unresolved"


def test_a_row_the_finalizer_shifts_by_its_onset_is_left_alone():
    assert review(onset=110)["disposition"] == "onset_shifted_unresolved"


def test_the_last_end_is_not_pinned_the_finalizer_clips_it_later():
    longer = ROW[:3] + [[4, 3780, 5200]]
    assert retime_late_tail(longer, [[4, 3780, 4135]], [2390], True)[-1] == [4, 2390, 5200]


def test_source_drift_fails_the_build():
    for tail, starts in (([[4, 3790, 4135]], [2390]), ([[4, 3780, 4135]], [3900]), ([[4, 3780, 4135]], [1000])):
        try:
            retime_late_tail(ROW, tail, starts, True)
        except ValueError:
            continue
        raise AssertionError(f"{tail} {starts} should fail")
    try:
        retime_late_tail(ROW, [[4, 3780, 4135]], [2390])
    except ValueError:
        pass
    else:
        raise AssertionError("an unverified correction must fail")


def main():
    tests = [v for k, v in sorted(globals().items()) if k.startswith("test_")]
    for test in tests:
        test()
    print(f"all {len(tests)} late-tail tests pass")


if __name__ == "__main__":
    main()
