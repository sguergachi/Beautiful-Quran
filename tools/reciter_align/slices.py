"""A range reciter's surah heard slice by slice, and the times put back on the recording's clock.

The phoneme models do best with one verse at a time and its own text (clips.py). A range reciter
has no verse files, only whole surahs, but once a first alignment has cut them (build_verse_index.py)
each slice can be heard as a clip. `join_slices` lays a surah's slices out as `clips.join_surah`
lays files, so `batch.run` hears them; `on_recording` moves what it heard back, and measures the
edges of every pass on the recording itself: a slice has too little silence in it to tell quiet by.

    python -m reciter_align.slices join --reciter ghamdi --source DIR_OF_NNN_MP3 --joined JOINED
    (batch.run over JOINED, muaalem + hafs + mms, into WORK)
    python -m reciter_align.slices pack --reciter ghamdi --source DIR_OF_NNN_MP3 --joined JOINED --work WORK --out FILE

Then build_verse_index.py cuts again from FILE. Where a cut moved over speech, join and hear those
slices again, until none does.
"""

from __future__ import annotations

import argparse
import json
import sys
import wave
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import numpy as np

from . import artifact
from .acoustics import Energy, EnergyConfig
from .backends import SAMPLE_RATE, decode_audio
from .clips import CLIP_PAD_S, GAP_S

INDEX_RATE = 44_100


def join_slices(surah: int, source: Path, clips: list[tuple[int, int, int]], out_dir: Path) -> None:
    """Write out_dir/NNN.wav, NNN.clips.json, and NNN.origins.json: [ayah, its first sample in the surah].

    `clips` is (ayah, originSamples, durationSamples) of each verse, from the verse index."""
    audio, gap = decode_audio(source), np.zeros(round(GAP_S * SAMPLE_RATE), np.float32)
    parts, laid, origins, at = [], [], [], 0
    for ayah, origin, duration in sorted(clips):
        first, count = (round(n * SAMPLE_RATE / INDEX_RATE) for n in (origin, duration))
        part = audio[first:first + count]
        if parts:
            parts.append(gap)
            at += len(gap)
        laid.append([ayah, at, len(part), 0])
        origins.append([ayah, first])
        parts.append(part)
        at += len(part)
    out_dir.mkdir(parents=True, exist_ok=True)
    pcm = (np.clip(np.concatenate(parts), -1, 1) * 32767).round().astype("<i2")
    with wave.open(str(out_dir / f"{surah:03d}.wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SAMPLE_RATE)
        w.writeframes(pcm.tobytes())
    (out_dir / f"{surah:03d}.origins.json").write_text(json.dumps(origins))
    (out_dir / f"{surah:03d}.clips.json").write_text(json.dumps(
        {"kind": "clips", "rate": SAMPLE_RATE, "gapSamples": len(gap), "clips": laid, "sha256": ""}))


def on_recording(surah: int, audio: np.ndarray, records: dict[int, dict], origins: dict[int, int], openings: list[dict]) -> dict:
    """One surah record on the recording's clock from its slices' own (`records` by ayah).

    `openings` (istiadha, basmala) lie outside every slice and stay as the first alignment has them."""
    out = {"durationMs": round(len(audio) * 1000 / SAMPLE_RATE), "words": [], "runs": [], "openings": [],
           "review": {"inserted": [], "unexplainedSpeech": [], "weakWords": [], "misspelt": []},
           "check": {"model": None, "words": 0, "discordant": []}}
    words, review, check = out["words"], out["review"], out["check"]
    for ayah in sorted(origins, key=origins.get):
        r, base = records[ayah], len(words)
        shift = origins[ayah] * 1000 / SAMPLE_RATE - CLIP_PAD_S * 1000

        def moved(item, shift=shift, ayah=ayah):
            return {**item, "ayah": ayah, **({"atS": round(item["atS"] + shift / 1000, 1)} if "atS" in item else {})}

        words += [[w[0], w[1], max(0, round(w[2] + shift)), round(w[3] + shift), w[4]] for w in r["words"]]
        out["runs"] += [{"ayah": u["ayah"], "first": u["first"] + base, "last": u["last"] + base} for u in r["runs"]]
        review["inserted"] += [moved(i) for i in r["review"]["inserted"]]
        review["unexplainedSpeech"] += [moved(i) for i in r["review"]["unexplainedSpeech"]]
        review["misspelt"] += [moved(i) for i in r["review"].get("misspelt", [])]
        review["weakWords"] += [w + base for w in r["review"]["weakWords"]]
        if "check" in r:
            check["model"], check["words"] = r["check"]["model"], check["words"] + r["check"]["words"]
            check["discordant"] += [{**d, "word": d["word"] + base} for d in r["check"]["discordant"]]
    out["openings"] = [{**o, "before": sum(w[2] < o["startMs"] for w in words)} for o in openings]

    # Two slices may each hold part of one pass, or of one word: one run, each word where it was first said.
    runs = []
    for run in out["runs"]:
        last = runs[-1] if runs else None
        if last and last["ayah"] == run["ayah"] and last["last"] + 1 == run["first"]:
            last["last"] = run["last"]
        else:
            runs.append(run)
    out["runs"] = runs

    # A surah read with hardly a pause has no quiet tenth to take its floor from: an-Najm's was 3 dB under
    # Abbad's held "tamannaaa" (53:24), which was then cut 1.2 s short.
    energy = Energy(audio, EnergyConfig(quiet_drop_db=14.0))
    others = sorted((o["onsetMs"], o["offsetMs"]) for o in out["openings"])
    for i, run in enumerate(runs):
        start, end = words[run["first"]][2] / 1000, words[run["last"]][3] / 1000
        level = energy.level(start, end)
        before = max([words[run["first"] - 1][3] / 1000 if run["first"] else 0.0]
                     + [off / 1000 for _, off in others if off / 1000 <= start])
        run["onsetMs"] = round(energy.onset(start, before, level) * 1000)
    for i, run in enumerate(runs):
        end = words[run["last"]][3] / 1000
        level = energy.level(words[run["first"]][2] / 1000, end)
        after = min([runs[i + 1]["onsetMs"] / 1000 if i + 1 < len(runs) else len(audio) / SAMPLE_RATE]
                    + [on / 1000 for on, _ in others if on / 1000 >= end])
        # After al-Fatiha's last word comes "amin" (Al-Ajmi, Al-Ghamdi), which is no part of the verse.
        follow = energy.offset if (surah, run["ayah"]) == (1, 7) else energy.voice_end
        run["offsetMs"] = round(max(follow(end, after, level), min(end, after)) * 1000)
    return out


MODELS = {"primary": "obadx/muaalem-model-v3_2@01a1ef9f", "check": "uabbas79/quran-phoneme-w2v-bert@23896669",
          "third": "MahmoudAshraf/mms-300m-1130-forced-aligner"}


def _join(job):
    join_slices(*job)


def _pack(job):
    surah, source, joined, work, openings, out = job
    origins = dict(json.loads((joined / f"{surah:03d}.origins.json").read_text()))
    records = {a: json.loads((work / "clips" / f"{surah:03d}{a:03d}.json").read_text()) for a in origins}
    artifact.save_surah(out, surah, on_recording(surah, decode_audio(source), records, origins, openings))


def main():
    sys.path.insert(0, str(Path(__file__).resolve().parent.parent))
    from range_reciters import BY_KEY

    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("command", choices=("join", "pack"))
    parser.add_argument("--reciter", required=True, choices=sorted(BY_KEY))
    parser.add_argument("--source", type=Path, required=True, help="dir of the recording's NNN.mp3 files")
    parser.add_argument("--joined", type=Path, required=True)
    parser.add_argument("--index", type=Path, help="the cuts to hear (default: the committed verse index)")
    parser.add_argument("--work", type=Path, help="what batch.run wrote (pack)")
    parser.add_argument("--out", type=Path, help="the artifact to write (pack)")
    parser.add_argument("--jobs", type=int, default=3)
    args = parser.parse_args()
    reciter = BY_KEY[args.reciter]
    surahs = range(1, 115)
    with ProcessPoolExecutor(args.jobs) as pool:
        if args.command == "join":
            cuts = {}
            for key, c in json.loads((args.index or reciter.index).read_text())["clips"].items():
                surah, ayah = map(int, key.split(":"))
                cuts.setdefault(surah, []).append((ayah, c["originSamples"], c["durationSamples"]))
            list(pool.map(_join, [(s, args.source / f"{s:03d}.mp3", cuts[s], args.joined) for s in surahs]))
            return
        first = artifact.load(reciter.alignment)
        list(pool.map(_pack, [(s, args.source / f"{s:03d}.mp3", args.joined, args.work,
                               first["surahs"][str(s)]["openings"], args.work) for s in surahs]))
    artifact.pack(args.work, args.out, reciter.slug, MODELS, {s: first["sources"][str(s)] for s in surahs})


if __name__ == "__main__":
    main()
