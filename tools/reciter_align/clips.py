"""Per-verse recordings (EveryAyah clips) as one surah recording, and back.

Some reciters the app streams are separate verse files. A surah's clips are
decoded and joined with a second of digital silence between them (`join`),
and each clip is then aligned on its own, to its own verse's text
(`align_clips`): the player streams one clip per verse, so no word may be placed
in another. Aligned as one recording instead, the words did cross: EveryAyah's
Maher 2:258 file also holds all of 2:259, and the aligner took that copy for the
verse and the one in 2:259's own clip for a repeat. The records come back on the
joined clock, which `artifact.clip_windows` takes back to each clip's own. The join is
written as 16 kHz mono, the rate every model reads.

Each clip is pinned by its byte size, and each surah by one SHA-256 over its
clips' hashes in verse order, so the alignment can only ever be applied to the
exact files the player streams.
"""

from __future__ import annotations

import hashlib
import json
import wave
from pathlib import Path

import numpy as np

from .artifact import sha256_file
from .backends import SAMPLE_RATE, decode_audio
from .windowed import AlignConfig

GAP_S = 1.0
CLIP_NAME = "{surah:03d}{ayah:03d}.mp3"


def clips_digest(hashes: list[tuple[int, str]]) -> str:
    """One hash over a surah's clips: `ayah:sha256` lines in verse order."""
    return hashlib.sha256("".join(f"{a}:{h}\n" for a, h in hashes).encode()).hexdigest()


def join_surah(clips_dir: Path, surah: int, ayahs: int, out_dir: Path, gap_s: float = GAP_S) -> dict:
    """Write out_dir/NNN.wav (the joined clips) and NNN.clips.json (where each one lies)."""
    gap = np.zeros(round(gap_s * SAMPLE_RATE), dtype=np.float32)
    parts, clips, hashes, at = [], [], [], 0
    for ayah in range(1, ayahs + 1):
        path = Path(clips_dir) / CLIP_NAME.format(surah=surah, ayah=ayah)
        audio = decode_audio(path)
        if not len(audio):
            raise ValueError(f"{path} decodes to no audio")
        if parts:
            parts.append(gap)
            at += len(gap)
        clips.append([ayah, at, len(audio), path.stat().st_size])
        hashes.append((ayah, sha256_file(path)))
        parts.append(audio)
        at += len(audio)
    pcm = np.clip(np.concatenate(parts), -1.0, 1.0)
    out_dir = Path(out_dir)
    out_dir.mkdir(parents=True, exist_ok=True)
    with wave.open(str(out_dir / f"{surah:03d}.wav"), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SAMPLE_RATE)
        w.writeframes((pcm * 32767).round().astype("<i2").tobytes())
    source = {"kind": "clips", "rate": SAMPLE_RATE, "gapSamples": len(gap),
              "clips": clips, "sha256": clips_digest(hashes)}
    (out_dir / f"{surah:03d}.clips.json").write_text(json.dumps(source, separators=(",", ":")))
    return source


CLIP_PAD_S = 0.2  # of the silence either side, so a clip's edges are aligned with some context
# A clip opens on its verse, never on an istiadha or basmala the route search has yet to insert, so
# speech the first window's leading wildcard would skip is the verse begun and begun again (Maher
# 4:147 reads its first six words twice; the first reading went unheard, the repeat never fit).
CLIP_ALIGN = AlignConfig(first_lead_redo=True)


LEAD_WORDS = 40  # how far before its verse a clip may begin, in words


def clip_spans(source: dict, samples: int):
    """(ayah, first sample, last sample) of every clip in the join, with its padding."""
    pad = round(CLIP_PAD_S * SAMPLE_RATE)
    return [(ayah, max(0, at - pad), min(samples, at + n + pad)) for ayah, at, n, _bytes in source["clips"]]


def align_clips(surah, joined_wav: Path, source: dict, primary, check=None, third=None, db_path=None, log=print):
    """One surah record on the joined clock, each clip aligned alone to its own verse."""
    from .pipeline import align_surah
    from .text import DEFAULT_DB

    audio = decode_audio(joined_wav)
    return merge_clips(len(audio), [
        (ayah, lo, align_surah(surah, None, primary, check, third, db_path or DEFAULT_DB, align_cfg=CLIP_ALIGN,
                               log=lambda *a, ayah=ayah: log(f"  {surah}:{ayah}", *a),
                               audio=audio[lo:hi], ayahs={ayah}, lead_words=LEAD_WORDS))
        for ayah, lo, hi in clip_spans(source, len(audio))])


def merge_clips(samples: int, records) -> dict:
    """One surah record from its clips' own: (ayah, first sample in the join, record) each."""
    from . import crosscheck

    merged = {"durationMs": round(samples * 1000 / SAMPLE_RATE), "words": [], "runs": [], "openings": [],
              "review": {"inserted": [], "unexplainedSpeech": [], "weakWords": []}}
    diffs, check_rec = [], {}
    for ayah, lo, record in records:
        shift = round(lo * 1000 / SAMPLE_RATE)
        base = len(merged["words"])
        for row in record["words"]:
            merged["words"].append([row[0], row[1], row[2] + shift, row[3] + shift, row[4]])
        for run in record["runs"]:
            merged["runs"].append({**run, "first": run["first"] + base, "last": run["last"] + base,
                                   "onsetMs": run["onsetMs"] + shift, "offsetMs": run["offsetMs"] + shift})
        for opening in record["openings"]:
            merged["openings"].append({**opening, "before": opening["before"] + base,
                                       **{k: opening[k] + shift for k in ("startMs", "endMs", "onsetMs", "offsetMs")}})
        review = record["review"]
        merged["review"]["inserted"] += [{**i, "atS": round(i["atS"] + shift / 1000, 1)} for i in review["inserted"]]
        merged["review"]["unexplainedSpeech"] += [{**u, "ayah": ayah, "atS": round(u["atS"] + shift / 1000, 1)}
                                                  for u in review["unexplainedSpeech"]]
        for m in review.get("misspelt", []):
            merged["review"].setdefault("misspelt", []).append(
                {**m, "atS": round(m["atS"] + shift / 1000, 1)} if "atS" in m
                else {**m, "word": None if m["word"] is None else m["word"] + base})
        merged["review"]["weakWords"] += [w + base for w in review["weakWords"]]
        if "check" in record:
            c = record["check"]
            diffs += c.get("diffsS", [])
            check_rec.setdefault("model", c["model"])
            check_rec.setdefault("discordant", []).extend(
                {**d, "word": d["word"] + base} for d in c.get("discordant", []))
            if "thirdModel" in c:
                check_rec["thirdModel"] = c["thirdModel"]
                check_rec.setdefault("adjusted", []).extend(
                    {**a, "word": a["word"] + base, "fromMs": a["fromMs"] + shift, "toMs": a["toMs"] + shift}
                    for a in c.get("adjusted", []))
    if check_rec:
        merged["check"] = {"model": check_rec["model"], **crosscheck.summary(np.array(diffs)),
                           **{k: v for k, v in check_rec.items() if k != "model"}}
    return merged
