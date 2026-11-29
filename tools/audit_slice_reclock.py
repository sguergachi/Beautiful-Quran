#!/usr/bin/env python3
"""Review timing rows that change only because a range-sourced verse slice was re-cut.

A range reciter's row is its words' times in the surah recording minus where the verse's slice
begins (build_db.load_range_alignment_timings). Re-cutting a seam (build_verse_index.plan_cuts)
moves a slice's origin and so every time in the row, without moving a word in the recording.
This audit proves that for each changed row and records the two-model boundary evidence the
timing-delta gate asks for (tools/timing_verdicts/README.md):

1. Positions are unchanged, and every word start and internal boundary sits where it did in the
   recording (within the 1 ms the stored clock rounds to). Only the row's final end may move:
   that is the slice's own new end. Anything else fails the audit.
2. Both rows are forced through Arabic XLSR and MMS/uroman on one common window of the recording
   spanning both slices, each row moved onto that window's clock. Per-slice windows are not used:
   on them the CTC path shifts with the window's edges (Tawfeek 19:92, a 26 ms re-cut, moved MMS's
   forced start of word 5 by 312 ms), which measures the models, not the timings.

Writes the evidence report and the verdict ledger, for example:

    ~/qasr/venv/bin/python tools/audit_slice_reclock.py --reciter tawfeek \\
      --base-ref 0024c235a --candidate-db data/quran.db --source ~/qasr/tawfeeq/src \\
      --name tawfeek-tanwin-seam --summary "..."
"""
from __future__ import annotations

import argparse
import json
import shutil
import sqlite3
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))

import audit_forced_alignment as afa  # noqa: E402
import timing_delta as td  # noqa: E402
import verify_verse_slices as vvs  # noqa: E402
from range_reciters import BY_KEY  # noqa: E402

RATE = 44_100
MODELS = (("arabic-xlsr-ctc", afa.MODEL_NAME, False), ("mms-uroman-ctc", afa.MMS_MODEL_NAME, True))


def git_show(ref, path, out):
    out.write_bytes(subprocess.run(["git", "-C", str(ROOT), "show", f"{ref}:{path}"],
                                   capture_output=True, check=True).stdout)
    return out


def segments(db, rid, surah, ayah):
    row = db.execute("SELECT segments FROM timings WHERE reciter_id=? AND surah_id=? AND ayah_number=?",
                     (rid, surah, ayah)).fetchone()
    return json.loads(row[0])


def main():
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--reciter", required=True, choices=sorted(BY_KEY))
    parser.add_argument("--base-ref", required=True, help="commit whose quran.db and verse index ship")
    parser.add_argument("--candidate-db", type=Path, default=ROOT / "data/quran.db")
    parser.add_argument("--source", type=Path, required=True, help="dir of the NNN.mp3 surah recordings")
    parser.add_argument("--name", required=True, help="ledger/evidence file stem")
    parser.add_argument("--summary", required=True, help="why the slices were re-cut")
    args = parser.parse_args()

    reciter = BY_KEY[args.reciter]
    tmp = Path(tempfile.mkdtemp(prefix="reclock-"))
    base_db = git_show(args.base_ref, "data/quran.db", tmp / "base.db")
    index_path = reciter.index.relative_to(ROOT).as_posix()
    old = json.loads(git_show(args.base_ref, index_path, tmp / "base-index.json").read_text())["clips"]
    index = json.loads(reciter.index.read_text())
    new = index["clips"]
    with sqlite3.connect(args.candidate_db) as db:
        rid = db.execute("SELECT id FROM reciters WHERE slug=?", (reciter.slug,)).fetchone()[0]

    report = td.build_delta(td.read_timing_rows(base_db), td.read_timing_rows(args.candidate_db))
    changes = [c for c in report["changes"] if c["reciter"] == reciter.slug]
    if any(c["kinds"] != ["timestamp"] for c in changes):
        sys.exit("only timestamp changes are re-clocks: " +
                 str([(c["key"], c["kinds"]) for c in changes if c["kinds"] != ["timestamp"]]))
    keys = [c["key"].split(":", 1)[1] for c in changes]
    dbs = {"base": sqlite3.connect(base_db), "cand": sqlite3.connect(args.candidate_db)}
    clips = {"base": old, "cand": new}

    # 1. The words did not move in the recording.
    invariance = {}
    for key in keys:
        surah, ayah = map(int, key.split(":"))
        rows = {tag: segments(dbs[tag], rid, surah, ayah) for tag in dbs}
        if [s[0] for s in rows["base"]] != [s[0] for s in rows["cand"]]:
            sys.exit(f"{key}: positions changed")
        absolute = {tag: [(s[1] + clips[tag][key]["originSamples"] * 1000 / RATE,
                           s[2] + clips[tag][key]["originSamples"] * 1000 / RATE) for s in rows[tag]]
                    for tag in rows}
        moved = max(max(abs(a[0] - b[0]) for a, b in zip(absolute["base"], absolute["cand"])),
                    max((abs(a[1] - b[1]) for a, b in zip(absolute["base"][:-1], absolute["cand"][:-1])),
                        default=0))
        if moved > 1:
            sys.exit(f"{key}: a word moved {moved:.1f} ms in the recording")
        invariance[key] = {"maxWordMoveMs": round(moved, 2),
                           "finalEndMoveMs": round(absolute["cand"][-1][1] - absolute["base"][-1][1])}

    # 2. Two models, one window, both rows.
    full, paths, shifts = {}, {}, {}
    for key in keys:
        surah, ayah = map(int, key.split(":"))
        if surah not in full:
            full[surah] = vvs.decode(None, str(args.source / f"{surah:03d}.mp3"))
        start = min(old[key]["originSamples"], new[key]["originSamples"])
        stop = max(c["originSamples"] + c["durationSamples"] for c in (old[key], new[key]))
        paths[(surah, ayah)] = tmp / f"{surah:03d}{ayah:03d}.wav"
        with wave.open(str(paths[(surah, ayah)]), "wb") as out:
            out.setnchannels(1)
            out.setsampwidth(2)
            out.setframerate(RATE)
            out.writeframes(full[surah][start:stop].tobytes())
        for tag in dbs:
            exact = (clips[tag][key]["originSamples"] - start) * 1000 / RATE
            shifts[(tag, key)] = exact
    afa.audio_path = lambda _root, _slug, surah, ayah: paths[(surah, ayah)]
    windowed = {}
    for tag, db in dbs.items():
        copy = tmp / f"{tag}-window.db"
        db.backup(sqlite3.connect(copy))
        windowed[tag] = sqlite3.connect(copy)
        for key in keys:
            surah, ayah = map(int, key.split(":"))
            shift = round(shifts[(tag, key)])
            windowed[tag].execute(
                "UPDATE timings SET segments=? WHERE reciter_id=? AND surah_id=? AND ayah_number=?",
                (json.dumps([[p, s + shift, e + shift] for p, s, e in segments(db, rid, surah, ayah)]),
                 rid, surah, ayah))

    import uroman

    evidence = {key: [] for key in keys}
    for name, model_name, romanize in MODELS:
        processor, model, device = afa.load_model(model_name, "auto")
        romanizer = uroman.Uroman() if romanize else None
        for key in keys:
            surah, ayah = map(int, key.split(":"))
            result = {}
            for tag in dbs:
                audit = afa.force_one(
                    db=windowed[tag], processor=processor, model=model, device=device, qasr_root=tmp,
                    reciter_id=rid, slug=reciter.slug, surah=surah, ayah=ayah,
                    min_label_probability=0.15, max_residual_ms=250, romanize=romanize,
                    model_name=model_name, romanizer=romanizer)
                # The row went onto the window's clock in whole ms; measure against the exact shift.
                residual = shifts[(tag, key)] - round(shifts[(tag, key)])
                starts = [abs(w["startResidualMs"] - residual) for w in audit["words"]
                          if w["startResidualMs"] is not None]
                if len(starts) != len(audit["words"]):
                    sys.exit(f"{key}: {name} left words unaligned")
                result[tag] = (round(sum(starts) / len(starts), 1), [w["forcedStartMs"] for w in audit["words"]])
            evidence[key].append({
                "name": name, "model": model_name, "metric": "meanAbsStartResidualMs",
                "baselineResidualMs": result["base"][0], "candidateResidualMs": result["cand"][0],
                "baselineScore": -result["base"][0], "candidateScore": -result["cand"][0],
                "sameForcedBoundaries": result["base"][1] == result["cand"][1],
            })
            print(name, key, result["base"][0], result["cand"][0], flush=True)
        del model

    for key in keys:
        for model in evidence[key]:
            # Same audio, same words: the forced path cannot differ, and the residuals may differ
            # only by the stored clock's rounding.
            if not model["sameForcedBoundaries"] or model["candidateResidualMs"] > model["baselineResidualMs"] + 1:
                sys.exit(f"{key}: {model['name']} regresses {model}")

    artifact = f"tools/timing_evidence/{args.name}.json"
    (ROOT / artifact).write_text(json.dumps({
        "schemaVersion": 1,
        "kind": "range_slice_reclock_review",
        "reciter": reciter.slug,
        "baseRef": args.base_ref,
        "method": __doc__.split("\n\n")[1].replace("\n", " "),
        "rows": {key: {**invariance[key], "models": evidence[key]} for key in keys},
    }, indent=1, ensure_ascii=False) + "\n")
    by_key = {c["key"]: c for c in changes}
    verdicts = {}
    for key in keys:
        change = by_key[f"{reciter.slug}:{key}"]
        verdicts[f"{reciter.slug}:{key}"] = {
            "verdict": "accept",
            "kinds": change["kinds"],
            "baselinePayloadHash": change["old"]["payloadHash"],
            "candidatePayloadHash": change["new"]["payloadHash"],
            "evidence": {
                "kind": "dual_model_boundary",
                "artifact": artifact,
                "summary": args.summary,
                "audioSha256": index["sources"][key.split(":")[0]]["sha256"],
                "waveformVeto": False,
                "models": [{k: m[k] for k in ("name", "metric", "baselineResidualMs", "candidateResidualMs",
                                              "baselineScore", "candidateScore")} for m in evidence[key]],
            },
        }
    base_sha = subprocess.run(["sha256sum", str(base_db)], capture_output=True, text=True,
                              check=True).stdout.split()[0]
    commit = subprocess.run(["git", "-C", str(ROOT), "rev-parse", args.base_ref], capture_output=True,
                            text=True, check=True).stdout.strip()
    (ROOT / f"tools/timing_verdicts/{args.name}-class.json").write_text(json.dumps({
        "schemaVersion": 1,
        "baseline": {"commit": commit, "databaseSha256": base_sha},
        "verdicts": verdicts,
    }, indent=1, ensure_ascii=False) + "\n")
    shutil.rmtree(tmp)
    print(f"{len(keys)} rows reviewed: {artifact}")


if __name__ == "__main__":
    main()
