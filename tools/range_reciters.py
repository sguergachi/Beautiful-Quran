"""Reciters streamed as byte ranges of public whole-surah recordings.

None of them has per-verse files with matching word timings, so the app plays
each verse as a range of the one surah MP3 (tools/build_verse_index.py) and
their word times are our own alignment of those recordings (tools/reciter_align).
build_db, the index builder and the slice verifier all read this list.
"""

from __future__ import annotations

from dataclasses import dataclass
from pathlib import Path

TIMING_SOURCES = Path(__file__).resolve().parent / "timing_sources"


@dataclass(frozen=True)
class RangeReciter:
    reciter_id: int
    slug: str           # catalogue slug: audio_onsets file name and the app's verse-clip URL path
    name: str
    key: str            # short file prefix in timing_sources/
    source_url: str     # one surah MP3, `{surah:03d}`
    host: str           # credited in-app
    riwaya: str = "hafs"  # the reading recited, and so the text shown (tools/riwaya_text.py)

    @property
    def alignment(self) -> Path:
        return TIMING_SOURCES / f"{self.key}-alignment.json.gz"

    @property
    def index(self) -> Path:
        return TIMING_SOURCES / f"{self.key}-verse-index.json"


QURANICAUDIO = "https://download.quranicaudio.com/quran/{path}/{{surah:03d}}.mp3"

RANGE_RECITERS = (
    RangeReciter(20, "Tawfeek_As-Sawaigh_128kbps", "Tawfeek As-Sawaigh", "tawfeek",
                 "https://cdn.mp3quran.net/audio/tawfeeq-sayegh/r1/{surah:03d}.mp3", "mp3quran.net"),
    # 21-24: the most-listened reciters the app lacked (Assabile listen counts, Nov 2026),
    # in the best complete 44.1 kHz recordings found (QuranicAudio).
    RangeReciter(21, "Saad_Al-Ghamdi_256kbps", "Saad Al-Ghamdi", "ghamdi",
                 QURANICAUDIO.format(path="sa3d_al-ghaamidi/complete"), "quranicaudio.com"),
    RangeReciter(23, "Ahmed_Al-Ajmi_160kbps", "Ahmed Al-Ajmi", "ajmi",
                 QURANICAUDIO.format(path="ahmed_ibn_3ali_al-3ajamy"), "quranicaudio.com"),
    RangeReciter(24, "Fares_Abbad_192kbps", "Fares Abbad", "abbad",
                 QURANICAUDIO.format(path="fares"), "quranicaudio.com"),
    RangeReciter(25, "Ali_Al-Hudhaify_192kbps", "Ali Al-Hudhaify", "hudhaify",
                 QURANICAUDIO.format(path="huthayfi"), "quranicaudio.com"),
    # Naqaa Studio's 2020 murattal. Every complete recording of his (here, mp3quran) is riwayat
    # ad-Duri 'an Abi 'Amr; it is aligned to the app's Hafs text, which has the same words in the
    # same order, some said with other vowels or letters. The reader shows him in ad-Duri's own.
    RangeReciter(26, "Noreen_Siddiq_128kbps", "Noreen Muhammad Siddique", "noreen",
                 QURANICAUDIO.format(path="noreen_siddiq"), "quranicaudio.com", riwaya="duri"),
)

BY_KEY = {r.key: r for r in RANGE_RECITERS}
BY_ID = {r.reciter_id: r for r in RANGE_RECITERS}
