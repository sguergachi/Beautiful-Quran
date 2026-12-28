"""Align one voice's verse clips in stages, so neither the GPU nor the CPU waits on the other.

`align --clips` runs three models and the route search one clip after another; a long, slow
reading (a Mujawwad: 55 h) takes most of a day that way. Here the GPU writes each clip's
emissions to disk, one model at a time, while a pool of processes aligns the clips whose
emissions are there. The third model runs only over the clips where the first two disagree.
Same models, same alignment code, one record per surah as `align --clips` writes it.

`speed` plays the clips faster to the models (pitch kept). They were trained on speech and lose
the letters of a word held for seconds; the frame times are scaled back.
"""

from __future__ import annotations

import json
import os
import time
import wave
from concurrent.futures import ProcessPoolExecutor, ThreadPoolExecutor
from functools import lru_cache
from multiprocessing import get_context
from pathlib import Path

import numpy as np

from . import artifact
from .backends import BACKENDS, SAMPLE_RATE
from .clips import CLIP_ALIGN, LEAD_WORDS, clip_spans, merge_clips


class NeedsThird(Exception):
    """The first two models disagree here and the third has not heard this clip yet."""


def _worker():
    import torch

    os.nice(10)
    torch.set_num_threads(1)


def text_side(model):
    """What the alignment needs of a backend besides its emissions: small, and picklable."""
    return {"key": type(model).__name__, "vocab": dict(model.vocab), "blank": model.blank, "star": model.star,
            "delimiter": model.word_delimiter, "stride": model.stride_s}


@lru_cache(maxsize=None)
def _reader(path: str, speed: float, emissions_dir: str):
    """A backend that knows the model's letters and reads its emissions from disk."""
    side = json.loads(Path(path).read_text())
    cls = next(c for c in BACKENDS.values() if c.__name__ == side["key"])
    backend = cls.__new__(cls)
    backend.vocab, backend.blank, backend.star = side["vocab"], side["blank"], side["star"]
    backend.word_delimiter, backend.stride_s = side["delimiter"], side["stride"] * speed
    if hasattr(cls, "_tokens_uncached"):
        backend._tokens = lru_cache(maxsize=None)(backend._tokens_uncached)
    return backend


def joined(wav: Path) -> np.ndarray:
    """The join's samples, mapped rather than read (16-bit mono, 44-byte header)."""
    with wave.open(str(wav), "rb") as w:
        assert (w.getnchannels(), w.getsampwidth(), w.getframerate()) == (1, 2, SAMPLE_RATE), wav
        frames = w.getnframes()
    return np.memmap(wav, dtype="<i2", mode="r", offset=os.path.getsize(wav) - 2 * frames, shape=(frames,))


def _floats(samples) -> np.ndarray:
    return np.asarray(samples, dtype=np.float32) / 32768


def faster(audio: np.ndarray, speed: float) -> np.ndarray:
    if speed == 1:
        return audio
    import subprocess

    raw = subprocess.run(["ffmpeg", "-nostdin", "-v", "error", "-f", "f32le", "-ar", str(SAMPLE_RATE), "-ac", "1",
                          "-i", "-", "-af", f"atempo={speed}", "-f", "f32le", "-"],
                         input=audio.tobytes(), capture_output=True, check=True).stdout
    return np.frombuffer(raw, dtype=np.float32).copy()


def emission_path(root: Path, key: str, surah: int, ayah: int) -> Path:
    return root / key / f"{surah:03d}{ayah:03d}.npy"


def write_emissions(model, key, clip, root: Path, speed: float):
    surah, ayah, wav, lo, hi = clip
    out = emission_path(root, key, surah, ayah)
    if out.exists():
        return
    values = model.emissions(faster(_floats(joined(wav)[lo:hi]), speed))
    tmp = out.with_suffix(".tmp.npy")
    np.save(tmp, values)
    tmp.rename(out)


DEAF_LETTERS = 8  # one model silent through this many letters of the other's has missed them


def deaf_spans(emissions, model, other_emissions, other) -> list[tuple[float, float]]:
    """(from, to) in seconds, where `model` hears nothing and `other` at least DEAF_LETTERS letters."""
    def ear(values, b):
        best = np.asarray(values[:, :b.star]).argmax(axis=1)
        return np.flatnonzero((best != b.blank) & (best != np.r_[b.blank, best[:-1]])) * b.stride_s

    theirs, out = ear(other_emissions, other), []
    edges = [0.0, *ear(emissions, model), len(emissions) * model.stride_s]
    for lo, hi in zip(edges, edges[1:]):
        if ((theirs > lo + 0.3) & (theirs < hi - 0.3)).sum() >= DEAF_LETTERS:
            out.append((float(lo), float(hi)))
    return out


def relisten(model, key, spans, clip, root: Path, context_s=2.0):
    """Hear `spans` again, each on its own: a model can go silent near the edge of a chunk
    (Alafasy 4:63, 3.7 s with a repeat in them), and there the chunks fall elsewhere."""
    surah, ayah, wav, lo, hi = clip
    path = emission_path(root, key, surah, ayah)
    values, audio = np.load(path), joined(wav)[lo:hi]
    for start, end in spans:
        first = max(0, round((start - context_s) / model.stride_s))
        crop = _floats(audio[round(first * model.stride_s * SAMPLE_RATE):round((end + context_s) * SAMPLE_RATE)])
        again = model.emissions(crop)
        a, b = round(start / model.stride_s) + 1, min(round(end / model.stride_s), first + len(again), len(values))
        values[a:b] = again[a - first:b - first]
    tmp = path.with_suffix(".tmp.npy")
    np.save(tmp, values)
    tmp.rename(path)


def align_clip(clip, root: Path, keys, speeds, db_path, records: Path):
    """One clip's record, written to disk. Returns whether it still needs the third model."""
    from .pipeline import align_surah

    surah, ayah, wav, lo, hi = clip
    out = records / f"{surah:03d}{ayah:03d}.json"
    sides = [_reader(str(root / f"{k}.json"), s, str(root)) for k, s in zip(keys, speeds)]
    paths = [emission_path(root, k, surah, ayah) for k in keys]

    class Third:
        name, stride_s = sides[2].name, sides[2].stride_s
        blank, star, word_delimiter, tokens = sides[2].blank, sides[2].star, sides[2].word_delimiter, sides[2].tokens

        @staticmethod
        def emissions(_audio):
            if not paths[2].exists():
                raise NeedsThird
            return np.load(paths[2])

    lines = []
    try:
        record = align_surah(surah, None, sides[0], sides[1], Third, db_path, align_cfg=CLIP_ALIGN,
                             log=lambda *a: lines.append(" ".join(map(str, a))), audio=_floats(joined(wav)[lo:hi]),
                             emissions=np.load(paths[0]), check_emissions=np.load(paths[1]),
                             ayahs={ayah}, lead_words=LEAD_WORDS)
    except NeedsThird:
        return True, lines
    tmp = out.with_suffix(".tmp")
    tmp.write_text(json.dumps(record))
    tmp.rename(out)
    return False, lines


def _missed(clip, root, models, keys, speeds):
    """{which of the first two models: the spans it was silent in while the other heard words}"""
    if not all(m.spells for m in models) or set(speeds[:2]) != {1}:
        return {}
    a, b = (np.load(emission_path(root, k, *clip[:2]), mmap_mode="r") for k in keys[:2])
    spans = {0: deaf_spans(a, models[0], b, models[1]), 1: deaf_spans(b, models[1], a, models[0])}
    return {k: v for k, v in spans.items() if v}


def run(audio: Path, work: Path, surahs, db_path, keys=("mms", "xlsr", "mms1b"),
        speeds=(1.0, 1.0, 1.0), jobs=6, only=None, log=print):
    """Align `surahs` (or just the `only` (surah, ayah) clips of them) of the joins in `audio`."""
    root, records = work / "emissions", work / "clips"
    records.mkdir(parents=True, exist_ok=True)
    sources = {s: json.loads((audio / f"{s:03d}.clips.json").read_text()) for s in surahs}
    clips, samples = [], {}
    for s in surahs:
        wav = audio / f"{s:03d}.wav"
        samples[s] = len(joined(wav))
        clips += [(s, ayah, wav, lo, hi) for ayah, lo, hi in clip_spans(sources[s], samples[s])
                  if only is None or (s, ayah) in only]
    todo = [c for c in clips if not (records / f"{c[0]:03d}{c[1]:03d}.json").exists()]
    log(f"{len(clips)} clips, {len(todo)} to align")

    def load(key):
        model = BACKENDS[key]()
        (root / key).mkdir(parents=True, exist_ok=True)
        (root / f"{key}.json").write_text(json.dumps(text_side(model)))
        return model

    started = time.time()
    with ProcessPoolExecutor(jobs, mp_context=get_context("spawn"), initializer=_worker) as pool:
        # The third model's letters are needed from the start, its emissions only for some clips.
        if todo and not (root / f"{keys[2]}.json").exists():
            load(keys[2])
            _free()
        models = [load(k) for k in keys[:2]] if todo else []
        _free()
        futures = {}
        # Each model hears the clips on a thread of its own: same numbers, a fifth sooner.
        ears = [ThreadPoolExecutor(1) for _ in models]
        heard = [[ear.submit(write_emissions, model, key, clip, root, speed)
                  for ear, key, model, speed in zip(ears, keys, models, speeds)] for clip in todo]
        missed = []
        for n, clip in enumerate(todo, 1):
            for hearing in heard[n - 1]:
                hearing.result()
            if _missed(clip, root, models, keys, speeds):
                missed.append(clip)
                continue
            futures[clip] = pool.submit(align_clip, clip, root, keys, speeds, db_path, records)
            if n % 100 == 0:
                log(f"heard {n}/{len(todo)}, aligned {sum(f.done() for f in futures.values())} "
                    f"({time.time() - started:.0f}s)")
        for ear in ears:
            ear.shutdown()
        for clip in missed:
            for k, spans in _missed(clip, root, models, keys, speeds).items():
                relisten(models[k], keys[k], spans, clip, root)
            futures[clip] = pool.submit(align_clip, clip, root, keys, speeds, db_path, records)
        if missed:
            log(f"{len(missed)} clips heard again where one model went silent")
        models = heard = None
        _free()
        again, wanting = {}, []
        for clip, future in futures.items():
            needs, lines = future.result()
            for line in lines:
                log(f"  {clip[0]}:{clip[1]} {line}")
            if needs:
                wanting.append(clip)
        log(f"{len(wanting)} clips go to the third model ({time.time() - started:.0f}s)")
        if wanting:
            third = load(keys[2])
            for clip in wanting:
                write_emissions(third, keys[2], clip, root, speeds[2])
                again[clip] = pool.submit(align_clip, clip, root, keys, speeds, db_path, records)
        for clip, future in again.items():
            if future.result()[0]:
                raise RuntimeError(f"{clip[:2]} was not settled")
    if only is not None:
        return
    for s in surahs:
        merged = merge_clips(samples[s], [
            (ayah, lo, json.loads((records / f"{s:03d}{ayah:03d}.json").read_text()))
            for ayah, lo, _hi in clip_spans(sources[s], samples[s])])
        artifact.save_surah(work, s, merged)
        c = merged.get("check", {})
        log(f"surah {s}: {len(merged['words'])} words, {len(merged['review']['inserted'])} inserted, "
            f"check median {c.get('medianMs')} ms, >200 ms: {c.get('over200Ms')}")
    log(f"done in {time.time() - started:.0f}s")


def _free():
    import ctypes
    import gc

    import torch

    gc.collect()
    torch.cuda.empty_cache()
    try:  # the weights' way through RAM leaves gigabytes with the allocator
        ctypes.CDLL("libc.so.6").malloc_trim(0)
    except (OSError, AttributeError):
        pass  # not glibc
