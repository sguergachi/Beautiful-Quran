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

Hani's table holds every verse ([EVERY_VERSE]); the English reading reads it too.

A range-sourced reciter's surah files must still be the size the verse index
was cut from, as the app requires, and each table's `# clips:` line stamps the
clip rows it was read from; tools/test_build_silence.py fails when quran.db's
rows move on without the table. Downloads are kept in
~/.cache/beautiful-quran/silence-audio, keyed by byte range and source size.

    cmake -S native/quiet -B build/quiet -DCMAKE_BUILD_TYPE=Release && cmake --build build/quiet
    tools/build_silence.py [--reciter ID ...] [--audio DIR_OF_<slug>_SSSAAA.mp3]
    tools/build_silence.py --parity-fixture --audio DIR   # after changing the rules
"""

import argparse
import ctypes
import hashlib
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

# Hani's table holds every verse, as the hand-measured one it replaced did: the
# English reading (EnglishWashClock) holds his quiet from the verse's first
# poll, before the live detection lands. The others' hold their ۞ verses.
EVERY_VERSE = {7}

PARITY_FIXTURE = ROOT / "app" / "src" / "test" / "resources" / "silence-parity.txt"
PARITY_VERSES = ("Hani_Rifai_192kbps_004148", "Husary_64kbps_002026", "Saood_ash-Shuraym_128kbps_039032")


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
    """GET [url] (a byte range of it, inclusive); (body, total size of the file or None)."""
    request = urllib.request.Request(url, headers={"User-Agent": "Mozilla/5.0"})
    if byte_range:
        request.add_header("Range", "bytes=%d-%d" % byte_range)
    with urllib.request.urlopen(request, timeout=60) as response:
        total = response.headers.get("Content-Range", "").rpartition("/")[2]
        return response.read(), int(total) if total.isdigit() else None


_sizes = {}
_sizes_lock = threading.Lock()


def check_source(url, expected):
    """The app refuses a surah file whose size moved (VerseClipStream.open): so does this."""
    with _sizes_lock:
        size = _sizes.get(url)
    if size is None:
        _, size = fetch(url, (0, 0))
        with _sizes_lock:
            _sizes[url] = size
    if size != expected:
        raise ValueError("%s is %s bytes, the verse index was cut from %d: re-index it first"
                         % (url, size, expected))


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


CLIP_COLUMNS = "source_url, source_bytes, start_byte, end_byte, lead_bytes, trim_samples"


def verse_bytes(con, reciter_id, slug, surah, ayah, audio_dir):
    """The verse's MP3 as the player gets it (TarjiVersePulse.verseBytes)."""
    clip = con.execute(
        "select %s from audio_clips where reciter_id = ? and surah_id = ? and ayah_number = ?" % CLIP_COLUMNS,
        (reciter_id, surah, ayah)).fetchone()
    name = "%s_%03d%03d.mp3" % (slug, surah, ayah)
    if clip is None:
        local = audio_dir / name if audio_dir else None
        if local and local.exists():
            return local.read_bytes()
        return cached(name, lambda: fetch("https://everyayah.com/data/%s/%03d%03d.mp3" % (slug, surah, ayah))[0])
    url, source_bytes, start, end, lead, trim = clip
    check_source(url, source_bytes)
    # Keyed by the range and the file it was cut from: a re-cut index reads afresh.
    key = "%s_%03d%03d_%d-%d_of_%d.mp3" % (slug, surah, ayah, start, end, source_bytes)

    def load():
        body, total = fetch(url, (start, end - 1))
        if total != source_bytes:
            raise ValueError("%s: %s bytes, expected %d" % (url, total, source_bytes))
        return body

    body = cached(key, load)
    if len(body) != end - start:
        raise ValueError("%s: %d bytes, expected %d" % (key, len(body), end - start))
    delay = max(0, trim - PLATFORM_MP3_DECODER_DELAY)
    return gapless_id3_tag(delay, PLATFORM_MP3_DECODER_DELAY) + bytes(silence_lead(bytearray(body), lead))


def every_verse(con):
    return [tuple(v) for v in con.execute("select surah_id, ayah_number from ayahs order by 1, 2")]


def hizb_verses(con):
    return [tuple(v) for v in con.execute(
        "select surah_id, ayah_number from ayahs where instr(text_uthmani, ?) > 0 order by 1, 2", (HIZB_MARKER,))]


def clips_stamp(con, reciter_id, verses):
    """What a range-sourced reciter's table was read from: its clips' rows, hashed. None on everyayah."""
    wanted = set(verses)
    rows = [r for r in con.execute(
        "select surah_id, ayah_number, %s from audio_clips where reciter_id = ? order by 1, 2" % CLIP_COLUMNS,
        (reciter_id,)) if (r[0], r[1]) in wanted]
    if not rows:
        return None
    return hashlib.sha256(repr(rows).encode()).hexdigest()[:16]


def read_header(path):
    """A table's `# key: value` lines."""
    fields = {}
    for line in path.read_text().splitlines():
        if not line.startswith("#"):
            break
        key, sep, value = line[1:].partition(":")
        if sep and " " not in key.strip():
            fields[key.strip()] = value.strip()
    return fields


def build(con, engine, reciter_id, slug, name, audio_dir, jobs):
    verses = every_verse(con) if reciter_id in EVERY_VERSE else hizb_verses(con)

    def one(verse):
        surah, ayah = verse
        levels = engine.levels(verse_bytes(con_for_thread(), reciter_id, slug, surah, ayah, audio_dir))
        if levels is None:
            raise ValueError("%s %d:%d: no MP3 audio the engine can read" % (slug, surah, ayah))
        return verse, with_opening(pauses(*levels))

    with ThreadPoolExecutor(jobs) as pool:
        found = dict(pool.map(one, verses))
    lines = ["# %s. Quiet read by native/quiet (tools/build_silence.py). surah ayah startMs endMs" % name,
             "# verses: %s" % ("all" if reciter_id in EVERY_VERSE else "hizb")]
    stamp = clips_stamp(con, reciter_id, verses)
    if stamp:
        lines.append("# clips: %s" % stamp)
    for surah, ayah in verses:
        lines += ["%d %d %d %d" % (surah, ayah, a, b) for a, b in found[(surah, ayah)]]
    path = ASSETS / ("%d.txt" % reciter_id)
    path.write_text("\n".join(lines) + "\n")
    return path, len(verses), sum(len(v) for v in found.values())


_local = threading.local()
DB_PATH = DEFAULT_DB


def con_for_thread():
    if not hasattr(_local, "con"):
        _local.con = sqlite3.connect(DB_PATH)
    return _local.con


def write_parity_fixture(engine, audio_dir):
    """app/src/test/resources/silence-parity.txt, for EnglishPausesParityTest."""
    out = ["# tools/build_silence.py pauses() on native/quiet levels; EnglishPausesParityTest. "
           "Per verse: name, hopMs originMs, dB levels, expected pauses."]
    for name in PARITY_VERSES:
        db, hop, origin = engine.levels((audio_dir / (name + ".mp3")).read_bytes())
        out += [name, repr(hop) + " " + repr(origin), " ".join("%.9g" % x for x in db),
                " ".join("%d-%d" % span for span in pauses(db, hop, origin))]
    PARITY_FIXTURE.write_text("\n".join(out) + "\n")


def main():
    global DB_PATH
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--reciter", type=int, action="append", help="reciter id (default: every Murattal reciter)")
    parser.add_argument("--audio", type=Path, help="directory of <slug>_SSSAAA.mp3 everyayah files to read first")
    parser.add_argument("--db", type=Path, default=DEFAULT_DB)
    parser.add_argument("--lib", type=Path, default=DEFAULT_LIB)
    parser.add_argument("--jobs", type=int, default=6)
    parser.add_argument("--parity-fixture", action="store_true",
                        help="only rewrite %s from --audio" % PARITY_FIXTURE.relative_to(ROOT))
    args = parser.parse_args()
    DB_PATH = args.db
    engine = Engine(args.lib)
    if args.parity_fixture:
        if not args.audio:
            parser.error("--parity-fixture reads its verses from --audio")
        write_parity_fixture(engine, args.audio)
        return
    con = sqlite3.connect(args.db)
    # VerseOpening.silenceSkipAllowed: only Murattal skips the quiet.
    reciters = con.execute("select id, slug, name from reciters where style = 'Murattal' order by id").fetchall()
    if args.reciter:
        reciters = [r for r in reciters if r[0] in args.reciter]
    for reciter_id, slug, name in reciters:
        path, verses, spans = build(con, engine, reciter_id, slug, name, args.audio, args.jobs)
        print("%s: %d verses, %d spans -> %s" % (name, verses, spans, path.relative_to(ROOT)), flush=True)


if __name__ == "__main__":
    main()
