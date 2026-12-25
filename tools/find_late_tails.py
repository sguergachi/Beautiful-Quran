#!/usr/bin/env python3
"""Find verses whose closing words are timed after the reciter has said them.

Quran.com's word timings sometimes drift late toward the end of a verse, so the
last word is timed only in the reverb after the voice has stopped. The ink then
sits on the word before while the reciter says the last one, and lights it once
he is silent. Hani 109:6 دِينِ is said 2390-3630 ms and timed 3780-4135; Hani
13:33 and 31:27 drift for their last three words; Hani 1:1 is late from its
second word on. No row shape reveals it, so the audio decides.

The input is a fixed-sequence audit (tools/audit_forced_alignment.py) of every
delivered row: Arabic XLSR over the complete set, then MMS/uroman over the rows
XLSR flags. A row is a candidate when its last occurrence starts more than
``TRIGGER_LATE_MS`` after the model's forced start, no earlier than
``VOICE_END_TOLERANCE_MS`` before the model hears the word end (so it is timed
after the voice), and the model is confident there (``MIN_LABEL_PROBABILITY``).
The late tail is the closing run of occurrences each starting more than
``EXTEND_LATE_MS`` after its forced start, the shorter of the two models'.
Both models must agree on every moved start within ``AGREE_MS``, and both must
improve the row's mean absolute start residual: the Pareto non-regression
timing_verdicts asks of a boundary change. After the move the row must agree
with both within ``CANDIDATE_MAX_RESIDUAL_MS`` on average: a row that is off
elsewhere too has more than a late tail and is left for a whole-row review. A tail that repeats a position is left alone (a genuine re-say needs the
rewind audits, not a boundary move).

The candidate moves each tail start to the two models' mean, rounded to 10 ms,
through the exact typed correction that ships, ``retime_late_tail``; the word
before the tail and every other boundary keep their timing, the last keeps its
end. Rows already correct are the negative controls: their residuals are small
and they never trigger.

    # 1. XLSR over every delivered row (hours on a GPU):
    HF_HUB_OFFLINE=1 ~/qasr/venv/bin/python tools/audit_forced_alignment.py \\
        --all-reciters --db /private/live.db --output /private/xlsr.jsonl --resume
    # 2. the rows XLSR flags, as their own database for the second witness:
    python3 tools/find_late_tails.py candidates --xlsr /private/xlsr.jsonl \\
        --db /private/live.db --out-db /private/candidates.db
    HF_HUB_OFFLINE=1 ~/qasr/venv/bin/python tools/audit_forced_alignment.py --all-reciters \\
        --db /private/candidates.db --model MahmoudAshraf/mms-300m-1130-forced-aligner --romanize \\
        --output /private/mms.jsonl
    # 3. review, and with --write replace this generator's corrections and verdicts:
    python3 tools/find_late_tails.py review --xlsr /private/xlsr.jsonl --mms /private/mms.jsonl \\
        --db /private/live.db --baseline-db /private/reviewed-baseline.db --write
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
from pathlib import Path
import shutil
import sqlite3
import sys

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))

import build_db as build  # noqa: E402
from timing_delta import make_payload, payload_hash  # noqa: E402

GENERATOR = "tools/find_late_tails.py"
ARTIFACT = "tools/timing_evidence/late-tail-review.json"
EVIDENCE = TOOLS.parent / ARTIFACT
LEDGER = TOOLS / "timing_verdicts" / "qf-source-transition.json"
CORRECTIONS = TOOLS / "timing_corrections" / "generated-late-tails.json"

TRIGGER_LATE_MS = 500
EXTEND_LATE_MS = 250
VOICE_END_TOLERANCE_MS = 250
MIN_LABEL_PROBABILITY = 0.5
AGREE_MS = 250
CANDIDATE_MAX_RESIDUAL_MS = 250
ROUND_MS = 10
MODEL_NAMES = {
    "jonatasgrosman/wav2vec2-large-xlsr-53-arabic": "arabic-xlsr-ctc",
    "MahmoudAshraf/mms-300m-1130-forced-aligner": "mms-uroman-ctc",
}


def sha256(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def load_audit(path: Path) -> dict[tuple[int, int, int], dict]:
    out = {}
    for line in path.read_text().splitlines():
        record = json.loads(line)
        if record.get("words"):
            out[(record["reciterId"], record["surahId"], record["ayah"])] = record
    return out


def late_tail(record: dict) -> int:
    """How many closing occurrences one model hears before their timing; 0 when none."""
    words = record["words"]
    last = words[-1]
    if not (last["storedStartMs"] - last["forcedStartMs"] > TRIGGER_LATE_MS and
            last["storedStartMs"] >= last["forcedEndMs"] - VOICE_END_TOLERANCE_MS and
            last["meanLabelProbability"] >= MIN_LABEL_PROBABILITY):
        return 0
    n = 1
    while n < len(words) - 1 and words[-n - 1]["storedStartMs"] - words[-n - 1]["forcedStartMs"] > EXTEND_LATE_MS:
        n += 1
    return n


def residual(record: dict, starts: list[int]) -> float:
    return sum(abs(w["forcedStartMs"] - s) for w, s in zip(record["words"], starts)) / len(starts)


def candidates(args) -> None:
    xlsr = load_audit(args.xlsr)
    keys = sorted(k for k, r in xlsr.items() if late_tail(r))
    shutil.copy(args.db, args.out_db)
    with sqlite3.connect(args.out_db) as db:
        db.execute("CREATE TEMP TABLE keep (reciter_id INT, surah_id INT, ayah_number INT)")
        db.executemany("INSERT INTO keep VALUES (?,?,?)", keys)
        db.execute("DELETE FROM timings WHERE (reciter_id, surah_id, ayah_number) NOT IN "
                   "(SELECT reciter_id, surah_id, ayah_number FROM keep)")
    print(f"{len(keys)} XLSR candidates of {len(xlsr)} audited rows -> {args.out_db}")


def review(args) -> None:
    xlsr, mms = load_audit(args.xlsr), load_audit(args.mms)
    slug = {rid: s for rid, s, _, _ in build.RECITERS}
    with sqlite3.connect(args.db) as db:
        live = {(r, s, a): (json.loads(segs), onset) for r, s, a, segs, onset in
                db.execute("SELECT reciter_id, surah_id, ayah_number, segments, audio_onset_ms FROM timings")}
    with sqlite3.connect(args.baseline_db) as db:
        base = {(r, s, a): (json.loads(segs), onset) for r, s, a, segs, onset in
                db.execute("SELECT reciter_id, surah_id, ayah_number, segments, audio_onset_ms FROM timings")}
    audited = collections.Counter(k[0] for k in xlsr)
    edits, verdicts, dispositions = [], {}, []
    for key in sorted(k for k, r in xlsr.items() if late_tail(r)):
        x, m = xlsr[key], mms.get(key)
        segs, onset = live[key]
        record = {"key": list(key), "xlsrTail": late_tail(x)}
        dispositions.append(record)
        if onset:
            # The timing finalizer applies a verse's audio onset after the typed
            # corrections run (Hani 1:1: quran-align's row moved 945 ms late), so
            # the delivered tail is not the row the correction would see.
            record["disposition"] = "onset_shifted_unresolved"
            continue
        if len(segs) < 2:
            # A one-word verse (يسٓ, عٓسٓقٓ) has no word before it to give the gap to:
            # a late start there is the verse's onset, not a late tail.
            record["disposition"] = "single_word_onset_unresolved"
            continue
        if m is None or m["audioSha256"] != x["audioSha256"] or len(m["words"]) != len(segs):
            record["disposition"] = "unwitnessed"
            continue
        n = min(late_tail(x), late_tail(m))
        record["mmsTail"] = late_tail(m)
        tail = segs[-n:]
        if not late_tail(m) or any(abs(a["forcedStartMs"] - b["forcedStartMs"]) > AGREE_MS
                                   for a, b in zip(x["words"][-n:], m["words"][-n:])):
            record["disposition"] = "models_disagree"
            continue
        if len({seg[0] for seg in segs}) != len(segs):
            record["disposition"] = "repeat_row_unresolved"
            continue
        starts = [round((a["forcedStartMs"] + b["forcedStartMs"]) / 2 / ROUND_MS) * ROUND_MS
                  for a, b in zip(x["words"][-n:], m["words"][-n:])]
        try:
            candidate = build.retime_late_tail(segs, tail, starts, True)
        except ValueError as error:
            record["disposition"] = f"invalid:{error}"
            continue
        models = []
        for audit in (x, m):
            before = residual(audit, [s[1] for s in segs])
            after = residual(audit, [s[1] for s in candidate])
            models.append({
                "name": MODEL_NAMES[audit["model"]], "model": audit["model"],
                "metric": "meanAbsStartResidualMs",
                "baselineResidualMs": before, "candidateResidualMs": after,
                "baselineScore": -before, "candidateScore": -after,
                "movedWords": [{"position": w["position"], "storedStartMs": w["storedStartMs"],
                                "forcedStartMs": w["forcedStartMs"], "candidateStartMs": s,
                                "meanLabelProbability": w["meanLabelProbability"]}
                               for w, s in zip(audit["words"][-n:], starts)]})
        record["residualMs"] = {mod["name"]: [round(mod["baselineResidualMs"]), round(mod["candidateResidualMs"])]
                                for mod in models}
        if any(mod["candidateResidualMs"] >= mod["baselineResidualMs"] for mod in models):
            record["disposition"] = "no_improvement"
            continue
        if any(mod["candidateResidualMs"] > CANDIDATE_MAX_RESIDUAL_MS for mod in models):
            # The tail was not the row's only fault: leave it for a whole-row review.
            record["disposition"] = "row_off_beyond_tail"
            continue
        duration = x["audioDurationMs"]
        if not all(0 <= seg[1] < seg[2] <= duration + 50 for seg in candidate):
            record["disposition"] = "outside_audio"
            continue
        if base.get(key) != (segs, onset):
            # The evidence scores the delivered row; a row already changed since
            # the reviewed baseline needs its verdict re-reviewed as one change.
            record["disposition"] = "prior_change_unresolved"
            continue
        record["disposition"] = "accept"
        record["starts"] = starts
        record["baselineWindow"] = segs[-n - 1:]
        record["candidateWindow"] = candidate[-n - 1:]
        name = f"{slug[key[0]]}:{key[1]}:{key[2]}"
        verdicts[name] = {
            "verdict": "accept", "kinds": ["timestamp"],
            "baselinePayloadHash": payload_hash(make_payload(segs, onset)),
            "candidatePayloadHash": payload_hash(make_payload(candidate, onset)),
            "reason": "Both models hear the closing words well before their timing; the last word was timed after the voice.",
            "evidence": {
                "kind": "dual_model_boundary", "audioSha256": x["audioSha256"],
                "artifact": ARTIFACT,
                "summary": f"The closing {n} word(s) move onto the voice; every other boundary and the last end stay.",
                "waveformVeto": False,
                "waveform": {
                    "method": "decoded audio bounds, identical occurrence sequence, unchanged last end",
                    "decodedDurationMs": duration, "boundsWithinTolerance": True,
                    "durationToleranceMs": 50, "voicedEndToleranceMs": 250, "voicedTailCutRisks": []},
                "models": models}}
        edits.append({
            "reciterId": key[0], "reciterSlug": slug[key[0]], "surahId": key[1], "ayah": key[2],
            "op": "retime_late_tail", "phase": "after_repairs",
            "sourceTail": tail, "starts": starts, "requiresAudioVerdict": True,
            "generator": GENERATOR,
            "evidence": ["Arabic XLSR", "MMS/uroman", "exact recording decoded bounds; no manual listening"],
            "refs": [ARTIFACT]})
    summary = collections.Counter(d["disposition"].split(":")[0] for d in dispositions)
    by_reciter = collections.defaultdict(collections.Counter)
    for d in dispositions:
        by_reciter[slug[d["key"][0]]][d["disposition"].split(":")[0]] += 1
    result = {
        "schema": 1, "generator": GENERATOR,
        "liveDbSha256": sha256(args.db), "baselineDbSha256": sha256(args.baseline_db),
        "predicate": ("last occurrence starts >TRIGGER_LATE_MS after its forced start, no earlier than "
                      "VOICE_END_TOLERANCE_MS before its forced end, label probability >= MIN_LABEL_PROBABILITY; "
                      "tail extends while each start is >EXTEND_LATE_MS late"),
        "criteria": {"triggerLateMs": TRIGGER_LATE_MS, "extendLateMs": EXTEND_LATE_MS,
                     "voiceEndToleranceMs": VOICE_END_TOLERANCE_MS,
                     "minLabelProbability": MIN_LABEL_PROBABILITY, "modelsAgreeMs": AGREE_MS,
                     "roundMs": ROUND_MS, "bothModelsImproveMeanAbsStartResidual": True,
                     "candidateMaxMeanAbsStartResidualMs": CANDIDATE_MAX_RESIDUAL_MS},
        "coverage": {slug[k]: v for k, v in sorted(audited.items())},
        "summary": dict(summary),
        "byReciter": {k: dict(v) for k, v in sorted(by_reciter.items())},
        "dispositions": dispositions,
    }
    EVIDENCE.write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n")
    print(dict(summary))
    if args.write:
        from find_flattened_resays import _dump_corrections
        CORRECTIONS.write_text(_dump_corrections({"schema": 1, "generator": GENERATOR, "edits": edits}))
        ledger = json.loads(LEDGER.read_text())
        for k in [k for k, v in ledger["verdicts"].items()
                  if v.get("evidence", {}).get("artifact") == ARTIFACT]:
            del ledger["verdicts"][k]
        ledger["verdicts"].update(verdicts)
        ledger["summary"] = dict(sorted(collections.Counter(
            f"{'accepted' if v['verdict'] == 'accept' else 'held'}_{v['kinds'][0]}"
            for v in ledger["verdicts"].values()).items()))
        LEDGER.write_text(json.dumps(ledger, ensure_ascii=False, indent=2) + "\n")


def main(argv=None) -> int:
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    c = sub.add_parser("candidates")
    c.add_argument("--xlsr", type=Path, required=True)
    c.add_argument("--db", type=Path, required=True)
    c.add_argument("--out-db", type=Path, required=True)
    r = sub.add_parser("review")
    r.add_argument("--xlsr", type=Path, required=True)
    r.add_argument("--mms", type=Path, required=True)
    r.add_argument("--db", type=Path, required=True)
    r.add_argument("--baseline-db", type=Path, required=True)
    r.add_argument("--write", action="store_true")
    args = parser.parse_args(argv)
    (candidates if args.command == "candidates" else review)(args)
    return 0


if __name__ == "__main__":
    sys.exit(main())
