#!/usr/bin/env python3
"""Find labels placed just before a rewind that the reciter never says.

A repeat is encoded as a backtrack: ``…12,13,14,13,14,15…``. qdc can also
run its labels ahead inside a held word and only then go back. Minshawi 5:2
(#976) is ``47,48,49,50,49,50,51``: the first إِنَّ ٱللَّهَ sits inside the held
ٱللَّهَ of وَٱتَّقُواْ ٱللَّهَ (120, 308 and 592 ms), and the reader washes a
repeat the reciter never makes. The shape is the same as a genuine re-say, so
no topology rule can decide it; the audio does.

For every rewind, the labels immediately before it that are consecutive new
words recited again after the rewind form its *run*. Each hypothesis drops the
last k labels of the run (k = 1..len) through the exact typed correction that
ships, ``discard_unspoken_rewind_onset``: the preceding word keeps the interval
and every other boundary stays. Both sequences are forced through Arabic XLSR
and MMS/uroman on the exact EveryAyah file, against the same neural emissions.

A rewind is accepted only when both models pick the same k and both prefer it
to the delivered row by more than ``ACCEPT_MARGIN`` per frame. The two
transcripts differ by one copy of the dropped words, so CTC label ordinals
cannot say which copy was heard (rewind_run_evidence.py): instead each dropped
label's weaker copy must stay below ``MAX_WEAKER_COPY`` on both models, and no
kept word may be voiced inside the interval the preceding word takes over.
Rows with several accepted rewinds must pass as one joint sequence. Genuine
repeats are the controls: their first pass is spoken, so dropping it costs
both models, and both copies stay confident.

Every input and output stays private (outside the checkout) except the bounded
public evidence file and the generated corrections/verdicts:

    python3 tools/audit_rewind_runs.py inventory --db /private/live.db --out /private/inv.json
    HF_HUB_OFFLINE=1 ~/qasr/venv/bin/python tools/audit_rewind_runs.py score \\
        --inventory /private/inv.json --db /private/live.db --reciter-id 4 \\
        --out /private/scores-4.jsonl
    python3 tools/audit_rewind_runs.py review --inventory /private/inv.json \\
        --scores /private/scores-4.jsonl --baseline-db /private/reviewed-baseline.db \\
        --out /private/review.json --write
"""
from __future__ import annotations

import argparse
import collections
import hashlib
import json
from pathlib import Path
import sqlite3
import sys

TOOLS = Path(__file__).resolve().parent
sys.path.insert(0, str(TOOLS))

import build_db as build  # noqa: E402
import rewind_run_evidence as rre  # noqa: E402
from timing_delta import make_payload, payload_hash  # noqa: E402

GENERATOR = "tools/audit_rewind_runs.py"
EVIDENCE = TOOLS / "timing_evidence" / "rewind-run-review.json"
LEDGER = TOOLS / "timing_verdicts" / "qf-source-transition.json"
CORRECTIONS_DIR = TOOLS / "timing_corrections"
ACCEPT_MARGIN = 0.001
REMOVED_MAX = 0.5
MODELS = (("xlsr", "arabic-xlsr-ctc"), ("mms", "mms-uroman-ctc"))


def rewind_runs(segs):
    """Return ``[(rewind_index, run_start_index)]`` for every rewind with a run.

    The run is the maximal stretch of labels right before the rewind where each
    is the next canonical word, a new high-water mark, and recited again from
    the rewind on. Its preceding word stays (it owns the dropped interval).
    A same-word pair (``14,14``) is not a rewind: the held-word audit
    (docs/WORD_SPLIT_AUDIT.md) owns it.
    """
    out = []
    for i in range(1, len(segs)):
        if segs[i][0] >= segs[i - 1][0]:
            continue
        later = {seg[0] for seg in segs[i:]}
        j = i - 1
        while (j >= 1 and segs[j][0] == segs[j - 1][0] + 1
               and segs[j][0] > max(seg[0] for seg in segs[:j]) and segs[j][0] in later):
            j -= 1
        if j + 1 <= i - 1:
            out.append((i, j + 1))
    return out


def window(segs, rewind, k):
    """The exact source window that drops the last k labels before ``rewind``."""
    return [list(seg) for seg in segs[rewind - k - 1:rewind + 1]]


def drop(segs, windows):
    """Apply each window through the shipped typed correction, last first."""
    return rre.apply_windows(segs, windows)


def owners(key, slug):
    """Existing corrections, holds and ledger entries that already touch a row."""
    found = []
    for path in sorted(CORRECTIONS_DIR.glob("*.json")):
        for edit in json.loads(path.read_text()).get("edits") or []:
            if (int(edit["reciterId"]), int(edit["surahId"]), int(edit["ayah"])) == key:
                found.append(f"correction:{path.name}:{edit['op']}"
                             + (":generated" if edit.get("generator") == GENERATOR else ""))
    holds = json.loads(build.AUDIT_HOLDS_FILE.read_text()).get("rows") or []
    if any((int(r["reciterId"]), int(r["surahId"]), int(r["ayah"])) == key for r in holds):
        found.append("audit-hold")
    verdict = json.loads(LEDGER.read_text())["verdicts"].get(f"{slug}:{key[1]}:{key[2]}")
    if verdict:
        found.append(f"qf-verdict:{verdict['verdict']}")
    return found


def sha256(path):
    return hashlib.sha256(Path(path).read_bytes()).hexdigest()


def inventory(args):
    db = sqlite3.connect(args.db)
    slugs = dict(db.execute("SELECT id, slug FROM reciters"))
    rows, by_reciter = [], collections.defaultdict(lambda: collections.Counter())
    for rid, s, a, raw, onset in db.execute(
            "SELECT reciter_id, surah_id, ayah_number, segments, audio_onset_ms FROM timings "
            "ORDER BY reciter_id, surah_id, ayah_number"):
        segs = json.loads(raw)
        by_reciter[rid]["rows"] += 1
        runs = rewind_runs(segs)
        if not runs:
            continue
        by_reciter[rid]["rowsWithRuns"] += 1
        by_reciter[rid]["rewinds"] += len(runs)
        by_reciter[rid]["hypotheses"] += sum(i - start for i, start in runs)
        rows.append({"key": [rid, s, a], "slug": slugs[rid], "segments": segs, "audioOnsetMs": onset,
                     "qfRuntime": rid in build.QDC_REPEAT_RECITERS,
                     "owners": owners((rid, s, a), slugs[rid]),
                     "rewinds": [{"index": i, "runStart": start} for i, start in runs]})
    result = {"schema": 1, "dbSha256": sha256(args.db),
              "predicate": "rewind_runs: labels before a rewind that are consecutive new words recited again",
              "coverage": {str(rid): dict(c) for rid, c in sorted(by_reciter.items())},
              "rows": rows}
    args.out.write_text(json.dumps(result, ensure_ascii=False) + "\n")
    print({rid: dict(c) for rid, c in sorted(by_reciter.items())})


def hypotheses(row):
    """``{"i:k": windows}`` for every single drop on this row."""
    segs = row["segments"]
    return {f"{r['index']}:{k}": [window(segs, r["index"], k)]
            for r in row["rewinds"] for k in range(1, r["index"] - r["runStart"] + 1)}


WORD_FIELDS = ("occurrence", "position", "storedStartMs", "storedEndMs", "forcedStartMs",
               "forcedEndMs", "startResidualMs", "meanLabelProbability", "labelFrames")


def _words(evidence):
    """Forced words with raw emitting frames, for the frame proof."""
    return [{k: w[k] for k in WORD_FIELDS} for w in evidence["words"]]


def score(args):
    import audit_forced_alignment as af
    import torch
    import uroman

    torch.set_num_threads(args.threads)
    source = json.loads(args.inventory.read_text())
    if source["dbSha256"] != sha256(args.db):
        raise SystemExit("stale delivered corpus")
    todo = [row for row in source["rows"]
            if not args.reciter_id or row["key"][0] in args.reciter_id]
    if args.shard:
        part, total = args.shard
        todo = todo[part - 1::total]
    done = {}
    if args.out.exists():
        for line in args.out.read_text().splitlines():
            value = json.loads(line)
            if "error" not in value:
                done[tuple(value["key"])] = value
    models = {}
    for tag, name in (("xlsr", af.MODEL_NAME), ("mms", af.MMS_MODEL_NAME)):
        processor, net, device = af.load_model(name, args.device)
        models[tag] = (name, processor, net, device, net.config._commit_hash)
    romanizer = uroman.Uroman()
    words = sqlite3.connect(args.db)
    memory = sqlite3.connect(":memory:")
    memory.execute("CREATE TABLE timings (reciter_id, surah_id, ayah_number, segments)")
    memory.execute("CREATE TABLE words (surah_id, ayah_number, position, arabic)")
    with args.out.open("a") as out:
        for n, row in enumerate(todo, 1):
            key = tuple(row["key"])
            previous = done.get(key)
            if previous is not None:
                if (previous["segments"] != row["segments"] or
                        any(previous["models"][tag]["modelRevision"] != models[tag][4] for tag in models)):
                    raise SystemExit(f"stale acoustic evidence for {key}")
                continue
            memory.execute("DELETE FROM words")
            memory.executemany("INSERT INTO words VALUES (?,?,?,?)", words.execute(
                "SELECT surah_id, ayah_number, position, arabic FROM words "
                "WHERE surah_id=? AND ayah_number=?", key[1:]))
            caches = {tag: {} for tag in models}

            def force(tag, segs):
                name, processor, net, device, _ = models[tag]
                memory.execute("DELETE FROM timings")
                memory.execute("INSERT INTO timings VALUES (?,?,?,?)", (*key, json.dumps(segs)))
                return af.force_one(db=memory, processor=processor, model=net, device=device,
                                    qasr_root=af.DEFAULT_QASR, reciter_id=key[0], slug=row["slug"],
                                    surah=key[1], ayah=key[2], min_label_probability=0.15,
                                    max_residual_ms=250, romanize=tag == "mms", model_name=name,
                                    romanizer=romanizer if tag == "mms" else None,
                                    emission_cache=caches[tag], include_alignment=True)

            result = {"key": list(key), "segments": row["segments"], "models": {}}
            try:
                hyps = hypotheses(row)
                for tag in models:
                    base = force(tag, row["segments"])
                    result["audioSha256"] = base["audioSha256"]
                    result["audioDurationMs"] = base["audioDurationMs"]
                    result["models"][tag] = {
                        "model": models[tag][0], "modelRevision": models[tag][4],
                        "baselineScore": base["viterbiLogProbabilityPerFrame"],
                        "baselineWords": _words(base), "hypotheses": {}}
                    for name, windows in hyps.items():
                        evidence = force(tag, drop(row["segments"], windows))
                        result["models"][tag]["hypotheses"][name] = {
                            "score": evidence["viterbiLogProbabilityPerFrame"], "words": _words(evidence)}
                joint = [choice for choice in (best_choice(result, r) for r in row["rewinds"]) if choice]
                if len(joint) >= 2:
                    windows = [hyps[name][0] for name in joint]
                    result["joint"] = {"names": joint}
                    for tag in models:
                        evidence = force(tag, drop(row["segments"], windows))
                        result["models"][tag]["hypotheses"]["joint"] = {
                            "score": evidence["viterbiLogProbabilityPerFrame"], "words": _words(evidence)}
            except Exception as error:  # evidence records, never hides, a gap
                result["error"] = f"{type(error).__name__}: {error}"
            out.write(json.dumps(result, ensure_ascii=False) + "\n")
            out.flush()
            print(f"[{n}/{len(todo)}] {key} {result.get('error', '')}", flush=True)


def best_choice(result, rewind):
    """The single hypothesis both models prefer for one rewind, or None."""
    names = [name for name in result["models"]["xlsr"]["hypotheses"]
             if name.split(":")[0] == str(rewind["index"])]
    if not names:
        return None
    picks = set()
    for tag, _ in MODELS:
        model = result["models"][tag]
        name = max(names, key=lambda n: model["hypotheses"][n]["score"])
        if model["hypotheses"][name]["score"] - model["baselineScore"] <= ACCEPT_MARGIN:
            return None
        picks.add(name)
    return picks.pop() if len(picks) == 1 else None


def removed_confidence(result, name, rewinds_by_index):
    """Max baseline label probability of the dropped labels, per model."""
    index, k = map(int, name.split(":"))
    return {tag: max(result["models"][tag]["baselineWords"][o]["meanLabelProbability"]
                     for o in range(index - k, index))
            for tag, _ in MODELS}


def copy_proofs(row, result, accepted, name=None):
    """Weaker-copy/onset proof per model for the ``accepted`` drops (rewind_run_evidence)."""
    hyps = hypotheses(row)
    windows = [hyps[n][0] for n in accepted]
    name = name or accepted[0]
    return {tag: rre.build_proof(row["segments"], windows, result["models"][tag]["baselineWords"],
                                 result["models"][tag]["hypotheses"][name]["words"])
            for tag, _ in MODELS}


def decide(row, result):
    """Per-rewind dispositions plus the row's accepted candidate (or None)."""
    rewinds = {r["index"]: r for r in row["rewinds"]}
    decisions, accepted = [], []
    for r in row["rewinds"]:
        item = {"rewindIndex": r["index"], "runPositions": [s[0] for s in row["segments"][r["runStart"]:r["index"]]],
                "returnPosition": row["segments"][r["index"]][0]}
        names = [n for n in result["models"]["xlsr"]["hypotheses"] if n.split(":")[0] == str(r["index"])]
        gains = {tag: max(result["models"][tag]["hypotheses"][n]["score"] for n in names)
                 - result["models"][tag]["baselineScore"] for tag, _ in MODELS}
        item["bestGainPerFrame"] = {tag: round(g, 6) for tag, g in gains.items()}
        choice = best_choice(result, r)
        if all(g <= 0 for g in gains.values()):
            item.update(disposition="retain", reason="both models hear the first pass")
        elif choice is None:
            item.update(disposition="uncertain", reason="the models disagree or gain too little")
        else:
            confidence = removed_confidence(result, choice, rewinds)
            item["drop"] = int(choice.split(":")[1])
            item["removedMaxLabelProbability"] = {t: round(c, 6) for t, c in confidence.items()}
            proofs = copy_proofs(row, result, [choice])
            item["weakerCopyMaxLabelProbability"] = {
                tag: round(max(g["weakerCopyMaxLabelProbability"] for g in proof), 6)
                for tag, proof in proofs.items()}
            inside = {tag: [[w["position"], w["forcedStartMs"]] for g in proof for w in rre.voiced_inside(g)]
                      for tag, proof in proofs.items()}
            if any(v >= rre.MAX_WEAKER_COPY for v in item["weakerCopyMaxLabelProbability"].values()):
                item.update(disposition="uncertain", reason="both copies of a dropped label are heard")
            elif any(inside.values()):
                item.update(disposition="uncertain", voicedInsideDrop=inside,
                            reason="a retained word is voiced inside the dropped interval")
            else:
                item.update(disposition="accept", reason="both models prefer dropping the same unspoken run"
                            + ("; the confident dropped label holds the returning copy's speech"
                               if any(c >= REMOVED_MAX for c in confidence.values()) else ""))
                accepted.append(choice)
        decisions.append(item)
    if len(accepted) >= 2:
        joint = result.get("joint", {}).get("names")
        ok = joint == accepted and all(
            result["models"][tag]["hypotheses"]["joint"]["score"] - result["models"][tag]["baselineScore"]
            > ACCEPT_MARGIN for tag, _ in MODELS)
        if ok:
            proofs = copy_proofs(row, result, accepted, "joint")
            ok = not any(rre.voiced_inside(g) for proof in proofs.values() for g in proof)
        if not ok:
            for item in decisions:
                if item["disposition"] == "accept":
                    item.update(disposition="uncertain", reason="joint sequence not proven")
            accepted = []
    return decisions, accepted


def review(args):
    source = json.loads(args.inventory.read_text())
    results = {}
    for path in args.scores:
        for line in path.read_text().splitlines():
            value = json.loads(line)
            results[tuple(value["key"])] = value
    baseline = sqlite3.connect(args.baseline_db)
    dispositions, verdicts, edits = [], {}, collections.defaultdict(list)
    for row in source["rows"]:
        key = tuple(row["key"])
        result = results.get(key)
        if result is None or "error" in result or result["segments"] != row["segments"]:
            reason = ("not scored" if result is None else result.get("error") or "stale score")
            dispositions.append({"key": list(key), "disposition": "unscored", "reason": reason})
            continue
        decisions, accepted = decide(row, result)
        record = {"key": list(key), "owners": row["owners"], "rewinds": decisions}
        if accepted:
            name = accepted[0] if len(accepted) == 1 else "joint"
            hyps = hypotheses(row)
            windows = [hyps[n][0] for n in accepted]
            candidate = drop(row["segments"], windows)
            duration = result["audioDurationMs"]
            bounds = all(0 <= s < e <= duration + 50 for _, s, e in candidate)
            base = baseline.execute(
                "SELECT segments, audio_onset_ms FROM timings WHERE reciter_id=? AND surah_id=? AND ayah_number=?",
                key).fetchone()
            problem = None
            if not row["qfRuntime"]:
                problem = "independent voice: its own pipeline must fix this"
            elif any(not o.endswith(":generated") for o in row["owners"]):
                problem = "row already owned by a correction, hold or verdict"
            elif base is None or json.loads(base[0]) != row["segments"] or base[1] != row["audioOnsetMs"]:
                problem = "delivered row differs from the reviewed baseline"
            elif not bounds:
                problem = "candidate leaves the decoded recording"
            if problem:
                record["disposition"] = "uncertain"
                record["reason"] = problem
            else:
                record["disposition"] = "accept"
                record["candidate"] = candidate
                # A bounded excerpt (preceding word through the returning run)
                # reproduces the drop without committing a whole QF row.
                groups = rre.run_groups(row["segments"], windows)
                first = min(owner for owner, _, _ in groups)
                last = max(max(returning) for _, _, returning in groups)
                record["baselineWindow"] = [list(s) for s in row["segments"][first:last + 1]]
                record["candidateWindow"] = rre.apply_windows(record["baselineWindow"], windows)
                slug = row["slug"]
                models = []
                proofs = copy_proofs(row, result, accepted, name)
                for tag, label in MODELS:
                    model = result["models"][tag]
                    removed = max(removed_confidence(result, n, None)[tag] for n in accepted)
                    models.append({
                        **({"rewindRun": {"transcriptPolicy": "canonical", "groups": proofs[tag]}}
                           if removed >= REMOVED_MAX else {}),
                        "name": label, "model": model["model"], "modelRevision": model["modelRevision"],
                        "metric": "viterbiLogProbabilityPerFrame", "transcriptPolicy": "canonical",
                        "baselineScore": model["baselineScore"],
                        "candidateScore": model["hypotheses"][name]["score"],
                        "removedOccurrenceMaxLabelProbability": removed})
                verdicts[f"{slug}:{key[1]}:{key[2]}"] = {
                    "verdict": "accept", "kinds": ["topology"],
                    "baselinePayloadHash": payload_hash(make_payload(row["segments"], row["audioOnsetMs"])),
                    "candidatePayloadHash": payload_hash(make_payload(candidate, row["audioOnsetMs"])),
                    "reason": "Both models prefer dropping labels qdc ran ahead of the reciter before a rewind.",
                    "evidence": {
                        "kind": "dual_model_topology", "audioSha256": result["audioSha256"],
                        "artifact": str(EVIDENCE.relative_to(build.ROOT)),
                        "summary": "Both sequences were forced against identical neural emissions per model; "
                                   "the preceding word keeps the dropped interval and every other boundary stays.",
                        "waveformVeto": False,
                        "waveform": {
                            "method": "ffmpeg_decoded_bounds_and_preceding_owner_extension",
                            "decodedDurationMs": duration, "durationToleranceMs": 50,
                            "boundsWithinTolerance": True, "voicedEndToleranceMs": 250,
                            "voicedTailCutRisks": [],
                            "scope": "Only the dropped labels disappear; the preceding word's end is extended "
                                     "over them and no other start or end moves."},
                        "models": models}}
                for source_window in windows:
                    edits[slug].append({
                        "reciterId": key[0], "surahId": key[1], "ayah": key[2],
                        "op": "discard_unspoken_rewind_onset", "phase": "after_repairs",
                        "sourceWindow": source_window, "requiresAudioVerdict": True,
                        "generator": GENERATOR,
                        "evidence": ["Arabic XLSR", "MMS/uroman", "exact recording decoded bounds; no manual listening"],
                        "refs": [str(EVIDENCE.relative_to(build.ROOT))]})
        else:
            record["disposition"] = ("retain" if all(d["disposition"] == "retain" for d in decisions)
                                     else "uncertain")
        dispositions.append(record)
    summary = collections.Counter(d["disposition"] for d in dispositions)
    by_reciter = collections.defaultdict(collections.Counter)
    for d in dispositions:
        by_reciter[d["key"][0]][d["disposition"]] += 1
    result = {"schema": 1, "generator": GENERATOR, "inventoryDbSha256": source["dbSha256"],
              "baselineDbSha256": sha256(args.baseline_db), "predicate": source["predicate"],
              "coverage": source["coverage"],
              "criteria": {"bothModelsSameDrop": True, "minGainPerFrameExclusive": ACCEPT_MARGIN,
                           "removedMaxLabelProbabilityExclusive": REMOVED_MAX,
                           "weakerCopyMaxLabelProbabilityExclusive": rre.MAX_WEAKER_COPY,
                           "retainedOnsetOutsideDropToleranceMs": rre.ONSET_TOLERANCE_MS,
                           "multipleRewindsNeedJointProof": True},
              "summary": dict(summary),
              "byReciter": {str(k): dict(v) for k, v in sorted(by_reciter.items())},
              "dispositions": dispositions}
    args.out.write_text(json.dumps(result, ensure_ascii=False, indent=1) + "\n")
    print(dict(summary), {k: dict(v) for k, v in sorted(by_reciter.items())})
    if args.write:
        write(result, verdicts, edits, results)


def write(result, verdicts, edits, results):
    """Replace this generator's corrections and verdicts; bounded public evidence."""
    for slug in {row[1] for row in build.RECITERS}:
        path = CORRECTIONS_DIR / f"{slug}.json"
        current = json.loads(path.read_text()) if path.exists() else None
        kept = [e for e in (current or {}).get("edits") or [] if e.get("generator") != GENERATOR]
        new = kept + edits.get(slug, [])
        if new == ((current or {}).get("edits") or []):
            continue  # leave hand-formatted files untouched
        payload = {**(current or {}), "edits": new}
        if current is None:
            payload = {"schema": 1, "reciter": slug, "edits": new}
        from find_flattened_resays import _dump_corrections
        path.write_text(_dump_corrections(payload))
    ledger = json.loads(LEDGER.read_text())
    stale = [k for k, v in ledger["verdicts"].items()
             if v.get("evidence", {}).get("artifact") == str(EVIDENCE.relative_to(build.ROOT))]
    for k in stale:
        del ledger["verdicts"][k]
    ledger["verdicts"].update(verdicts)
    ledger["summary"] = dict(sorted(collections.Counter(
        f"{'accepted' if v['verdict'] == 'accept' else 'held'}_{v['kinds'][0]}"
        for v in ledger["verdicts"].values()).items()))
    LEDGER.write_text(json.dumps(ledger, ensure_ascii=False, indent=2) + "\n")
    public = {k: v for k, v in result.items() if k != "dispositions"}
    public["dispositions"] = []
    public["unscoredRows"] = sum(d["disposition"] == "unscored" for d in result["dispositions"])
    for d in result["dispositions"]:
        if d["disposition"] == "unscored":
            continue
        item = {k: v for k, v in d.items() if k not in ("candidate",)}
        if d["disposition"] in ("accept", "uncertain") and "rewinds" in d:
            scores = results[tuple(d["key"])]
            item["audioSha256"] = scores["audioSha256"]
            item["models"] = {tag: {"modelRevision": scores["models"][tag]["modelRevision"],
                                    "baselineScore": scores["models"][tag]["baselineScore"],
                                    "hypotheses": {n: h["score"] for n, h in
                                                   scores["models"][tag]["hypotheses"].items()}}
                              for tag, _ in MODELS}
        public["dispositions"].append(item)
    EVIDENCE.write_text(json.dumps(public, ensure_ascii=False, indent=1) + "\n")


def parse_shard(value):
    part, total = map(int, value.split("/"))
    if not 1 <= part <= total:
        raise argparse.ArgumentTypeError("shard must be PART/TOTAL")
    return part, total


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    sub = parser.add_subparsers(dest="command", required=True)
    inv = sub.add_parser("inventory")
    inv.add_argument("--db", type=Path, required=True)
    inv.add_argument("--out", type=Path, required=True)
    scoring = sub.add_parser("score")
    scoring.add_argument("--inventory", type=Path, required=True)
    scoring.add_argument("--db", type=Path, required=True)
    scoring.add_argument("--out", type=Path, required=True)
    scoring.add_argument("--reciter-id", type=int, action="append")
    scoring.add_argument("--shard", type=parse_shard)
    scoring.add_argument("--threads", type=int, default=4)
    scoring.add_argument("--device", choices=("auto", "cpu", "cuda"), default="auto")
    reviewing = sub.add_parser("review")
    reviewing.add_argument("--inventory", type=Path, required=True)
    reviewing.add_argument("--scores", type=Path, action="append", required=True)
    reviewing.add_argument("--baseline-db", type=Path, required=True)
    reviewing.add_argument("--out", type=Path, required=True)
    reviewing.add_argument("--write", action="store_true",
                           help="regenerate corrections, QF verdicts and the public evidence file")
    args = parser.parse_args(argv)
    if args.out.resolve().is_relative_to(build.ROOT):
        parser.error("raw timing inputs and acoustic outputs must stay outside the checkout")
    {"inventory": inventory, "score": score, "review": review}[args.command](args)


if __name__ == "__main__":
    main()
