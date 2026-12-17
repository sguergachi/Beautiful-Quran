"""Unspoken runs before a rewind (#976): detector, typed drop and two-copy proof."""

import copy
import json
from pathlib import Path
import unittest

from audit_rewind_runs import best_choice, decide, hypotheses, rewind_runs
from build_db import discard_unspoken_rewind_onset
import rewind_run_evidence as rre

CASE = json.loads((Path(__file__).parent / "timing_patch_cases" /
                   "audio-vetted-rewind-run-minshawi-5-2.json").read_text())
# Minshawi 5:2 as delivered: a genuine 13–14 re-say, then the false 49–50 run.
ROW = [[12, 13700, 14410], [13, 14410, 15270], [14, 15270, 17770], [13, 17790, 20290],
       [14, 20290, 22850], [15, 22850, 25977], *CASE["input_segments"]]


def word(position, start, end, probabilities, first_frame, forced=None):
    frames = [[first_frame + i, 7, p] for i, p in enumerate(probabilities)]
    return {"position": position, "storedStartMs": start, "storedEndMs": end,
            "forcedStartMs": start + 100 if forced is None else forced,
            "meanLabelProbability": sum(probabilities) / len(probabilities), "labelFrames": frames}


def forced(segs, onsets=None):
    """Candidate words voiced 100 ms after their stored start unless given."""
    onsets = onsets or {}
    return [word(p, s, e, [0.9], 10 * i, onsets.get(i)) for i, (p, s, e) in enumerate(segs)]


class UnspokenRunDropTest(unittest.TestCase):
    def test_drops_the_whole_run_into_the_preceding_word(self):
        self.assertEqual(discard_unspoken_rewind_onset(
            CASE["input_segments"], CASE["source_window"], True), CASE["expected_segments"])

    def test_every_dropped_label_must_be_recited_after_the_rewind(self):
        segs = [[1, 0, 100], [2, 100, 200], [3, 200, 300], [2, 300, 400], [4, 400, 500]]
        with self.assertRaisesRegex(ValueError, "recited later"):
            discard_unspoken_rewind_onset(segs, segs[0:4], True)

    def test_run_must_be_consecutive_new_words_before_a_rewind(self):
        for segs, window in (
                ([[1, 0, 100], [3, 100, 200], [4, 200, 300], [3, 300, 400], [4, 400, 500]], slice(0, 4)),
                ([[1, 0, 100], [2, 100, 200], [3, 200, 300], [4, 300, 400], [2, 400, 500], [3, 500, 600],
                  [4, 600, 700]], slice(0, 4))):
            with self.subTest(segs=segs), self.assertRaises(ValueError):
                discard_unspoken_rewind_onset(segs, segs[window], True)

    def test_window_must_match_exactly_once(self):
        changed = copy.deepcopy(CASE["source_window"])
        changed[1][1] += 1
        with self.assertRaises(ValueError):
            discard_unspoken_rewind_onset(CASE["input_segments"], changed, True)
        with self.assertRaisesRegex(ValueError, "audio verdict"):
            discard_unspoken_rewind_onset(CASE["input_segments"], CASE["source_window"])


class DetectorTest(unittest.TestCase):
    def test_finds_the_genuine_and_the_false_run_alike(self):
        runs = [[ROW[i][0] for i in range(start, rewind)] for rewind, start in rewind_runs(ROW)]
        self.assertEqual(runs, [[13, 14], [49, 50]])

    def test_same_word_pairs_belong_to_the_held_word_audit(self):
        self.assertEqual(rewind_runs([[13, 0, 100], [14, 100, 200], [14, 200, 300], [15, 300, 400]]), [])
        self.assertEqual(rewind_runs([[1, 0, 100], [2, 100, 200], [3, 200, 300], [3, 300, 350],
                                      [2, 350, 400], [3, 400, 500]]), [])
        self.assertEqual(rewind_runs([[1, 0, 100], [2, 100, 200], [3, 200, 300],
                                      [2, 300, 400], [3, 400, 500]]), [(3, 1)])

    def test_hypotheses_drop_each_suffix_of_a_run(self):
        row = {"segments": ROW, "rewinds": [{"index": i, "runStart": s} for i, s in rewind_runs(ROW)]}
        self.assertEqual(sorted(hypotheses(row)), ["11:1", "11:2", "3:1", "3:2"])
        self.assertEqual(rre.apply_windows(ROW, hypotheses(row)["11:2"]),
                         ROW[:6] + CASE["expected_segments"])

    def scored(self, gains, weaker=0.1, onsets=None):
        """A synthetic score row: per-model gain for every hypothesis."""
        row = {"segments": ROW, "rewinds": [{"index": i, "runStart": s} for i, s in rewind_runs(ROW)],
               "qfRuntime": True}
        words = [word(p, s, e, [0.9], 10 * i) for i, (p, s, e) in enumerate(ROW)]
        for i in (9, 10):  # the false run's first copies, starved returning copies
            words[i] = word(*ROW[i], [0.9], 10 * i)
            words[i + 2] = word(*ROW[i + 2], [weaker], 10 * (i + 2))
        result = {"models": {}}
        for tag in ("xlsr", "mms"):
            result["models"][tag] = {"baselineScore": -0.4, "baselineWords": words, "hypotheses": {
                name: {"score": -0.4 + gains[tag].get(name, -0.01),
                       "words": forced(rre.apply_windows(ROW, windows), onsets)}
                for name, windows in hypotheses(row).items()}}
        return row, result

    def test_accepts_only_when_both_models_pick_the_same_drop(self):
        row, result = self.scored({"xlsr": {"11:2": 0.017}, "mms": {"11:2": 0.009}})
        decisions, accepted = decide(row, result)
        self.assertEqual(accepted, ["11:2"])
        self.assertEqual([d["disposition"] for d in decisions], ["retain", "accept"])
        row, result = self.scored({"xlsr": {"11:2": 0.017}, "mms": {"11:1": 0.009}})
        self.assertEqual(decide(row, result)[1], [])
        row, result = self.scored({"xlsr": {"11:2": 0.017}, "mms": {"11:2": 0.0005}})
        self.assertIsNone(best_choice(result, row["rewinds"][1]))

    def test_a_word_voiced_inside_the_drop_keeps_the_row(self):
        # Minshawi 2:14: the models prefer one copy but still voice it early,
        # inside the interval the drop would hand to the preceding word.
        row, result = self.scored({"xlsr": {"11:2": 0.017}, "mms": {"11:2": 0.009}}, onsets={9: 73500})
        decisions, accepted = decide(row, result)
        self.assertEqual(accepted, [])
        self.assertEqual(decisions[1]["reason"], "a retained word is voiced inside the dropped interval")

    def test_two_heard_copies_keep_the_repeat(self):
        row, result = self.scored({"xlsr": {"11:2": 0.017}, "mms": {"11:2": 0.009}}, weaker=0.8)
        decisions, accepted = decide(row, result)
        self.assertEqual(accepted, [])
        self.assertEqual(decisions[1]["reason"], "both copies of a dropped label are heard")


class TwoCopyProofTest(unittest.TestCase):
    def setUp(self):
        before = CASE["input_segments"]
        self.before, self.after = before, CASE["expected_segments"]
        words = [word(p, s, e, [0.9], 10 * i) for i, (p, s, e) in enumerate(before)]
        words[5] = word(*before[5], [0.0, 0.03], 50)
        words[6] = word(*before[6], [0.0, 0.47], 60)
        self.words = words
        self.candidate = forced(self.after, {3: 75496})
        self.model = {"removedOccurrenceMaxLabelProbability": 0.9,
                      "rewindRun": {"transcriptPolicy": "canonical", "groups": rre.build_proof(
                          before, [CASE["source_window"]], words, self.candidate)}}

    def test_starved_returning_copy_proves_one_utterance(self):
        self.assertIsNone(rre.rewind_run_problem(self.before, self.after, self.model))

    def test_two_heard_copies_fail(self):
        words = copy.deepcopy(self.words)
        words[6] = word(*self.before[6], [0.6, 0.7], 60)
        self.model["rewindRun"]["groups"] = rre.build_proof(
            self.before, [CASE["source_window"]], words, self.candidate)
        self.assertEqual(rre.rewind_run_problem(self.before, self.after, self.model),
                         "both copies of a dropped label are heard")

    def test_tampered_or_stale_proofs_fail(self):
        for mutate in (
                lambda m: m["rewindRun"]["groups"][0].update(weakerCopyMaxLabelProbability=0.0),
                lambda m: m["rewindRun"]["groups"][0]["copies"][0][1]["labelFrames"][0].__setitem__(2, 0.2),
                lambda m: m["rewindRun"]["groups"][0]["copies"][0][0].update(storedStartMs=1),
                lambda m: m.update(removedOccurrenceMaxLabelProbability=0.5),
                lambda m: m["rewindRun"]["groups"][0]["candidateWords"][1].update(forcedStartMs=73500),
                lambda m: m["rewindRun"]["groups"][0]["candidateWords"][1].update(forcedStartMs=None),
                lambda m: m["rewindRun"]["groups"][0].update(droppedIntervalMs=[73440, 73500]),
                lambda m: m["rewindRun"].update(transcriptPolicy="connected_noon_v1"),
                lambda m: m.pop("rewindRun")):
            model = copy.deepcopy(self.model)
            mutate(model)
            with self.subTest(mutate=mutate):
                self.assertIsNotNone(rre.rewind_run_problem(self.before, self.after, model))

    def test_authenticated_gate_accepts_the_proof_only(self):
        import build_db as build
        models = [{**copy.deepcopy(self.model), "name": name, "metric": "viterbiLogProbabilityPerFrame",
                   "baselineScore": -0.4, "candidateScore": -0.38}
                  for name in ("arabic-xlsr-ctc", "mms-uroman-ctc")]
        change = {"old": {"segments": self.before}, "new": {"segments": self.after}, "kinds": ["topology"],
                  "verdict": {"evidence": {"models": models, "waveform": {
                      "decodedDurationMs": 80210, "durationToleranceMs": 50, "boundsWithinTolerance": True,
                      "voicedEndToleranceMs": 250, "voicedTailCutRisks": []}}}}
        self.assertIsNone(build.authenticated_evidence_problem(change))
        models[1].pop("rewindRun")
        self.assertIn("removed occurrence", build.authenticated_evidence_problem(change))

    def test_candidate_must_be_exactly_the_drop(self):
        moved = copy.deepcopy(self.after)
        moved[3][1] += 10
        self.assertEqual(rre.rewind_run_problem(self.before, moved, self.model),
                         "not exactly the reviewed rewind-run drops")


if __name__ == "__main__":
    unittest.main()
