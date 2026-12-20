#!/usr/bin/env python3
"""Where each ۞ verse's voice starts, read by the native silence engine.

A Murattal ۞ (rubʿ al-ḥizb) verse often opens on seconds of quiet, sometimes
behind a click the onset scan took for the first letter (Hani 4:148: a click at
1951 ms, the voice at 4283 ms). The player enters such a verse just before its
voice (VerseOpening.kt, HizbMediaSource), and it must know where that is when
the queue is built, before any of the verse's audio has arrived. So the quiet
is read here, ahead of time, into app/src/main/assets/silence/<reciter>.txt.

The reading is the app's own: the native engine (native/quiet) on the exact
bytes the player is given (the everyayah file, or a range-sourced reciter's
verse clip: its gapless tag, then the surah MP3's byte range with its reservoir
lead silenced), under EnglishPauses' rules (a stretch of at least 180 ms whose
70 ms median sits 20 dB under the verse's 95th percentile; quiets 80 ms apart
join). `EnglishPausesParityTest` holds the two implementations together.

One rule is the table's own: a verse whose first quiet starts within
[OPENING_CLICK_MS] of the file's start opens on that quiet. What comes before
it is a click or a breath, not a word; Hani 39:32 opens on 160 ms of it.

Downloads are kept in ~/.cache/beautiful-quran/silence-audio.

    cmake -S native/quiet -B build/quiet -DCMAKE_BUILD_TYPE=Release && cmake --build build/quiet
    tools/build_silence.py [--reciter ID ...] [--audio DIR_OF_<slug>_SSSAAA.mp3]
"""

import argparse
import ctypes
import sqlite3
import sys
import threading
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_verse_index import silence_lead  # noqa: E402

ROOT = Path(__file__).resolve().parent.parent
DEFAULT_DB = ROOT / "data" / "quran.db"
DEFAULT_LIB = ROOT / "build" / "quiet" / "libquiet.so"
ASSETS = ROOT / "app" / "src" / "main" / "assets" / "silence"
CACHE = Path.home() / ".cache" / "beautiful-quran" / "silence-audio"
HIZB_MARKER = "۞"

# QuietLevels.kt
BAND_HZ = 4000
GRANULE = 576
CENTRE = 0.8
# EnglishPauses.kt
QUIET_DB = -20.0
MIN_MS = 180
MEDIAN_MS = 70.0
BRIDGE_MS = 80
# VerseClipStream.kt
PLATFORM_MP3_DECODER_DELAY = 529

OPENING_CLICK_MS = 250


class Engine:
    def __init__(self, lib):
        self.lib = ctypes.CDLL(str(lib))

    def levels(self, mp3: bytes):
        """QuietLevels.read: (dB per granule, hop ms, origin ms), or None."""
        out = np.zeros(len(mp3) // 24 + 64, dtype=np.float32)
        rate, trim = ctypes.c_int(), ctypes.c_int()
        n = self.lib.qs_levels(mp3, len(mp3), out.ctypes.data_as(ctypes.c_void_p), len(out),
                               ctypes.byref(rate), BAND_HZ, ctypes.byref(trim))
        if n < 4 or rate.value <= 0:
            return None
        hop = GRANULE * 1000.0 / rate.value
        return out[:n].copy(), hop, CENTRE * hop - trim.value * 1000.0 / rate.value


def pauses(db, hop_ms, origin_ms):
    """EnglishPauses.analyze(levels).pauses, to the millisecond."""
    db = np.asarray(db, dtype=np.float32)
    hops = len(db)
    if hops < 4:
        return []
    half = max(1, int(MEDIAN_MS / hop_ms / 2))
    reference = np.sort(db)[int((hops - 1) * 0.95)]
    smooth = [np.sort(db[np.clip(np.arange(h - half, h + half + 1), 0, hops - 1)])[half] - reference
              for h in range(hops)]

    def at(h):
        return max(0, int(origin_ms + h * hop_ms))

    runs = []
    h = 0
    while h < hops:
        if smooth[h] < QUIET_DB:
            start = h
            while h < hops and smooth[h] < QUIET_DB:
                h += 1
            a, b = at(start), at(h)
            if runs and a - runs[-1][1] <= BRIDGE_MS:
                runs[-1][1] = b
            else:
                runs.append([a, b])
        else:
            h += 1
    return [(a, b) for a, b in runs if b - a >= MIN_MS]


def with_opening(spans):
    """A first quiet this close to the start reaches back to it (module doc)."""
    if spans and spans[0][0] <= OPENING_CLICK_MS:
        return [(0, spans[0][1])] + spans[1:]
    return spans


def gapless_id3_tag(delay, padding):
    """VerseClipStream.gaplessId3Tag, byte for byte."""
    text = (" 00000000 %08X %08X 0000000000000000" % (delay, padding)).encode("latin-1")
    body = b"\x00" + b"eng" + b"iTunSMPB" + b"\x00" + text
    frame = b"COMM" + len(body).to_bytes(4, "big") + b"\x00\x00" + body
    size = len(frame)
    header = b"ID3\x03\x00\x00" + bytes([size >> 21 & 0x7F, size >> 14 & 0x7F, size >> 7 & 0x7F, size & 0x7F])
    return header + frame


def fetch(url, byte_range=None):
    request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    if byte_range:
        request.add_header("Range", "bytes=%d-%d" % byte_range)
    with urllib.request.urlopen(request, timeout=60) as response:
        return response.read()


def cached(name, load):
    path = CACHE / name
    if path.exists():
        return path.read_bytes()
    data = load()
    path.parent.mkdir(parents=True, exist_ok=True)
    tmp = path.with_suffix(".part")
    tmp.write_bytes(data)
    tmp.replace(path)
    return data


def verse_bytes(con, reciter_id, slug, surah, ayah, audio_dir):
    """The verse's MP3 as the player gets it (TarjiVersePulse.verseBytes)."""
    clip = con.execute(
        "select source_url, start_byte, end_byte, lead_bytes, trim_samples from audio_clips "
        "where reciter_id = ? and surah_id = ? and ayah_number = ?", (reciter_id, surah, ayah)).fetchone()
    name = "%s_%03d%03d.mp3" % (slug, surah, ayah)
    if clip is None:
        local = audio_dir / name if audio_dir else None
        if local and local.exists():
            return local.read_bytes()
        return cached(name, lambda: fetch("https://everyayah.com/data/%s/%03d%03d.mp3" % (slug, surah, ayah)))
    url, start, end, lead, trim = clip
    body = cached(name, lambda: fetch(url, (start, end - 1)))
    if len(body) != end - start:
        raise ValueError("%s: %d bytes, expected %d" % (name, len(body), end - start))
    delay = max(0, trim - PLATFORM_MP3_DECODER_DELAY)
    return gapless_id3_tag(delay, PLATFORM_MP3_DECODER_DELAY) + bytes(silence_lead(bytearray(body), lead))


def build(engine, reciter_id, slug, name, verses, audio_dir, jobs):
    def one(verse):
        surah, ayah = verse
        levels = engine.levels(verse_bytes(con_for_thread(), reciter_id, slug, surah, ayah, audio_dir))
        if levels is None:
            raise ValueError("%s %d:%d: no MP3 audio the engine can read" % (slug, surah, ayah))
        return verse, with_opening(pauses(*levels))

    with ThreadPoolExecutor(jobs) as pool:
        found = dict(pool.map(one, verses))
    lines = ["# %s. Quiet in each ۞ verse, read by native/quiet (tools/build_silence.py). "
             "surah ayah startMs endMs" % name]
    for surah, ayah in verses:
        lines += ["%d %d %d %d" % (surah, ayah, a, b) for a, b in found[(surah, ayah)]]
    path = ASSETS / ("%d.txt" % reciter_id)
    path.write_text("\n".join(lines) + "\n")
    return path, sum(len(v) for v in found.values())


_local = threading.local()
DB_PATH = DEFAULT_DB


def con_for_thread():
    if not hasattr(_local, "con"):
        _local.con = sqlite3.connect(DB_PATH)
    return _local.con


def main():
    global DB_PATH
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--reciter", type=int, action="append", help="reciter id (default: every Murattal reciter)")
    parser.add_argument("--audio", type=Path, help="directory of <slug>_SSSAAA.mp3 everyayah files to read first")
    parser.add_argument("--db", type=Path, default=DEFAULT_DB)
    parser.add_argument("--lib", type=Path, default=DEFAULT_LIB)
    parser.add_argument("--jobs", type=int, default=6)
    args = parser.parse_args()
    DB_PATH = args.db
    con = sqlite3.connect(args.db)
    engine = Engine(args.lib)
    # VerseOpening.silenceSkipAllowed: only Murattal skips the quiet.
    reciters = con.execute("select id, slug, name from reciters where style = 'Murattal' order by id").fetchall()
    if args.reciter:
        reciters = [r for r in reciters if r[0] in args.reciter]
    verses = [tuple(v) for v in con.execute(
        "select surah_id, ayah_number from ayahs where instr(text_uthmani, ?) > 0 order by 1, 2", (HIZB_MARKER,))]
    for reciter_id, slug, name in reciters:
        path, spans = build(engine, reciter_id, slug, name, verses, args.audio, args.jobs)
        print("%s: %d verses, %d spans -> %s" % (name, len(verses), spans, path.relative_to(ROOT)), flush=True)


if __name__ == "__main__":
    main()
