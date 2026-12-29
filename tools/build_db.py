#!/usr/bin/env python3
"""Build the prepackaged quran.db SQLite asset for the Beautiful Quran app.

Sources (all fetched over HTTPS, cached in tools/.cache):
  * quran-json (npm)  — Uthmani Unicode text + Saheeh International translation
                        + surah metadata.  https://github.com/risan/quran-json
  * @kmaslesa/holy-quran-word-by-word-full-data (npm, local parity builds only)
                      — per-word English gloss + transliteration (quran.com data).
  * Quranic Arabic Corpus morphology 0.4
                      — per-word root / lemma / POS (mirrored for unattended fetch).
  * cpfair/quran-align release zip
                      — word-level timing segments for everyayah.com recitations
                        (CC-BY 4.0).  Skipped with --skip-timings (e.g. in a
                        sandbox without GitHub access); the app then falls back
                        to whole-ayah highlighting.
  * Qur'anic Universal Audio v3
                      — repeat-aware Yasser Al-Dosari word timings (CC-BY 4.0),
                        rebased by exact MP3-frame matches onto EveryAyah clips.
  * tools/audio_onsets — generated voice onsets from the streamed everyayah MP3s
                        (only the compact committed measurements are consumed).

  * tools/timing_sources — our own alignments (tools/reciter_align) of every other
                        voice's recordings, repeats included.

Output: data/quran.db (the canonical asset consumed by Android and web builds).
A normal rebuild excludes Quran.com-derived word/QCF fields and preserves the
asset's audio onsets; every voice's timing rows are rebuilt from committed sources.
No Quran.com timings are bundled. ``--qf-snapshots`` builds, privately, the reviewed
copies that app versions from before quran-v81.db download;
``--refresh-qdc-timings`` reproduces legacy inputs for a private corpus audit.

The word segmentation canon is the space-split of the Uthmani text; the WBW
gloss and the timing data are mapped onto it by position and clamped when a
source disagrees (10 known ayahs differ by one word — logged, not fatal).
"""

import argparse
import difflib
from difflib import SequenceMatcher
import gzip
import hashlib
import io
import json
import math
import re
import sqlite3
import sys
import tarfile
import unicodedata
import urllib.request
import zipfile
from pathlib import Path
from statistics import median

ROOT = Path(__file__).resolve().parent.parent
CACHE = Path(__file__).resolve().parent / ".cache"
OUT = ROOT / "data" / "quran.db"
OVERRIDES_DIR = Path(__file__).resolve().parent / "timing_overrides"
# Auto-generated CTC-arbitrated structural repairs (tools/gen_repairs.py). These
# strip qdc alignment artifacts (split/mislabel false-repeats), restore flattened
# re-recitations, and fill dropped words. The override layer after this is local
# reproduction scratch only; CI rejects committed override JSON.
REPAIRS_DIR = Path(__file__).resolve().parent / "timing_repairs"
# Narrow, ear/acoustic-verified verdicts for shapes the sources cannot decide.
# Unlike repairs, these name one operation and cannot replace an ayah row.
CORRECTIONS_DIR = Path(__file__).resolve().parent / "timing_corrections"
# Audio-grounded leading-silence measurements produced by
# tools/detect_audio_onsets.py. The finalizer applies them after every topology
# source so the opening wash always uses the row that actually ships.
AUDIO_ONSETS_DIR = Path(__file__).resolve().parent / "audio_onsets"
# Rows the dual-model forced-alignment audit refused to clear; see
# apply_audit_holds and tools/timing_verdicts/README.md.
AUDIT_HOLDS_FILE = (
    Path(__file__).resolve().parent / "timing_holds" / "audit-held-rows.json"
)
MAX_AUDIO_ONSET_MS = 19_900  # just inside the detector's longest look
# Matching quran-align boundaries are independent witnesses of one per-ayah
# clock translation, so they cluster tightly when the witness is sound. Past a
# quarter second of median disagreement the reference row is broken and no
# translation is trustworthy (the 99th percentile of real rows is 240 ms).
MAX_CLOCK_DISAGREEMENT_MS = 250
# MPEG headers describe the playable frame envelope, while a source word mark
# can include a final fade a few milliseconds beyond decoded PCM. Keep a valid
# clock translation in that narrow case, but never let a duration refresh move
# an ayah wholesale merely because of its final tail.
MAX_REBASE_TAIL_CLIP_MS = 50

QURAN_JSON_TGZ = "https://registry.npmjs.org/quran-json/-/quran-json-3.1.2.tgz"
WBW_TGZ = (
    "https://registry.npmjs.org/@kmaslesa/holy-quran-word-by-word-full-data"
    "/-/holy-quran-word-by-word-full-data-1.0.6.tgz"
)
ALIGN_ZIP = (
    "https://github.com/cpfair/quran-align/releases/download"
    "/release-2016-11-24/quran-align-data-2016-11-24.zip"
)
ALIGN_ZIP_SHA256 = "5eeb045d8a7895208c94d2d7ec243567f8f550728835411527c4ffa1e789c9b7"
# Official QAC morphology 0.4, mirrored for unattended fetch (email gate on
# corpus.quran.com/download). Verbatim copy — do not alter the source file.
QAC_MORPHOLOGY_URL = (
    "https://raw.githubusercontent.com/cltk/arabic_morphology_quranic-corpus"
    "/master/quranic-corpus-morphology-0.4.txt"
)
# The QCF V2 page fonts address their glyphs by position: font QCF2{page} maps
# U+FC41 onward, one codepoint per glyph, to the words of that page in reading
# order. So a word's page is not a label that can be taken from anywhere — it
# selects the font that draws it, and a word carrying page N's codepoints under
# page N+1's label is drawn by the wrong font and comes out as different words
# (or, where N+1's font has no glyph there, as tofu). Quran.com's v4 API is the
# layout the fonts were cut for and reports page, line and codepoint per word
# from one source, so the three cannot drift apart; assert_qcf_v2_runs() checks
# that they haven't. The zonetecde/mushaf-layout mirror used to fill this role
# and broke the invariant on 31 pages (see docs/CHESTERTON.md).
MUSHAF_LAYOUT_PAGE_URL = (
    "https://api.quran.com/api/v4/verses/by_page/{page}?words=true&per_page=50"
    "&word_fields=location,line_number,char_type_name,code_v2,text_uthmani,page_number"
)
QCF_V2_FIRST_CODEPOINT = 0xFC41

# id, everyayah slug (audio dir + timing file key), display name, style
YASSER_RECITER_ID = 9
YASSER_SLUG = "Yasser_Ad-Dussary_128kbps"
# Range-sourced reciters (tools/range_reciters.py: Tawfeek As-Sawaigh and five more) are
# not on EveryAyah in usable quality. The app streams each verse as a byte range of a public
# whole-surah MP3 (tools/build_verse_index.py), and their word times come from our own
# alignment of those recordings (tools/reciter_align).
sys.path.insert(0, str(Path(__file__).resolve().parent))
from range_reciters import BY_ID as RANGE_BY_ID, RANGE_RECITERS  # noqa: E402
import riwaya_text  # noqa: E402

# EveryAyah voices whose word times are our own alignment of the exact clips streamed
# (tools/reciter_align `join`, then load_clip_alignment_timings). Maher has no published
# word times at all; six had only quran-align's, which says every verse once and so never
# showed a repeat; and six had Quran.com's, which may not be bundled and were downloaded by
# the app at run time. id -> (slug, display name, style, committed artifact).
CLIP_ALIGNED_RECITERS = {
    1: ("Alafasy_128kbps", "Mishary Rashid Alafasy", "Murattal", "alafasy-alignment.json.gz"),
    2: ("Husary_64kbps", "Mahmoud Khalil Al-Husary", "Murattal", "husary-alignment.json.gz"),
    3: ("Abdul_Basit_Murattal_64kbps", "AbdulBaset AbdulSamad", "Murattal", "abdul-basit-alignment.json.gz"),
    4: ("Minshawy_Murattal_128kbps", "Mohamed Siddiq El-Minshawi", "Murattal", "minshawi-alignment.json.gz"),
    5: ("Abdurrahmaan_As-Sudais_192kbps", "Abdurrahman As-Sudais", "Murattal", "sudais-alignment.json.gz"),
    7: ("Hani_Rifai_192kbps", "Hani Ar-Rifai", "Murattal", "hani-alignment.json.gz"),
    6: ("Saood_ash-Shuraym_128kbps", "Saud Ash-Shuraym", "Murattal", "shuraym-alignment.json.gz"),
    14: ("Abu_Bakr_Ash-Shaatree_128kbps", "Abu Bakr Al-Shatri", "Murattal", "shatri-alignment.json.gz"),
    16: ("Abdul_Basit_Mujawwad_128kbps", "AbdulBaset AbdulSamad", "Mujawwad",
         "abdul-basit-mujawwad-alignment.json.gz"),
    17: ("Husary_Muallim_128kbps", "Mahmoud Khalil Al-Husary", "Muallim", "husary-muallim-alignment.json.gz"),
    18: ("Minshawy_Mujawwad_192kbps", "Mohamed Siddiq El-Minshawi", "Mujawwad",
         "minshawi-mujawwad-alignment.json.gz"),
    19: ("Mohammad_al_Tablaway_128kbps", "Mohammad Mahmoud Al-Tablawi", "Mujawwad", "tablawi-alignment.json.gz"),
    22: ("MaherAlMuaiqly128kbps", "Maher Al-Muaiqly", "Murattal", "muaiqly-alignment.json.gz"),
}
# Rebuilt from committed artifacts on every full build, never kept from a preserved DB.
OWN_ALIGNMENT_IDS = (*(r.reciter_id for r in RANGE_RECITERS), *CLIP_ALIGNED_RECITERS)
RECITERS = sorted([
    (YASSER_RECITER_ID, YASSER_SLUG, "Yasser Al-Dosari", "Murattal"),
    *((r.reciter_id, r.slug, r.name, "Murattal") for r in RANGE_RECITERS),
    *((rid, slug, name, style) for rid, (slug, name, style, _) in CLIP_ALIGNED_RECITERS.items()),
])

# Every other voice recites Hafs.
RECITER_RIWAYA = {r.reciter_id: r.riwaya for r in RANGE_RECITERS}

YASSER_QUA_URL = (
    "https://github.com/Wider-Community/quranic-universal-audio/releases/download"
    "/v3.0.0/yasser_al_dosari_archive.zip"
)
YASSER_QUA_SHA256 = "02d269a409cb1cb2ddf5c1cdd0f5e8919cafb3e8f1386679aabb3acf27c0880a"
YASSER_CLOCK_FILE = (
    Path(__file__).resolve().parent / "timing_sources" / "yasser-everyayah-clock.json"
)
YASSER_SUPPLEMENTS = {
    (1, 1): [[1, 282, 764], [2, 764, 1428], [3, 1428, 2353], [4, 2353, 3017]],
    (39, 47): [
        [1, 200, 670], [2, 670, 1300], [3, 1300, 2230], [4, 2230, 2870],
        [5, 2870, 3190], [6, 3190, 3380], [7, 3380, 4020], [8, 4020, 5160],
        [9, 5160, 6110], [10, 6110, 6760], [11, 6760, 7550], [12, 7550, 8240],
        [11, 8240, 9010], [12, 9010, 9470], [13, 9470, 10340],
        [14, 10340, 11790], [15, 11790, 12600], [16, 12600, 13070],
        [17, 13070, 14300], [18, 14300, 14950], [19, 14950, 15720],
        [20, 15720, 16010], [21, 16010, 16680], [22, 16680, 17030],
        [23, 17030, 17320], [24, 17320, 18190], [25, 18190, 19464],
    ],
    (39, 50): [
        [1, 130, 470], [2, 470, 1050], [3, 1050, 1860], [4, 1860, 2680],
        [5, 2680, 3460], [6, 3460, 4940], [7, 4940, 5560], [8, 5560, 6440],
        [9, 6440, 6800], [10, 6800, 7490], [11, 7490, 8390],
    ],
    (50, 21): [
        [1, 80, 3727], [2, 3727, 4288], [3, 4288, 5881],
        [4, 5881, 6743], [5, 6743, 10440], [6, 10440, 12243],
    ],
    (92, 16): [[1, 110, 924], [2, 924, 1668], [3, 1668, 2592]],
}
BASMALAH_WORDS = 4  # words in bismillah, prefixed to audio of every first ayah

# quran.com's `qdc` audio API serves segment data that PRESERVES repeats: when a
# reciter re-recites a phrase, later segments point back at an earlier word index
# (the reader renders these as a second, orange fade). quran-align cannot express
# this (one monotonic span per word), so local QDC audit candidates may take
# timings from quran.com instead. The audio is the same everyayah recording we stream, so
# the per-verse windows line up; we rebase each verse's gapless-file offsets to
# ayah-relative ms. Map: our reciter id -> quran.com recitation id.
# None of this is bundled: the voices ship with our own alignment (CLIP_ALIGNED_RECITERS).
# It feeds the private copies that earlier app versions still download, and comparisons.
QDC_URL = (
    "https://api.quran.com/api/qdc/audio/reciters/{rid}"
    "/audio_files?chapter_number={ch}&segments=true"
)
QDC_REPEAT_RECITERS = {
    1: 7,  # Mishary Alafasy (murattal)
    2: 6,  # Mahmoud Khalil Al-Husary (murattal)
    3: 2,  # AbdulBaset AbdulSamad (murattal)
    4: 9,  # Mohamed Siddiq El-Minshawi (murattal)
    5: 3,  # Abdurrahman As-Sudais
    7: 5,  # Hani ar-Rifai (murattal)
    # Saud Ash-Shuraym (qdc 10) is one-pass on quran.com too — no repeats to add:
    # his come from our own alignment (CLIP_ALIGNED_RECITERS).
}

# The qdc endpoint is live rather than versioned. Lock the accepted assembled
# payloads so a rebuild can never silently change the corpus under our rules.
QDC_SOURCE_SHA256 = {
    2: "1893d19fcf91d60ee0011b22855bd4d232acdafb06fc3520a87836f16fb0237a",
    3: "cef161c719204cb5a571631e9af68fb2eb121fb77abe9b196a774bc0882afd6e",
    5: "aac71cabf2c73163d7793d71edc7e6adcc9acf840a0b7c7a2c80feb56ca4d79c",
    6: "cf085127574416c1224a7178775486eb28d0d169d2261530eeaca4e84d7d4e07",
    7: "f6249a65b9c0aeedb99a5ae8594d415d77828265f8085b4a7392d7036fb1a36e",
    9: "692f055e3898784da093f948dd765b25403cfdd021f555d00b4d5c19d4b96562",
}

# Authenticated Content Sync is a separate reviewed source profile. These pins
# never replace the legacy locks: both inputs remain reproducible for audits.
QF_SOURCE_SHA256 = {
    2: "1893d19fcf91d60ee0011b22855bd4d232acdafb06fc3520a87836f16fb0237a",
    3: "cef161c719204cb5a571631e9af68fb2eb121fb77abe9b196a774bc0882afd6e",
    5: "aac71cabf2c73163d7793d71edc7e6adcc9acf840a0b7c7a2c80feb56ca4d79c",
    6: "60b81b993afbdc60843de545a0c148bf5d885d93bc5b8b5bbb03b8b68f7f6656",
    7: "ee3d429dbdd9ab80e2310e9bf770cf7b7f4cbdc6cfe2a90257ef6072fa4010c0",
    9: "a145f59301feca42b727d43456368e1c7f2f87465325dd4104c863060c7eaeb2",
}
# Pin the latest accepted private generation so refreshes retain earlier runtime repairs.
QF_TIMING_BASELINE_SHA256 = "1d4fc496babe533ad28f5a8f46fd328e0b24588f25d85427949d18ddd530f673"
QF_VERDICTS_FILE = ROOT / "tools/timing_verdicts/qf-source-transition.json"
# What the asset said while six voices came from the app's runtime cache (up to quran-v80).
QF_RUNTIME_DELIVERY = "authenticated Content Sync runtime cache; no bundled QF timings"
QF_DELIVERY = "none: no Quran.com timings are bundled or downloaded"


def load_qf_timings(snapshots_dir, qf_id):
    """Read one authenticated snapshot, preserving and pinning every occurrence."""
    from qf_timing_parity import snapshot_rows, source_hash

    rows = snapshot_rows(
        json.loads((snapshots_dir / f"snapshot-{qf_id}.json").read_text()), qf_id
    )
    digest = source_hash(rows)
    if digest != QF_SOURCE_SHA256[qf_id]:
        raise SystemExit(
            f"authenticated QF reciter {qf_id} changed: {digest}; "
            "review the full source and canonical delta before updating its lock"
        )
    return {tuple(map(int, key.split(":"))): row for key, row in rows.items()}


def retire_authenticated_edit(edit, row, source_profile):
    """Retire an obsolete edit only on its exact acoustically-reviewed QF input."""
    if source_profile not in ("legacy", "authenticated"):
        raise ValueError(f"unknown timing source profile {source_profile!r}")
    retirement = edit.get("authenticatedRetirement")
    if source_profile != "authenticated" or retirement is None:
        return False
    digest = hashlib.sha256(json.dumps(row, separators=(",", ":")).encode()).hexdigest()
    if (digest != retirement.get("inputSegmentsSha256") or
            not retirement.get("evidence")):
        raise ValueError("authenticated correction retirement input/evidence is stale")
    return True


def verify_source(path, expected_sha256, label):
    """Refuse silent upstream drift in timing inputs."""
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    if digest != expected_sha256:
        raise SystemExit(
            f"{label} changed: expected sha256 {expected_sha256}, got {digest}. "
            "Audit the full corpus before updating the source lock."
        )


def fetch(url: str, name: str) -> Path:
    CACHE.mkdir(parents=True, exist_ok=True)
    dest = CACHE / name
    if dest.exists() and dest.stat().st_size > 0:
        return dest
    print(f"  downloading {url}")
    req = urllib.request.Request(url, headers={"User-Agent": "beautiful-quran-build/1.0"})
    # Download to a tmp file and rename: an interrupted download must never
    # leave a partial file that the cache check above would serve on rerun.
    tmp = dest.with_suffix(dest.suffix + ".tmp")
    with urllib.request.urlopen(req, timeout=120) as r, open(tmp, "wb") as f:
        f.write(r.read())
    tmp.replace(dest)
    return dest


def fetch_text(url: str, name: str) -> str:
    path = fetch(url, name)
    return path.read_text(encoding="utf-8")


def read_tar_member(tgz: Path, member: str) -> bytes:
    with tarfile.open(tgz) as tf:
        f = tf.extractfile(member)
        assert f is not None, f"{member} missing from {tgz.name}"
        return f.read()


def normalize_text(s: str) -> str:
    return s.replace(" ", " ").replace(" ", " ").strip()


def official_spelling(s: str) -> str:
    """quran-json's words, spelled as the King Fahd Complex spells them.

    The Hafs face is drawn for the Complex's own text, and quran-json departs
    from it in two ways the face cannot absorb:

    * It seats a dagger alef on a tatweel wherever it meets a shadda or a maddah
      (1,117 words). After a letter that does not join there is nothing to
      lengthen, so the stroke hangs off the next letter and reads as a broken
      connection (2:72 فَٱدَّـٰرَ); elsewhere the alef lands past the end of the
      word (جَنَّـٰتٖ) or inside the fatha (وَإِيَّـٰيَ). The face opens the room
      itself when the tatweel is not there.
    * The imālah dot of 11:41 is U+065C, which the face draws as a full-size
      disc in a dotted ring. The Complex writes U+06EA."""
    return s.replace("\u0640\u0670", "\u0670").replace("\u065c", "\u06ea")


# quran-json breaks one word of 2:72 in two and leaves its hamza without a sukun.
# Every print and the Complex's text hold it as one.
WORD_2_72 = (
    "\u0641\u064e\u0671\u062f\u0651\u064e\u0670\u0631\u064e \u0670\u0654\u062a\u064f\u0645\u06e1",
    "\u0641\u064e\u0671\u062f\u0651\u064e\u0670\u0631\u064e\u0670\u0621\u06e1\u062a\u064f\u0645\u06e1",  # فَٱدَّٰرَٰءۡتُمۡ
)
WORDS_IN_2_72 = 10


def one_word_2_72(key, segments, n_words):
    """Times of 2:72 taken when its word 4 was still two words, on today's numbering.

    Our alignments were made against the split text. The two halves' spans become
    the word's one span and every later word moves down by one; nothing else about
    the times changes. Rows already on today's numbering come back as they are."""
    if (key != (2, 72) or n_words != WORDS_IN_2_72
            or all(pos <= WORDS_IN_2_72 for pos, _start, _end in segments)):
        return segments
    joined = []
    for pos, start, end in segments:
        if pos == 5 and joined and joined[-1][0] == 4:
            joined[-1][2] = end
        else:
            joined.append([pos - (pos > 4), start, end])
    return joined


# quran-json's chapter names, where the hamza is wrong: إبراهيم and الإنسان open
# on a pronounced one; الانفطار and الانشقاق are verbal nouns that open on a wasl.
SURAH_NAME_SPELLING = {
    14: ("ابراهيم", "إبراهيم"),
    76: ("الانسان", "الإنسان"),
    82: ("الإنفطار", "الانفطار"),
    84: ("الإنشقاق", "الانشقاق"),
}


def surah_name(surah: int, name: str) -> str:
    source, spelled = SURAH_NAME_SPELLING.get(surah, (name, name))
    assert name == source, f"surah {surah} name changed upstream: {name}"
    return spelled


def normalize_for_alignment(s: str) -> str:
    out = []
    char_map = {"ٱ": "ا", "أ": "ا", "إ": "ا", "آ": "ا", "ى": "ي"}
    for ch in unicodedata.normalize("NFKD", s):
        if unicodedata.category(ch).startswith("M"):
            continue
        if ch == "ـ":
            continue
        ch = char_map.get(ch, ch)
        if "\u0621" <= ch <= "\u064a":
            out.append(ch)
    return "".join(out)


def load_text_and_meta(tgz: Path, split_2_72=False):
    """`split_2_72` keeps that verse at the 11 words older app versions hold it in."""
    surahs, ayahs = [], {}
    for s in range(1, 115):
        ch = json.loads(read_tar_member(tgz, f"package/dist/chapters/en/{s}.json"))
        surahs.append(
            (
                s,
                surah_name(s, ch["name"]),
                ch["transliteration"],
                ch["translation"],
                ch["type"],
                ch["total_verses"],
            )
        )
        for v in ch["verses"]:
            ayahs[(s, v["id"])] = (official_spelling(normalize_text(v["text"])), v["translation"])
    if not split_2_72:
        text, translation = ayahs[2, 72]
        assert text.count(WORD_2_72[0]) == 1, "quran-json's 2:72 changed"
        ayahs[2, 72] = (text.replace(*WORD_2_72), translation)
    return surahs, ayahs


def load_wbw(tgz: Path):
    """verse_key -> list of (gloss, transliteration) ordered by word position."""
    pages = json.loads(read_tar_member(tgz, "package/data.json"))
    out = {}
    page_of = {}
    for page in pages:
        pnum = page["page"]
        for ay in page["ayahs"]:
            for w in ay["words"]:
                if w["char_type_name"] != "word":
                    continue
                sk, ak = w["parentAyahVerseKey"].split(":")
                key = (int(sk), int(ak))
                # Upstream glosses sometimes carry a trailing space (e.g. 4:152
                # "those "), which becomes a visible double gap when English-only
                # joins words with a space. Normalize like Arabic text.
                out.setdefault(key, []).append(
                    (
                        normalize_text(w.get("translation", {}).get("text") or ""),
                        normalize_text(w.get("transliteration", {}).get("text") or ""),
                    )
                )
                if key not in page_of:
                    page_of[key] = pnum
    return out, page_of


def load_qcf_v2_layout():
    """Return {(surah, ayah): [(word, glyph, page, line), ...]} for the Madani
    Mushaf layout the QCF V2 page fonts were cut for. Some visual words
    intentionally cover multiple canonical timing words; they are aligned later
    per ayah.

    The ayah circle is its own word to the API ("end"); it carries no position
    of its own, so its codepoint is folded onto the word it follows — which is
    how the fonts lay it out and how qcf_v2 stores it."""
    out = {}
    seen = set()
    for page in range(1, 605):
        raw = fetch_text(MUSHAF_LAYOUT_PAGE_URL.format(page=page), f"mushaf-page-qdc-{page:03d}.json")
        data = json.loads(raw)
        for verse in data.get("verses", []):
            previous = None
            for word in verse.get("words", []):
                glyph = normalize_text(word.get("code_v2") or "")
                if not glyph:
                    continue
                # A verse that straddles a page break is returned by both of the
                # pages it touches; the word's own page_number is the one that
                # counts, so take each word once, from whichever page listed it
                # first.
                if word.get("char_type_name") == "end":
                    if previous is not None:
                        key, index = previous
                        text, mark, mark_page, mark_line = out[key][index]
                        out[key][index] = (text, f"{mark} {glyph}", mark_page, mark_line)
                    continue
                location = word.get("location", "")
                parts = location.split(":")
                if len(parts) != 3:
                    continue
                if location in seen:
                    previous = None
                    continue
                seen.add(location)
                key = (int(parts[0]), int(parts[1]))
                out.setdefault(key, []).append(
                    (
                        normalize_text(word.get("text_uthmani") or ""),
                        glyph,
                        int(word.get("page_number") or 0),
                        int(word.get("line_number") or 0),
                    )
                )
                previous = (key, len(out[key]) - 1)
    return out


def assert_qcf_v2_runs(layout):
    """Fail the build unless every page's glyphs are the font's own run.

    Font QCF2{page} maps U+FC41, U+FC42, ... to that page's words in reading
    order and nothing else, so the codepoints of a page, read in order, must be
    exactly that contiguous run. When they are not, some word is labelled with a
    page whose font cannot draw it: the leaf renders another page's words, or
    tofu. This is the one invariant that ties the layout to the fonts we ship,
    and it is cheap — check it rather than trust the source."""
    pages = {}
    for (surah, ayah), entries in layout.items():
        for position, (_text, glyph, page, _line) in enumerate(entries, start=1):
            pages.setdefault(page, []).append((surah, ayah, position, glyph))
    broken = []
    for page in sorted(pages):
        codes = [
            ord(ch)
            for _s, _a, _p, glyph in sorted(pages[page])
            for ch in glyph
            if not ch.isspace()
        ]
        expected = list(range(QCF_V2_FIRST_CODEPOINT, QCF_V2_FIRST_CODEPOINT + len(codes)))
        if codes == expected:
            continue
        at = next(
            (i for i, (got, want) in enumerate(zip(codes, expected)) if got != want),
            min(len(codes), len(expected)),
        )
        broken.append(
            f"page {page}: glyph {at} is U+{codes[at]:04X}, "
            f"expected U+{expected[at]:04X} ({len(codes)} glyphs)"
        )
    missing = [page for page in range(1, 605) if page not in pages]
    if missing:
        broken.insert(
            0,
            f"{len(missing)} page(s) carry no glyphs at all, from page {missing[0]}"
            " — the source is empty or its shape changed",
        )
    if broken:
        raise SystemExit(
            "QCF V2 layout does not match the page fonts:\n  "
            + "\n  ".join(broken)
        )


def align_qcf_words(arabic_words, qcf_words, surah, ayah):
    aligned = {}
    canonical_norms = [normalize_for_alignment(w) for w in arabic_words]
    qcf_norms = [normalize_for_alignment(w[0]) for w in qcf_words]
    canonical_index = 0
    qcf_index = 0

    def loosely_equal(a, b):
        # The API's own spelling writes the hamza of 2:72 as a mark, ours as a letter.
        a, b = (x.replace("ي", "ا").replace("ء", "") for x in (a, b))
        return a == b

    while canonical_index < len(canonical_norms) and qcf_index < len(qcf_words):
        start = canonical_index
        glyphs = []
        page = qcf_words[qcf_index][2]
        line = qcf_words[qcf_index][3]
        combined_canonical = ""
        combined_qcf = ""
        while True:
            if not combined_canonical and canonical_index < len(canonical_norms):
                combined_canonical += canonical_norms[canonical_index]
                canonical_index += 1
            if not combined_qcf and qcf_index < len(qcf_words):
                glyphs.append(qcf_words[qcf_index][1])
                combined_qcf += qcf_norms[qcf_index]
                qcf_index += 1
            if combined_canonical and combined_qcf and loosely_equal(combined_canonical, combined_qcf):
                break
            if canonical_index >= len(canonical_norms) and qcf_index >= len(qcf_words):
                break
            if len(combined_canonical) <= len(combined_qcf) and canonical_index < len(canonical_norms):
                combined_canonical += canonical_norms[canonical_index]
                canonical_index += 1
            elif qcf_index < len(qcf_words):
                glyphs.append(qcf_words[qcf_index][1])
                combined_qcf += qcf_norms[qcf_index]
                qcf_index += 1
            else:
                combined_canonical += canonical_norms[canonical_index]
                canonical_index += 1
        if not loosely_equal(combined_canonical, combined_qcf):
            raise ValueError(
                f"cannot align qcf v2 word {surah}:{ayah}: "
                f"canonical {combined_canonical!r}, qcf {combined_qcf!r}"
            )
        aligned[start + 1] = (" ".join(glyphs), page, line, canonical_index)
    if canonical_index != len(canonical_norms) or qcf_index != len(qcf_words):
        raise ValueError(
            f"qcf v2 alignment ended early for {surah}:{ayah}: "
            f"canonical {canonical_index}/{len(canonical_norms)}, "
            f"qcf {qcf_index}/{len(qcf_words)}"
        )
    return aligned


def parse_alignment_payload(payload: str):
    """Decode quran-align JSON, including its known Sudais release artifact.

    That locked release prepends one ``Crashed Command ...`` diagnostic line
    to Sudais' otherwise complete JSON array.  Accept only that narrow shape;
    every other malformed payload remains a hard parse failure for the file.
    """
    try:
        return json.loads(payload)
    except json.JSONDecodeError:
        marker = "\n[{"
        start = payload.find(marker)
        prefix = payload[:start].strip() if start >= 0 else ""
        if (
            start < 0
            or not prefix.startswith("Crashed Command ")
            or "\n" in prefix
        ):
            raise
        return json.loads(payload[start + 1:])


def load_timings(zip_path: Path, slug: str):
    """Return {(surah, ayah): [[word_idx0, start_ms, end_ms], ...]} for a reciter,
    or None if no parseable timing file exists (the reciter then ships without
    word highlighting rather than failing the whole build)."""
    with zipfile.ZipFile(zip_path) as zf:
        cand = [
            n
            for n in zf.namelist()
            if slug.lower() in n.lower()
            and n.endswith(".json")
            and not n.startswith("__MACOSX")
            and not n.rsplit("/", 1)[-1].startswith("._")
        ]
        if not cand:
            print(f"  !! no timing file for {slug}; zip contains: {zf.namelist()}", flush=True)
            return None
        # Prefer an exact "<slug>.json" basename over looser matches.
        cand.sort(key=lambda n: (n.rsplit("/", 1)[-1].lower() != f"{slug.lower()}.json", len(n)))
        raw = None
        for name in cand:
            payload = zf.read(name).decode("utf-8-sig", errors="replace")
            try:
                raw = parse_alignment_payload(payload)
                break
            except json.JSONDecodeError as e:
                info = zf.getinfo(name)
                print(
                    f"  !! cannot parse {name} ({info.file_size} bytes): {e}; "
                    f"head: {payload[:80]!r}",
                    flush=True,
                )
        if raw is None:
            return None
    out = {}
    entries = raw if isinstance(raw, list) else raw.get("data", [])
    for e in entries:
        segs = []
        for seg in e.get("segments", []):
            # quran-align format: [word_start_idx, word_end_idx, start_ms, end_ms]
            if len(seg) >= 4:
                start_idx, _end_idx, start_ms, end_ms = seg[0], seg[1], seg[2], seg[3]
            else:  # defensive: [idx, start, end]
                start_idx, start_ms, end_ms = seg[0], seg[1], seg[2]
            segs.append([int(start_idx), int(start_ms), int(end_ms)])
        out[(int(e["surah"]), int(e["ayah"]))] = segs
    return out


def load_qdc_timings(qdc_id: int):
    """Fetch quran.com qdc segments for all 114 surahs and return
    {(surah, ayah): [[word_pos, start_ms, end_ms], ...]} with times rebased to
    ayah-relative ms and repeated words preserved (word_pos may go backward).
    The assembled result is cached so a rebuild needs no network."""
    cache = CACHE / f"qdc_{qdc_id}.json"
    if cache.exists() and cache.stat().st_size > 0:
        verify_source(cache, QDC_SOURCE_SHA256[qdc_id], f"qdc reciter {qdc_id}")
        raw = json.loads(cache.read_text(encoding="utf-8"))
        return {tuple(int(x) for x in k.split(":")): v for k, v in raw.items()}
    out = {}
    for ch in range(1, 115):
        path = fetch(QDC_URL.format(rid=qdc_id, ch=ch), f"qdc_{qdc_id}_ch{ch}.json")
        data = json.loads(path.read_text(encoding="utf-8"))
        afs = data.get("audio_files") or []
        if not afs:
            continue
        for vt in afs[0].get("verse_timings", []):
            s, a = (int(x) for x in vt["verse_key"].split(":"))
            base = vt["timestamp_from"]
            segs = [
                [int(seg[0]), int(seg[1]) - base, int(seg[2]) - base]
                for seg in (vt.get("segments") or [])
                if len(seg) >= 3
            ]
            if segs:
                out[(s, a)] = segs
    CACHE.mkdir(parents=True, exist_ok=True)
    cache.write_text(
        json.dumps({f"{s}:{a}": v for (s, a), v in out.items()}, separators=(",", ":")),
        encoding="utf-8",
    )
    verify_source(cache, QDC_SOURCE_SHA256[qdc_id], f"qdc reciter {qdc_id}")
    # clean up the per-chapter files now that they're assembled
    for ch in range(1, 115):
        (CACHE / f"qdc_{qdc_id}_ch{ch}.json").unlink(missing_ok=True)
    return out


# TimingEngine V1.5 treats qdc as repeat topology, not truth by consensus.
# Preserve every backtrack unless one local shape positively identifies aligner
# noise: a dwarfed split, a jump that retreats, a disconnected label, or labels
# that exactly occupy a missing first-pass gap. Detailed evidence and corpus
# examples live in docs/REPEAT_HIGHLIGHTING.md; each rule has a patch case.
QDC_SPLIT_MERGE_GAP_MS = 150  # a sliver sits flush against its word (0–50 ms)
QDC_SPLIT_FRAGMENT_MS = 200  # shorter than this, a same-position span is always
#                              a sub-word fragment, not a second utterance
QDC_SPLIT_FRAGMENT_CEIL_MS = 700  # in [FRAGMENT_MS, CEIL) it is a fragment only
#                                   when dwarfed by its neighbour (see ratio).
#                                   Real peers are comparable (Hani 4:4 =
#                                   1710+1120); a 500–700 ms tail dwarfed by a
#                                   long body is still a split (Alafasy 4:171
#                                   إِلَىٰ = 1600+600), not a second utterance.
QDC_SPLIT_FRAGMENT_RATIO = 0.40  # shorter/longer below this = a split fragment,
#                                  not a peer utterance
# qdc tiles gaplessly, so when a reciter stops and goes back it stamps the NEXT
# word's index on the instant of the rewind: a first-pass label shorter than
# any spoken word, immediately followed by the rewind (Hani 21:63 فَسۡـَٔلُوهُمۡ
# ×2 reads 6,[7 for 60 ms],6,7). The reader then flashed إِن and washed it
# orange as part of a phrase re-say that was never recited. Same physical
# floor as a same-position fragment. On the v62 corpus the rule changed 39 rows
# across five reciters and Arabic XLSR and MMS/uroman forced alignment preferred
# the cleaned row on every one (tools/timing_verdicts/qdc-rewind-onset-class.json).
QDC_REWIND_ONSET_MS = QDC_SPLIT_FRAGMENT_MS

# CTC restore requires a pause this long to emit a same-word repeat
# (timing_repairs/README.md "repeat-vs-split invariant"). Committed restore
# files still invent flush pairs; apply-time collapse is the safety net,
# same idea as span-protect.
CTC_REPEAT_MIN_PAUSE_MS = 300
# MMS/uroman prefers the invented flush pair on these rows. Arabic XLSR is
# the model that invented the split, so it is not allowed to keep one.
# Reciter id, surah, ayah. MMS 2026-08-18 against everyayah audio.
FLUSH_RESTORE_KEEP_INVENTED = frozenset({
    (1, 7, 39), (1, 7, 158), (1, 13, 25), (1, 23, 50), (1, 25, 9),
    (1, 34, 6), (1, 66, 12),
    (5, 5, 45), (5, 9, 33), (5, 10, 6), (5, 10, 57), (5, 34, 36),
    (5, 39, 54), (5, 45, 18),
    (7, 18, 20), (7, 89, 16),
})

# Peer protection restores a same-position pair only while an independent
# witness still allows it to be two utterances. Quran-align is monotonic, so it
# cannot show the repeat itself, but it does say where the word BEGINS, and it
# was aligned against the very MP3 we stream. When it agrees with qdc's first
# occurrence it corroborates the pair (Hani 4:4 lands within 30 ms); when it
# instead puts the onset a full inter-utterance pause later, qdc's first
# occurrence is the PREVIOUS word's tail, mislabelled — a false lead, not a
# re-say. Measured over the corpus the two shapes are cleanly bimodal: 310
# pairs agree within 150 ms, 208 disagree by 430 ms or more, and only 15 land
# in between. See docs/REPEAT_HIGHLIGHTING.md "False same-position lead".
PEER_ONSET_CORROBORATION_MS = CTC_REPEAT_MIN_PAUSE_MS

QDC_SPIKE_JUMP = 3  # a forward jump this large that instantly retreats is noise
# Positions in a backtrack run within this distance count as one contiguous
# span-repeat (allows one dropped word inside a real re-say, e.g. 9,10,12,13).
QDC_SPAN_CONNECT_GAP = 2


def _repeat_signature(segs):
    """Positions revisited after their row's high-water mark."""
    repeats = []
    high_water = 0
    for pos, _, _ in segs:
        if pos <= high_water:
            repeats.append(pos)
        high_water = max(high_water, pos)
    return repeats


def _covers_all_words(segs, n_words):
    return bool(segs) and {seg[0] for seg in segs} == set(range(1, n_words + 1))


def _position_components(positions, gap=QDC_SPAN_CONNECT_GAP):
    """Connected components of word positions under |a−b| ≤ gap adjacency."""
    uniq = sorted(set(positions))
    if not uniq:
        return []
    comps = []
    cur = {uniq[0]}
    for p in uniq[1:]:
        if p <= max(cur) + gap:
            cur.add(p)
        else:
            comps.append(cur)
            cur = {p}
    comps.append(cur)
    return comps


def _dephantom_noncontiguous_run(run_segs, stats):
    """Within one time-contiguous backtrack run, keep the component nearest the
    high water and relabel orphan components onto it.

    A real span-repeat is a near-contiguous block of positions (allowing one
    dropped word). An early isolated index in the same run is a mislabel of the
    real chain's onset — relabel it to the next kept segment so the time stays
    on the word being said (not folded into the previous first-pass word).
    Single-position runs (same-word re-say) are left alone.
    """
    if len(run_segs) <= 1:
        return run_segs
    positions = [s[0] for s in run_segs]
    comps = _position_components(positions)
    if len(comps) <= 1:
        return run_segs
    def score(c):
        return sum(1 for p in positions if p in c)
    # Prefer the component nearest high water: real re-says restart near where
    # the reciter left off; phantoms jump to early function words.
    keep = max(comps, key=lambda c: (max(c), score(c)))
    out = []
    for pos, start, end in run_segs:
        if pos in keep:
            out.append([pos, start, end])
            continue
        stats["noncontiguous_orphans"] += 1
        later = [s for s in run_segs if s[0] in keep and s[1] >= start]
        earlier = [s for s in run_segs if s[0] in keep and s[1] < start]
        if later:
            out.append([later[0][0], start, end])
        elif earlier:
            out.append([earlier[-1][0], start, end])
        # else drop (no kept peer — should not happen)
    if not out:
        return run_segs
    return _merge_adjacent_same_pos(out)


def _map_run_onto_gap(run, gap):
    """Assign backtrack-run segments onto skipped first-pass positions in order."""
    if len(gap) == 1:
        g = gap[0]
        return [[g, s, e] for _, s, e in run]
    out = []
    for i, (_, s, e) in enumerate(run):
        out.append([gap[i] if i < len(gap) else gap[-1], s, e])
    return out


def _merge_adjacent_same_pos(segs):
    if not segs:
        return segs
    merged = [list(segs[0])]
    for pos, start, end in segs[1:]:
        if pos == merged[-1][0] and start <= merged[-1][2] + QDC_SPLIT_MERGE_GAP_MS:
            merged[-1][2] = max(merged[-1][2], end)
        else:
            merged.append([pos, start, end])
    return merged


def adjudicate_backtrack_runs(segs, stats):
    """Apply the two structural laws local to each backtrack run.

    A re-say is one near-contiguous component. Disconnected labels are mapped
    onto that component. A run followed by a skipped first-pass gap owns that
    gap rather than an earlier word. Neither law requires a genuine re-say to
    revisit the previous high-water tip.
    """
    if not segs:
        return segs, False
    out = []
    running_max = -1
    i = 0
    changed = False
    present = {seg[0] for seg in segs}
    while i < len(segs):
        pos, start, end = segs[i]
        if running_max >= 0 and pos > running_max + 1:
            j = i + 1
            while j < len(segs) and segs[j][0] == pos:
                j += 1
            gap = list(range(running_max + 1, pos))
            # A duplicated destination exactly covers words absent everywhere
            # else in the row: the labels slid forward across the gap. A true
            # repeat may also follow a jump, but its skipped word reappears.
            if j - i == len(gap) + 1 and not present.intersection(gap):
                out.extend(
                    [replacement, segs[k][1], segs[k][2]]
                    for replacement, k in zip([*gap, pos], range(i, j))
                )
                stats["gap_phantoms"] = stats.get("gap_phantoms", 0) + 1
                running_max = pos
                changed = True
                i = j
                continue
        if running_max >= 0 and pos <= running_max:
            j = i
            while j < len(segs) and segs[j][0] <= running_max:
                j += 1
            run = segs[i:j]
            fixed = _dephantom_noncontiguous_run(run, stats)
            changed |= [s[0] for s in fixed] != [s[0] for s in run]
            next_pos = segs[j][0] if j < len(segs) else None
            run_max = max(s[0] for s in fixed)
            if (
                next_pos is not None
                and next_pos > running_max + 1
                and run_max < running_max
            ):
                gap = list(range(running_max + 1, next_pos))
                mapped = _merge_adjacent_same_pos(_map_run_onto_gap(fixed, gap))
                out.extend(mapped)
                running_max = max(running_max, max(seg[0] for seg in mapped))
                present.update(seg[0] for seg in mapped)
                stats["gap_phantoms"] = stats.get("gap_phantoms", 0) + 1
                changed = True
            else:
                out.extend(fixed)
            i = j
            continue
        out.append([pos, start, end])
        running_max = max(running_max, pos)
        i += 1
    return out, changed


def multi_position_span_repeat(segs):
    """True if any backtrack run covers two or more distinct word positions.

    Matches the generator's span-repeat protection invariant (see
    tools/timing_repairs/README.md): a multi-word re-cover must not be erased.
    """
    if not segs:
        return False
    running_max = -1
    i = 0
    while i < len(segs):
        pos = segs[i][0]
        if running_max >= 0 and pos <= running_max:
            j = i
            seen = set()
            while j < len(segs) and segs[j][0] <= running_max:
                seen.add(segs[j][0])
                j += 1
            if len(seen) >= 2:
                return True
            i = j
            continue
        running_max = max(running_max, pos)
        i += 1
    return False


def is_split_fragment(dur_a_ms, dur_b_ms):
    """True when a same-position pair is an aligner mid-word split, not a re-say.

    Same discriminator as [clean_qdc_artifacts]'s merge gate: a flat short floor,
    or a medium fragment dwarfed by its neighbour. Peer utterances (both halves
    substantial) are real single-word repeats and must survive.
    """
    shorter = min(dur_a_ms, dur_b_ms)
    longer = max(dur_a_ms, dur_b_ms)
    return shorter < QDC_SPLIT_FRAGMENT_MS or (
        shorter < QDC_SPLIT_FRAGMENT_CEIL_MS
        and shorter < QDC_SPLIT_FRAGMENT_RATIO * longer
    )


def erases_span_repeat(pre_segs, repair_segs):
    """True when a repair flattens a verified multi-word re-cover."""
    return multi_position_span_repeat(pre_segs) and not multi_position_span_repeat(
        repair_segs
    )


def collapse_invented_flush_repeats(current, repaired, only_positions=None):
    """Refuse a restore that invents a same-word pair closer than CTC's pause.

    Real single-word re-says that qdc already has stay intact (Hani 4:4): this
    only merges a flush pair the source row does not already carry. A genuine
    restore that qdc flattened still lands when its halves are ≥300 ms apart.
    """
    source_count = {}
    source_span = {}
    for pos, start, end in current:
        source_count[pos] = source_count.get(pos, 0) + 1
        source_span.setdefault(pos, [pos, start, end])
    out = []
    i = 0
    while i < len(repaired):
        pos, start, end = repaired[i]
        nxt = repaired[i + 1] if i + 1 < len(repaired) else None
        if (
            nxt is not None
            and nxt[0] == pos
            and nxt[1] - end < CTC_REPEAT_MIN_PAUSE_MS
            and source_count.get(pos, 0) < 2
            and (only_positions is None or pos in only_positions)
        ):
            out.append(list(source_span.get(pos, [pos, start, nxt[2]])))
            i += 2
            continue
        out.append([pos, start, end])
        i += 1
    return out


def reject_reintroduced_orphans(current, repaired):
    """Reject disconnected labels reinstated by an otherwise stale repair.

    Peer re-says have already been protected. The source topology wins when
    removing the repair's disconnected labels recovers its complete sequence.
    Interior insertions retain surviving repair onsets and conserve their time.
    Other structural repairs still require their ordinary acoustic verdict.
    """
    stats = {"noncontiguous_orphans": 0}
    fixed, _ = adjudicate_backtrack_runs(repaired, stats)
    if (stats["noncontiguous_orphans"] and not stats.get("gap_phantoms") and
            [s[0] for s in fixed] == [s[0] for s in current]):
        changes = SequenceMatcher(a=[s[0] for s in repaired],
                                  b=[s[0] for s in current], autojunk=False).get_opcodes()
        removed = set()
        for tag, start, end, _, _ in changes:
            if tag == "equal":
                continue
            if (tag != "delete" or start == 0 or end == len(repaired) or
                    repaired[start - 1][0] + 1 != repaired[end][0]):
                return current
            removed.update(range(start, end))
        out = []
        for i, segment in enumerate(repaired):
            if i in removed:
                out[-1][2] = segment[2]
            else:
                out.append(list(segment))
        return out
    return repaired


def false_same_position_leads(current, repaired, reference):
    """Same-position pairs the independent aligner refuses to call a re-say.

    Peer protection asks "are both halves substantial?", which is a question
    about qdc's own labels, so it cannot tell a real re-say from qdc handing
    the previous word's tail to the next word. Quran-align answers the part
    that matters — where the word BEGINS — from an alignment of the same MP3:

    * it corroborates the pair when its onset sits on the first occurrence
      (Hani 4:4 فَكُلُوهُ: qdc 13220, align 13250), and
    * it denies the pair when the onset instead sits on the second occurrence
      a whole ``PEER_ONSET_CORROBORATION_MS`` or more later, with the previous
      word still running through the lead (Alafasy 19:48 عَسَىٰٓ: qdc labels
      9040–10640 as أَلَّآ, align keeps عَسَىٰٓ there and opens أَلَّآ at 10650).

    Both witnesses must agree before a pair is discarded: the repair has to
    have heard one utterance too, and it must be an ``unsplit`` — the one kind
    that edits qdc's own segments in place, so the source onset it reports is
    still the onset in the repaired row. A pair that is not flush is left
    alone whatever the witnesses say: qdc tiles an ayah gaplessly, so a pause
    between the halves cannot be a labelling artifact and is the same evidence
    of a second utterance CTC itself requires.

    Returns ``[(position, lead start, true onset), ...]`` — the lead's own
    start, not just its position, because a row may carry that position again
    elsewhere and only this occurrence is the false one.
    """
    if not reference:
        return []
    reference_start = {}
    reference_end = {}
    for pos, start, end in reference:
        reference_start.setdefault(pos, start)
        reference_end[pos] = end
    repaired_count = {}
    for pos, _, _ in repaired:
        repaired_count[pos] = repaired_count.get(pos, 0) + 1
    leads = []
    for i in range(1, len(current) - 1):
        lead, real = current[i], current[i + 1]
        position = lead[0]
        if real[0] != position:
            continue
        if real[1] - lead[2] >= CTC_REPEAT_MIN_PAUSE_MS:
            continue  # the halves are separated by a real pause: a re-say
        if is_split_fragment(lead[2] - lead[1], real[2] - real[1]):
            continue  # the cleaner owns mid-word splits
        if repaired_count.get(position) != 1:
            continue  # the repair still hears two utterances here
        onset = reference_start.get(position)
        previous_end = reference_end.get(position - 1)
        if onset is None or previous_end is None:
            continue  # no witness for this word or the one that would own it
        if onset - lead[1] < PEER_ONSET_CORROBORATION_MS:
            continue  # align puts the word right where the pair starts
        if abs(onset - real[1]) >= abs(onset - lead[1]):
            continue  # align does not place the onset on the second occurrence
        if previous_end < lead[1]:
            continue  # the previous word is not still sounding through the lead
        leads.append((position, lead[1], real[1]))
    return leads


def fragment_same_position_leads(source, cleaned, reference, clock_offset):
    """Find stolen tails hidden by the cleaner's necessary fragment merge.

    A short real word can follow a long false label on the previous word's
    held vowel. The fragment cleaner correctly removes the duplicate, but its
    merged start still belongs to that previous word. On a witnessed file
    clock, retain the second source onset only when quran-align corroborates
    it and still assigns the lead to the preceding canonical word. Missing
    evidence, pauses, real repeats and non-exact merges remain unchanged.
    """
    if clock_offset is None or not reference or not source:
        return []
    starts = {pos: start for pos, start, _ in reference}
    ends = {pos: end for pos, _, end in reference}
    leads = []
    for i in range(1, len(source) - 1):
        previous, lead, real = source[i - 1:i + 2]
        position, start, end = lead
        if (previous[0] != position - 1 or real[0] != position or
                not 0 <= start - previous[2] <= QDC_SPLIT_MERGE_GAP_MS or
                not 0 <= real[1] - end <= QDC_SPLIT_MERGE_GAP_MS or
                not is_split_fragment(end - start, real[2] - real[1])):
            continue
        lead_start, real_start = start + clock_offset, real[1] + clock_offset
        onset = starts.get(position)
        if (onset is None or ends.get(position - 1, -1) < lead_start or
                onset - lead_start < PEER_ONSET_CORROBORATION_MS or
                abs(onset - real_start) > MAX_CLOCK_DISAGREEMENT_MS):
            continue
        matches = [index for index, seg in enumerate(cleaned) if seg[0] == position]
        if len(matches) != 1:
            continue
        index = matches[0]
        if (index == 0 or
                cleaned[index] != [position, lead_start, real[2] + clock_offset] or
                cleaned[index - 1][0] != position - 1 or
                cleaned[index - 1][2] != lead_start):
            continue
        leads.append((position, lead_start, real_start))
    return leads


def hand_lead_to_previous_word(segs, leads):
    """Return the false lead's interval to the word still sounding through it.

    The mirror of [discard_false_same_position_lead], applied from evidence
    rather than from a hand-written verdict: the word starts at its witnessed
    onset and the preceding word keeps the time it was actually reciting.
    Each lead is matched back to the exact span the repair merged it into —
    same position, same start — so a row that repeats that position elsewhere
    (a span-repeat, or a stray the cleaner left) is never touched. A lead that
    cannot be matched is dropped rather than guessed at.
    """
    out = [list(seg) for seg in segs]
    for position, lead_start, onset in leads:
        matches = [
            i
            for i in range(1, len(out))
            if out[i][0] == position
            and out[i][1] == lead_start
            and out[i][2] > onset
            and out[i - 1][1] < onset
        ]
        if len(matches) != 1:
            continue  # ambiguous or already re-timed: leave the row alone
        i = matches[0]
        out[i - 1][2] = onset
        out[i][1] = onset
    return out


LAG_SKIP_COVER = 0.5   # pre-skip occurrence heard as the skipped words
LAG_PEER_COVER = 1 / 3  # "re-say" heard as later words, not its own


def _covered_by(seg, repaired, positions):
    """Fraction of ``seg`` that ``repaired`` assigns to ``positions``."""
    start, end = seg[1], seg[2]
    covered = sum(
        max(0, min(end, r[2]) - max(start, r[1]))
        for r in repaired
        if r[0] in positions
    )
    return covered / (end - start) if end > start else 0.0


def lagged_peer_positions(current, repaired):
    """Same-word pairs that are qdc labels running one word late, not re-says.

    qdc tiles gaplessly, so when it loses a word its labels can lag: the
    second half of word p is labelled p again, each following label sits on
    the next word's audio, and the run then jumps over the words it lost
    (Alafasy 24:25 reads 1,1,2,5 where the recitation is 1,2,3,4,5). A repair
    that supplies the skipped words witnesses the lag twice over — the
    occurrence just before the jump is mostly heard as the skipped words, and
    the "re-say" is largely heard as later words rather than as p — so the
    pair must not be restored as a peer repeat. A genuine re-say flattened by
    a repair is heard as p itself, and a missing word with no jump (trailing,
    or never labelled) leaves no lag to witness.
    """
    present = {seg[0] for seg in current}
    supplied = {seg[0] for seg in repaired} - present
    lagged = set()
    for i in range(len(current) - 1):
        p = current[i][0]
        if current[i + 1][0] != p:
            continue
        k = i + 2
        while k < len(current) and current[k][0] == current[k - 1][0] + 1:
            k += 1
        if k >= len(current) or current[k][0] <= current[k - 1][0] + 1:
            continue
        skipped = set(range(current[k - 1][0] + 1, current[k][0]))
        if not skipped <= supplied:
            continue
        later = {pos for pos in supplied | present if pos > p}
        if (
            _covered_by(current[k - 1], repaired, skipped) >= LAG_SKIP_COVER
            and _covered_by(current[i + 1], repaired, later) >= LAG_PEER_COVER
        ):
            lagged.add(p)
    return lagged


def preserve_peer_repeats(current, repaired, unwitnessed=()):
    """Keep substantial same-word re-says while applying unrelated repairs.

    Whole-row CTC evidence can fix a missing word elsewhere while presenting a
    repeated word only once. Match repaired occurrences to the nearest source
    occurrences, then restore only the unmatched peer utterances. Split
    fragments are deliberately excluded because the cleaner owns those, and so
    are ``unwitnessed`` positions — the pairs an independent aligner has
    positively identified as false leads (see [false_same_position_leads]) —
    and pairs the repair itself shows to be lagged qdc labels
    (see [lagged_peer_positions]).
    """
    unwitnessed = set(unwitnessed) | lagged_peer_positions(current, repaired)
    peer_positions = {
        current[i][0]
        for i in range(len(current) - 1)
        if current[i][0] == current[i + 1][0]
        and current[i][0] not in unwitnessed
        and not is_split_fragment(
            current[i][2] - current[i][1],
            current[i + 1][2] - current[i + 1][1],
        )
    }
    extras = []
    for pos in peer_positions:
        source = [list(seg) for seg in current if seg[0] == pos]
        unmatched = set(range(len(source)))
        for segment in (seg for seg in repaired if seg[0] == pos):
            if unmatched:
                closest = min(unmatched, key=lambda i: abs(source[i][1] - segment[1]))
                unmatched.remove(closest)
        extras.extend(source[i] for i in sorted(unmatched))
    if not extras:
        return repaired, 0
    out = sorted([*[list(seg) for seg in repaired], *extras], key=lambda seg: seg[1])
    if len({seg[1] for seg in out}) != len(out):
        return current, 0
    return trim_to_next_start(out), len(extras)


def clean_qdc_artifacts(segs, stats, recover_singleton_gap=False):
    """Remove aligner artifacts (see above) from one ayah's time-sorted
    segments. Dropped spans are folded into the neighbouring segment so the
    karaoke sweep has no holes. Runs to a fixpoint because a dropped spike can
    reunite a word with its stray sliver. ``recover_singleton_gap`` is reserved
    for a last-resort coverage candidate with no independent witness."""
    stats.setdefault("noncontiguous_orphans", 0)
    stats.setdefault("gap_phantoms", 0)
    if not segs:
        return segs
    changed = True
    while changed:
        changed = False
        merged = [list(segs[0])]
        for pos, start, end in segs[1:]:
            last = merged[-1]
            if (
                pos == last[0]
                and start - last[2] <= QDC_SPLIT_MERGE_GAP_MS
                and is_split_fragment(last[2] - last[1], end - start)
            ):
                last[2] = max(last[2], end)
                stats["merged_splits"] += 1
                changed = True
            else:
                merged.append([pos, start, end])
        kept = []
        present_positions = {seg[0] for seg in merged}
        running_max = -1
        i = 0
        while i < len(merged):
            pos, start, end = merged[i]
            prev = kept[-1] if kept else None
            # Forward-spike RUN: one or more ascending segments that leap
            # >= QDC_SPIKE_JUMP past the running max and are then followed by a
            # retreat below where the run began — words the aligner emitted
            # prematurely that the recitation actually reaches later (they
            # re-appear, in order, further on). A single-segment run is the
            # original spike; a multi-word run needs the lookahead (16:61 emits
            # [17,18] before word 11; 28:32 emits [16,17,18] before word 8). A
            # real dropped word makes a forward jump too, but it keeps going
            # forward — only a jump that RETREATS is spurious. A smaller +2
            # jump is removed only when the aligner duplicates that premature
            # position and the retreat then walks canonically back through it
            # (16:106: 12,[14,14],12,13,14).
            if prev is not None and pos >= running_max + 2:
                j = i
                while (
                    j + 1 < len(merged)
                    and merged[j + 1][0] > running_max
                    and merged[j + 1][0] >= merged[j][0]
                ):
                    j += 1
                after = merged[j + 1][0] if j + 1 < len(merged) else None
                replay = (
                    [s[0] for s in merged[j + 1 : j + pos - after + 2]]
                    if after is not None
                    else []
                )
                confirmed_near_spike = (
                    after is not None
                    and pos == running_max + 2
                    and j > i
                    and all(merged[k][0] == pos for k in range(i, j + 1))
                    and after <= running_max
                    and replay == list(range(after, pos + 1))
                )
                if (
                    after is not None
                    and after < pos
                    and (
                        pos >= running_max + QDC_SPIKE_JUMP
                        or confirmed_near_spike
                    )
                ):
                    for k in range(i, j + 1):
                        prev[2] = max(prev[2], merged[k][2])
                        stats["dropped_strays"] += 1
                    changed = True
                    i = j + 1
                    continue
            next_pos = merged[i + 1][0] if i + 1 < len(merged) else None
            stray = (
                prev is not None
                and pos < prev[0]
                and (next_pos is None or next_pos > running_max)
                and not (recover_singleton_gap and (
                    # A lone earlier label just before a forward gap owns that
                    # missing word's time. Preserve it for the gap adjudicator;
                    # dropping it here would erase the only coverage witness.
                    next_pos is not None
                    and next_pos > running_max + 1
                    and not present_positions.intersection(
                        range(running_max + 1, next_pos)
                    )
                ))
            )
            if stray:
                prev[2] = max(prev[2], end)
                stats["dropped_strays"] += 1
                changed = True
                i += 1
                continue
            kept.append([pos, start, end])
            running_max = max(running_max, pos)
            i += 1
        kept, run_changed = adjudicate_backtrack_runs(kept, stats)
        changed |= run_changed
        segs = kept
    return drop_rewind_onsets(segs, stats)


def drop_rewind_onsets(segs, stats):
    """Fold each sub-word first-pass label stamped on the instant of a rewind.

    The label sits at a new high-water position and a rewind follows at once;
    the word must still be recited later in the row, so dropping this label
    can never lose coverage. Its instant goes back to the word the reciter was
    finishing. This runs once, on the settled row: inside the fixpoint the
    later occurrence could still be dropped as a stray (erasing the word), and
    the ``A,A`` pair the fold leaves could be merged as a split (erasing the
    restart the rule exists to keep).
    """
    out = []
    running_max = -1
    for i, (pos, start, end) in enumerate(segs):
        next_pos = segs[i + 1][0] if i + 1 < len(segs) else None
        if (
            out
            and pos > running_max
            and end - start < QDC_REWIND_ONSET_MS
            and next_pos is not None
            and next_pos <= running_max
            and any(seg[0] == pos for seg in segs[i + 1 :])
        ):
            out[-1][2] = max(out[-1][2], end)
            stats["rewind_onsets"] = stats.get("rewind_onsets", 0) + 1
            continue
        out.append([pos, start, end])
        running_max = max(running_max, pos)
    return out


def recover_negative_opening(segs):
    """Translate a row so words entirely before ayah t=0 are not erased.

    Gapless qdc often places the first word(s) before ``timestamp_from``
    (negative ayah-relative times). The old clamp-to-zero path then saw
    ``end <= start`` and dropped them as zero-length — Alafasy 3:6 lost هُوَ
    so its ink only appeared when word 2 lit. One constant shift keeps the
    topology and lands the earliest start at 0 (everyayah still holds that
    audio). Partial openers (start < 0 < end) are left for the clamp below.
    """
    if not segs:
        return segs, False
    if not any(end <= 0 for _, _, end in segs):
        return segs, False
    min_start = min(start for _, start, _ in segs)
    if min_start >= 0:
        return segs, False
    shifted = [
        [pos, start - min_start, end - min_start] for pos, start, end in segs
    ]
    return shifted, True


def _arabic_letters(text):
    """Substantial Arabic letters only; used to spot QAC-glued ما tokens."""
    return "".join(ch for ch in text if "ء" <= ch <= "ي")


def fused_ma_position(words):
    """QAC position where ما is glued to the previous token, so qdc has +1.

    qdc times وَمَا / لِيَ (and لو/ما, ما/منا) as two words. QAC writes one
    (وَمَالِيَ, لَّوۡمَا, مَامِنَّا). Clamping the leftover last index onto
    n_words invents a flush pair and shifts every later highlight.
    """
    if not words:
        return None
    for pos in sorted(words):
        letters = _arabic_letters(words[pos])
        if "مالي" in letters or "مامنا" in letters or letters.endswith("لوما"):
            return pos
    return None


def fold_qdc_fused_ma(segs, n_words, words):
    """Map a strict 1..n+1 qdc row onto n QAC words by merging the glued ما."""
    if not segs or not words:
        return None
    ordered = sorted(segs, key=lambda seg: seg[1])
    if [pos for pos, _, _ in ordered] != list(range(1, n_words + 2)):
        return None
    fuse = fused_ma_position(words)
    if fuse is None:
        return None
    out = []
    held = None
    for pos, start, end in ordered:
        if pos < fuse:
            out.append([pos, start, end])
        elif pos == fuse:
            held = [fuse, start, end]
        elif pos == fuse + 1:
            if held is None:
                return None
            held[2] = end
            out.append(held)
            held = None
        else:
            out.append([pos - 1, start, end])
    if held is not None or [pos for pos, _, _ in out] != list(range(1, n_words + 1)):
        return None
    return out


def adjust_qdc_segments(segs, n_words, stats, recover_singleton_gap=False, words=None):
    """Clamp quran.com segments (already 1-based, ayah-relative) to our canonical
    word count while PRESERVING repeats; scrub aligner artifacts that would read
    as repeats that aren't in the audio; count the re-recited spans."""
    if not segs:
        return None
    stats.setdefault("opening_shift", 0)
    segs, shifted = recover_negative_opening(segs)
    if shifted:
        stats["opening_shift"] += 1
    folded = fold_qdc_fused_ma(segs, n_words, words)
    if folded is not None:
        stats["fused_ma"] = stats.get("fused_ma", 0) + 1
        segs = folded
    adjusted = []
    for pos, start, end in sorted(segs, key=lambda s: s[1]):
        if start < 0:
            start = 0
        if end <= start:
            stats["zero_len"] += 1
            continue
        if pos < 1 or pos > n_words:
            stats["clamped"] += 1
            pos = max(1, min(pos, n_words))
        adjusted.append([pos, start, end])
    if not adjusted:
        return None
    adjusted = clean_qdc_artifacts(adjusted, stats, recover_singleton_gap)
    stats["repeats"] += len(_repeat_signature(adjusted))
    return adjusted


def translate_segments(segs, offset_ms):
    """Shift a whole row along its own clock, keeping every span positive."""
    out = []
    for pos, start, end in segs:
        shifted_start = max(0, start + offset_ms)
        out.append([pos, shifted_start, max(shifted_start + 1, end + offset_ms)])
    return out


def strictly_increasing(segs):
    starts = [start for _, start, _ in segs]
    return starts == sorted(set(starts))


def fits_audio(segs, duration_ms):
    """True when a row ends inside its recording, or nothing was measured."""
    return not duration_ms or not segs or segs[-1][2] <= duration_ms


def trim_to_next_start(segs):
    """Clip each end at the following start so neighbouring spans never overlap."""
    out = [list(seg) for seg in segs]
    for i in range(len(out) - 1):
        out[i][2] = min(out[i][2], out[i + 1][1])
    return out


def qdc_clock_offset(segs, reference):
    """Return the robust qdc-to-everyayah clock translation for one ayah.

    Every matching quran-align boundary is one witness of the same constant
    translation, so real witnesses cluster. When they scatter instead, the
    reference row is itself broken (quran-align stretches a word across a long
    pause and its later boundaries drift), and no single translation is true —
    abstain rather than shift the ayah by whatever the median happened to be.
    """
    if not segs or not reference:
        return None
    qdc_first = {}
    for pos, start, end in segs:
        qdc_first.setdefault(pos, (start, end))
    reference_first = {pos: (start, end) for pos, start, end in reference}
    first_position = segs[0][0]
    offsets = [
        reference_first[pos][0] - start
        for pos, (start, _) in qdc_first.items()
        if pos != first_position and pos in reference_first
    ]
    if first_position in reference_first:
        offsets.append(reference_first[first_position][1] - segs[0][2])
    offsets.sort()
    if not offsets:
        return None
    if len(offsets) == 2 and offsets[0] != offsets[1]:
        return min(offsets, key=abs)
    candidate = offsets[len(offsets) // 2]
    disagreement = median([abs(o - candidate) for o in offsets])
    return None if disagreement > MAX_CLOCK_DISAGREEMENT_MS else candidate


def rebase_qdc_clock(segs, reference, duration_ms=None):
    """Translate a repeat-aware qdc row onto its everyayah MP3 clock.

    Quran-align cannot preserve repeats, but its monotonic boundaries use the
    exact files streamed by the app. The median first-pass boundary difference
    gives one robust per-ayah translation without altering qdc topology. A
    material translation past the recording, or one that collapses its starts,
    is dropped in favour of the untranslated source row. A final source fade
    within ``MAX_REBASE_TAIL_CLIP_MS`` is instead clipped: a better duration
    measurement may shorten only the unreachable tail, never select a worse
    clock for every word in the ayah.

    Returns the row and the translation it carries, or None when the row is
    left on its source clock.
    """
    offset = qdc_clock_offset(segs, reference)
    if offset is None:
        return segs, None
    rebased = translate_segments(segs, offset)
    if not strictly_increasing(rebased):
        return segs, None
    reference_by_pos = {pos: (start, end) for pos, start, end in reference}
    first_reference = reference_by_pos.get(rebased[0][0])
    if first_reference and rebased[0][1] < first_reference[0] < rebased[0][2]:
        # qdc sometimes clamps a negative first-word start to zero. Restore
        # only that opening boundary; every later boundary keeps one offset.
        rebased[0][1] = first_reference[0]
    if not strictly_increasing(rebased):
        return segs, None
    if duration_ms and rebased[-1][2] > duration_ms:
        if rebased[-1][2] - duration_ms > MAX_REBASE_TAIL_CLIP_MS:
            return segs, None
        rebased[-1][2] = duration_ms
    if not fits_audio(rebased, duration_ms):
        return segs, None
    return rebased, offset


def adjust_segments(segs, n_words, surah, ayah, stats):
    """Map quran-align 0-based word indices onto 1-based positions of our
    canonical words; strip basmalah words prefixed to first-ayah audio."""
    if not segs:
        return None
    max_idx = max(s[0] for s in segs)
    offset = 0
    if ayah == 1 and surah not in (1, 9) and max_idx >= n_words:
        offset = BASMALAH_WORDS  # audio starts with bismillah; text does not
        stats["basmalah_shift"] += 1
    adjusted = []
    for idx, start, end in segs:
        pos = idx - offset + 1  # -> 1-based
        if pos < 1:
            continue  # basmalah word: no text word to highlight
        if pos > n_words:
            stats["clamped"] += 1
            pos = n_words
        if end <= start:
            continue
        adjusted.append([pos, start, end])
    return adjusted or None


# A reciter shipping with fewer timed ayahs than this indicates a broken
# source file; fail the build instead of shipping silent gaps.
COVERAGE_THRESHOLD = 6000

# A short word window running at less than a quarter of its immediate
# neighbour's milliseconds-per-letter is usually a boundary stamped inside
# the word. Keep this deliberately conservative: it is a review gate for
# hand-authored overrides, not an attempt to retime source data.
PACING_RATIO = 4
PACING_SHORT_MS = 400


def suspicious_pacing(segs, words):
    """Return high-confidence adjacent word-duration outliers.

    Each result is ``(fast_segment, fast_word, fast_units, slow_segment,
    slow_word, slow_units)``. Repeats and non-consecutive positions are skipped
    because their neighbouring timeline spans need not be neighbouring text.
    """
    found = []
    windows = [
        (seg, segs[i + 1][1] if i + 1 < len(segs) else seg[2])
        for i, seg in enumerate(segs)
    ]
    for (left, left_end), (right, right_end) in zip(windows, windows[1:]):
        if right[0] != left[0] + 1:
            continue
        left_word, right_word = words.get(left[0], ""), words.get(right[0], "")
        left_units = max(1, len(normalize_for_alignment(left_word)))
        right_units = max(1, len(normalize_for_alignment(right_word)))
        left_pace = (left_end - left[1]) / left_units
        right_pace = (right_end - right[1]) / right_units
        fast, fast_word, fast_units, fast_pace, slow, slow_word, slow_units, slow_pace = (
            ([left[0], left[1], left_end], left_word, left_units, left_pace,
             [right[0], right[1], right_end], right_word, right_units, right_pace)
            if left_pace < right_pace
            else ([right[0], right[1], right_end], right_word, right_units, right_pace,
                  [left[0], left[1], left_end], left_word, left_units, left_pace)
        )
        if fast[2] - fast[1] <= PACING_SHORT_MS and fast_pace * PACING_RATIO < slow_pace:
            found.append((fast, fast_word, fast_units, slow, slow_word, slow_units))
    return found


BOUNDARY_SUPPORT_MS = 250
BOUNDARY_CONFLICT_MS = 500
BOUNDARY_SOURCE_WEIGHTS = {"bundled": 1, "quran-align": 2}


def boundary_evidence(delta):
    if abs(delta) <= BOUNDARY_SUPPORT_MS:
        return "supports"
    return "conflicts" if abs(delta) > BOUNDARY_CONFLICT_MS else "uncertain"


def boundary_conflicts(segs, sources):
    """Find proposed word starts that strongly conflict with an independent source.

    Sources are compared after removing their median per-ayah clock offset.
    Repeat rows are skipped: one-pass quran-align cannot arbitrate a backtrack.
    Results are ``(position, proposed_start, evidence)``, where evidence maps
    each source name to its signed residual from the proposed boundary.
    """
    positions = [s[0] for s in segs]
    if positions != sorted(set(positions)):
        return []
    proposed = {pos: start for pos, start, _ in segs}
    residuals = {}
    for name, source in sources.items():
        source_positions = [s[0] for s in source]
        if source_positions != sorted(set(source_positions)):
            continue
        starts = {pos: start for pos, start, _ in source}
        common = proposed.keys() & starts.keys()
        if len(common) < 3:
            continue
        offset = median(proposed[pos] - starts[pos] for pos in common)
        residuals[name] = {
            pos: proposed[pos] - starts[pos] - offset for pos in common
        }
    found = []
    for pos in positions[1:]:
        evidence = {name: values[pos] for name, values in residuals.items() if pos in values}
        support = sum(
            BOUNDARY_SOURCE_WEIGHTS.get(name, 1)
            for name, delta in evidence.items()
            if abs(delta) <= BOUNDARY_SUPPORT_MS
        )
        conflict = sum(
            BOUNDARY_SOURCE_WEIGHTS.get(name, 1)
            for name, delta in evidence.items()
            if abs(delta) > BOUNDARY_CONFLICT_MS
        )
        if conflict > support:
            found.append((pos, proposed[pos], evidence))
    return found


def ingest_reciter_timings(rid, word_counts, timing_rows, stats, adjust):
    """Adjust + store one reciter's segments; returns ayahs covered.

    ``adjust((surah, ayah), n_words)`` returns the cleaned segments for that
    ayah or None; None counts as missing.
    """
    covered = 0
    for key, n in word_counts.items():
        segs = adjust(key, n)
        if segs:
            timing_rows.append((rid, key[0], key[1], json.dumps(segs, separators=(",", ":"))))
            covered += 1
        else:
            stats["missing"] += 1
    return covered


def _split_segment(seg, positions, words):
    """Split one aligner span across canonical words it merged or omitted."""
    if len(positions) == 1:
        return [list(seg)]
    pos, start, end = seg
    if end - start < len(positions):
        return None
    weights = [
        max(1, len(normalize_for_alignment(words.get(p, "")))) for p in positions
    ]
    total = sum(weights)
    boundaries = [start]
    consumed = 0
    for weight in weights[:-1]:
        consumed += weight
        boundaries.append(start + (end - start) * consumed // total)
    boundaries.append(end)
    if boundaries != sorted(set(boundaries)):
        return None
    return [
        [position, boundaries[i], boundaries[i + 1]]
        for i, position in enumerate(positions)
    ]


def complete_monotonic_row(segs, n_words, words=None):
    """Expand a monotonic source row so every canonical word has one span.

    quran-align occasionally merges adjacent Quran tokens. Its surviving span
    then owns the complete audio window, so divide that window by normalized
    word length instead of leaving one canonical word permanently unlit.
    """
    if not segs:
        return None
    words = words or {}
    merged = []
    for pos, start, end in sorted(segs, key=lambda s: s[1]):
        if merged and pos == merged[-1][0]:
            merged[-1][2] = max(merged[-1][2], end)
        else:
            merged.append([pos, start, end])
    positions = [seg[0] for seg in merged]
    if positions != sorted(set(positions)):
        return None

    out = []
    first_pos = positions[0]
    if first_pos > 1:
        split = _split_segment(merged[0], range(1, first_pos + 1), words)
        if split is None:
            return None
        out.extend(split)
        start_index = 1
    else:
        start_index = 0

    for i in range(start_index, len(merged)):
        seg = merged[i]
        next_pos = merged[i + 1][0] if i + 1 < len(merged) else n_words + 1
        if next_pos <= seg[0]:
            return None
        split = _split_segment(seg, range(seg[0], next_pos), words)
        if split is None:
            return None
        out.extend(split)
    return out if [seg[0] for seg in out] == list(range(1, n_words + 1)) else None


def alignment_reference(zip_path, rid, slug, word_counts, word_text=None):
    """Load quran-align as a complete monotonic boundary witness and fallback."""
    data = load_timings(zip_path, slug)
    if data is None:
        return {}
    word_text = word_text or {}
    out = {}
    stats = {"basmalah_shift": 0, "clamped": 0, "missing": 0}
    for (surah, ayah), n_words in word_counts.items():
        segs = adjust_segments(data.get((surah, ayah)), n_words, surah, ayah, stats)
        completed = complete_monotonic_row(
            segs, n_words, word_text.get((surah, ayah))
        )
        if completed:
            out[(rid, surah, ayah)] = completed
    return out


# Quranic Universal Audio uses Digital Khatt's word positions. These
# verses are the complete set where its count differs from our canonical
# space-split Uthmani text: one source word must be divided, or two joined.
QUA_TOPOLOGY_RULES = {
    (2, 72): (4, 2, 4, 1),  # only where the text still splits that word (split_2_72)
    (15, 7): (1, 1, 1, 2),
    (27, 20): (4, 1, 4, 2),
    (36, 22): (1, 1, 1, 2),
    (37, 164): (1, 1, 1, 2),
    (41, 47): (25, 1, 25, 2),
}


def remap_qua_topology(key, segs, n_words, words, require_coverage=True):
    """Map one QUA occurrence row onto the app's canonical word positions."""
    rule = QUA_TOPOLOGY_RULES.get(key)
    if key == (2, 72) and n_words == WORDS_IN_2_72:
        rule = None
    if rule is None:
        return segs if not require_coverage or _covers_all_words(segs, n_words) else None
    canonical_start, canonical_count, source_start, source_count = rule
    shift = canonical_count - source_count
    out = []
    index = 0
    while index < len(segs):
        pos, start, end = segs[index]
        if pos < source_start:
            out.append([pos, start, end])
        elif pos >= source_start + source_count:
            out.append([pos + shift, start, end])
        elif source_count == 1:
            split = _split_segment(
                [canonical_start, start, end],
                range(canonical_start, canonical_start + canonical_count),
                words,
            )
            if split is None:
                return None
            out.extend(split)
        else:
            if (
                pos != source_start
                or index + source_count > len(segs)
                or [part[0] for part in segs[index:index + source_count]]
                != list(range(source_start, source_start + source_count))
            ):
                return None
            out.append([canonical_start, start, segs[index + source_count - 1][2]])
            index += source_count - 1
        index += 1
    return out if not require_coverage or _covers_all_words(out, n_words) else None


def load_yasser_clock_origins(path=YASSER_CLOCK_FILE):
    """Load exact source-clock origins measured from EveryAyah MP3 frames."""
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
        origins = {
            tuple(map(int, key.split(":"))): int(value)
            for key, value in payload["sourceOriginsMs"].items()
        }
        unmatched = {tuple(map(int, key.split(":"))) for key in payload["unmatchedAyahs"]}
    except (OSError, json.JSONDecodeError, KeyError, TypeError, ValueError) as e:
        raise SystemExit(f"invalid Yasser EveryAyah clock map: {e}") from e
    valid_meta = (
        payload.get("schema") == 1
        and payload.get("reciterSlug") == YASSER_SLUG
        and payload.get("sampleRateHz") == 44_100
        and payload.get("samplesPerFrame") == 1_152
        and payload.get("matchedAyahs") == len(origins) == 6_231
        and not set(origins) & unmatched
    )
    if not valid_meta:
        raise SystemExit("unsupported Yasser EveryAyah clock map")
    if unmatched != set(YASSER_SUPPLEMENTS):
        raise SystemExit(f"Yasser clock map needs supplements for {sorted(unmatched)}")
    return origins


def qua_clip_segments(source_rows, origin_ms, duration_ms, key, n_words, words):
    """Return every QUA occurrence physically present in one EveryAyah clip."""
    clip_end = origin_ms + duration_ms
    selected = []
    for row in sorted(source_rows, key=lambda candidate: int(candidate[1])):
        source_words = row[5]
        if not source_words:
            continue
        word_start, word_end = source_words[0][1], source_words[-1][2]
        overlap = max(0, min(word_end, clip_end) - max(word_start, origin_ms))
        if overlap / max(1, word_end - word_start) < 0.8:
            continue
        relative = [
            [
                int(pos),
                max(0, int(start) - origin_ms),
                min(duration_ms, int(end) - origin_ms),
            ]
            for pos, start, end in source_words
        ]
        mapped = remap_qua_topology(
            key, relative, n_words, words, require_coverage=False
        )
        if mapped:
            selected.extend(mapped)
    selected = sanitize_timing_row(trim_to_next_start(selected)) if selected else None
    return selected if selected and _covers_all_words(selected, n_words) else None


def load_qua_timings(zip_path, word_counts, word_text, audio_durations):
    """Load every Yasser occurrence that exists in each exact EveryAyah clip.

    QUA aligns the whole-surah source recording. EveryAyah's independently cut
    MP3s sometimes contain two complete passes, a partial lead-in, or a source
    edit. The committed clock map byte-matches each clip's first MPEG frames
    back to that recording; rows are selected by physical overlap and then
    rebased onto the file clock. Clips that do not byte-match use the narrow
    dual-model supplements above.
    """
    with zipfile.ZipFile(zip_path) as archive:
        payload = json.loads(gzip.decompress(archive.read("word_timestamps.json.gz")))
    meta = payload.get("_meta", {})
    if meta.get("schema_version") != 3 or meta.get("units") != "ms":
        raise SystemExit("unsupported Quranic Universal Audio timing schema")
    origins = load_yasser_clock_origins()
    durations = {
        key[1:]: duration
        for key, duration in audio_durations.items()
        if key[0] == YASSER_RECITER_ID
    }
    if set(durations) != set(word_counts):
        missing = sorted(set(word_counts) - set(durations))
        raise SystemExit(f"incomplete Yasser EveryAyah durations: {missing[:5]}")
    grouped = {}
    for row in payload.get("rows", []):
        key = tuple(int(part) for part in row[0].split(":"))
        grouped.setdefault(key, []).append(row)
    rows = {}
    for key, n_words in word_counts.items():
        if key in YASSER_SUPPLEMENTS:
            rows[key] = YASSER_SUPPLEMENTS[key]
            continue
        if key not in origins:
            raise SystemExit(f"missing Yasser EveryAyah clock origin {key}")
        mapped = qua_clip_segments(
            grouped.get(key, []),
            origins[key],
            durations[key],
            key,
            n_words,
            word_text.get(key, {}),
        )
        if mapped:
            rows[key] = mapped
    if set(rows) != set(word_counts):
        missing = sorted(set(word_counts) - set(rows))
        extra = sorted(set(rows) - set(word_counts))
        raise SystemExit(f"incomplete QUA corpus: missing={missing[:5]} extra={extra[:5]}")
    return rows


def load_verse_index(reciter, path=None):
    """Load how each verse of a range-sourced reciter is cut from the surah recording.

    Every verse is a byte range of one public surah MP3 (see
    tools/build_verse_index.py): `originSamples` and `durationSamples` are
    where the heard verse begins in the recording and how long it is (its word
    times' clock), `leadBytes` is the reservoir-only prefix the player silences,
    and `trimSamples` how much decoded audio precedes the verse, which the
    player drops so verses join sample-exact.
    """
    path = path or reciter.index
    try:
        payload = json.loads(path.read_text(encoding="utf-8"))
        clips = {
            tuple(map(int, key.split(":"))): {
                name: int(clip[name])
                for name in (
                    "surah", "startByte", "endByte", "originSamples",
                    "durationSamples", "leadBytes", "trimSamples",
                )
            }
            for key, clip in payload["clips"].items()
        }
        sources = {int(k): v for k, v in payload["sources"].items()}
        template = payload["sourceUrlTemplate"]
    except (OSError, json.JSONDecodeError, KeyError, TypeError, ValueError) as e:
        raise SystemExit(f"invalid {reciter.name} verse index: {e}") from e
    if (payload.get("schema") != 3 or payload.get("reciterSlug") != reciter.slug
            or payload.get("sampleRateHz") != 44_100
            or payload.get("samplesPerFrame") != 1_152
            or len(clips) != 6_236 or len(sources) != 114):
        raise SystemExit(f"unsupported {reciter.name} verse index")
    if payload.get("alignment", {}).get("sha256") != hashlib.sha256(
            reciter.alignment.read_bytes()).hexdigest():
        raise SystemExit(f"{reciter.name} verse index was cut from a different alignment; rebuild it")
    for key, clip in clips.items():
        source = sources[key[0]]
        if (clip["surah"] != key[0] or not 0 <= clip["leadBytes"] < clip["endByte"] - clip["startByte"]
                or clip["endByte"] > source["audioBytes"]
                or not 1_152 <= clip["trimSamples"] <= 4_095 or clip["trimSamples"] % 1_152):
            raise SystemExit(f"{reciter.name} verse {key} falls outside its source recording")
    return clips, sources, template


def range_audio_clip_rows():
    """audio_clips rows: where the app streams each range-sourced verse from."""
    rows = []
    for reciter in RANGE_RECITERS:
        clips, sources, template = load_verse_index(reciter)
        rows.extend(
            (
                reciter.reciter_id, surah, ayah, template.format(surah=surah),
                sources[surah]["bytes"], clip["startByte"], clip["endByte"], clip["leadBytes"],
                clip["trimSamples"],
            )
            for (surah, ayah), clip in sorted(clips.items())
        )
    return rows


def load_range_timings(reciter, word_counts):
    """Word times for every verse clip of a range-sourced reciter, from our own alignment.

    The alignment (tools/reciter_align) gives each word's time in the whole-surah
    recording. A slice's clock is a pure function of the cut (the verse index
    records where every slice begins in the recording), so each time lands at
    `time - origin` with no audio matching. Every occurrence of the verse inside
    the clip stays, in the order spoken: a re-recited phrase is a second pass over
    the same positions. A verse that does not cover all its words fails the
    build rather than shipping a partial row.
    """
    sys.path.insert(0, str(Path(__file__).resolve().parent))
    from reciter_align import artifact as alignment

    path = reciter.alignment
    aligned = alignment.load(path)
    if aligned["reciter"] != reciter.slug:
        raise SystemExit(f"{path.name} aligns {aligned['reciter']}, not {reciter.slug}")
    clock, sources, _ = load_verse_index(reciter)
    for surah, source in sources.items():
        pinned = aligned["sources"][str(surah)]
        if (pinned["sha256"], pinned["bytes"]) != (source["sha256"], source["bytes"]):
            raise SystemExit(f"{reciter.name} alignment of surah {surah} is for a different recording")
    if set(clock) != set(word_counts):
        raise SystemExit(f"{reciter.name} verse index does not cover every verse")
    runs = {}
    for surah_text, record in aligned["surahs"].items():
        for run in record["runs"]:
            runs.setdefault((int(surah_text), run["ayah"]), []).append((record, run))
    rows, bad = {}, []
    for key, n_words in word_counts.items():
        origin = round(clock[key]["originSamples"] * 1000 / 44_100)
        duration = clock[key]["durationSamples"] * 1000 // 44_100
        selected, last_start = [], -1
        for record, run in sorted(runs.get(key, []), key=lambda item: item[1]["first"]):
            words = record["words"][run["first"]:run["last"] + 1]
            if words[0][2] < origin - 250 or words[-1][2] > origin + duration:
                continue  # a pass heard inside another verse's slice (build_verse_index.assign_passes)
            for i, (_ayah, pos, start, _end, _score) in enumerate(words):
                start = max(start - origin, last_start + 1)  # starts strictly increase
                last_start = start
                after = words[i + 1][2] - origin if i + 1 < len(words) else run["offsetMs"] - origin
                selected.append([pos, start, min(duration, max(start + 1, after))])
        selected = one_word_2_72(key, selected, n_words)
        segments = sanitize_timing_row(trim_to_next_start(selected)) if selected else None
        if segments and _covers_all_words(segments, n_words):
            rows[key] = segments
        else:
            bad.append(key)
    if bad:
        raise SystemExit(f"incomplete {reciter.name} alignment: {bad[:5]} ({len(bad)})")
    return rows


def load_clip_alignment_timings(rid, word_counts, timing_dir=None):
    """Word times for an EveryAyah voice, from our own alignment of its verse clips.

    `reciter_align join` laid each surah's clips end to end with a second of
    digital silence between them, so a clip's clock is the joined clock minus
    where that clip begins (recorded, with each clip's byte size, in the
    artifact's sources). A pass over a verse is kept only inside that verse's own
    clip: the player streams the clip, and cannot sound words recorded in
    another file. Every pass inside it stays, in the order spoken, as for the
    range-sourced reciters. A verse whose words are not all covered fails the build.
    """
    from reciter_align import artifact as alignment
    from reciter_align.artifact import clip_windows

    slug, _name, _style, file_name = CLIP_ALIGNED_RECITERS[rid]
    path = (timing_dir or Path(__file__).resolve().parent / "timing_sources") / file_name
    aligned = alignment.load(path)
    if aligned["reciter"] != slug:
        raise SystemExit(f"{path.name} aligns {aligned['reciter']}, not {slug}")
    rows, bad, strays = {}, [], 0
    for surah in sorted({s for s, _ in word_counts}):
        source = aligned["sources"].get(str(surah), {})
        record = aligned["surahs"].get(str(surah))
        if source.get("kind") != "clips" or record is None:
            raise SystemExit(f"{path.name} has no clip alignment of surah {surah}")
        windows = clip_windows(source)
        slack = source["gapSamples"] * 1000 / source["rate"] / 2
        passes = {}
        for run in record["runs"]:
            words = record["words"][run["first"]:run["last"] + 1]
            lo, hi = windows.get(run["ayah"], (None, None))
            # Whose clip a pass is in goes by its first word's end and its last word's start: the
            # aligner can stretch a clip's first word back over the silence between clips (Maher
            # 2:55, wa-idh from 1.2 s before its clip), and the clamp below starts it at the clip.
            if not words or lo is None or words[0][3] < lo - slack or words[-1][2] > hi + slack:
                strays += 1  # said in another verse's clip: not heard where this verse plays
                continue
            passes.setdefault(run["ayah"], []).append((run, words))
        for ayah, (lo, hi) in windows.items():
            key = (surah, ayah)
            if key not in word_counts:
                raise SystemExit(f"{path.name} has a clip for {surah}:{ayah}, which is no verse")
            origin, duration = lo, int(hi - lo)
            selected, last_start = [], -1
            for run, words in sorted(passes.get(ayah, []), key=lambda item: item[0]["first"]):
                for i, (_ayah, pos, start, _end, _score) in enumerate(words):
                    start = max(round(start - origin), last_start + 1, 0)  # starts strictly increase
                    if start >= duration:
                        break  # past the clip's sound (kept within slack above): never heard, so never lit
                    last_start = start
                    after = words[i + 1][2] - origin if i + 1 < len(words) else min(run["offsetMs"], hi) - origin
                    selected.append([pos, start, min(duration, max(start + 1, round(after)))])
            selected = one_word_2_72(key, selected, word_counts[key])
            segments = sanitize_timing_row(trim_to_next_start(selected)) if selected else None
            if segments and _covers_all_words(segments, word_counts[key]):
                rows[key] = segments
            else:
                bad.append(key)
    if set(rows) | set(bad) != set(word_counts):
        raise SystemExit(f"{path.name} does not cover every verse")
    if bad:
        raise SystemExit(f"incomplete {slug} alignment: {bad[:5]} ({len(bad)})")
    if strays:
        print(f"  {slug}: {strays} passes outside their own verse's clip left out")
    return rows


def append_new_reciter_timings(
    timing_rows,
    word_counts,
    word_text,
    audio_durations,
    include_yasser_qua=True,
    own_ids=OWN_ALIGNMENT_IDS,
):
    """Yasser from QUA and every own-aligned voice, rebuilt over whatever rows they had.

    `include_yasser_qua=False` (the quran-align audit build) leaves every row as it came, and a
    private Quran.com build passes `own_ids` without that source's voices.
    """
    # Yasser's source is deterministic and inexpensive to rebase, so rebuild
    # it even when an earlier source-clock import exists in the preserved DB.
    # Our own alignments are committed in this repo and rebuilt the same way.
    if not include_yasser_qua:
        return timing_rows
    rebuilt = (YASSER_RECITER_ID, *own_ids)
    timing_rows = [row for row in timing_rows if row[0] not in rebuilt]
    for rid, slug, _name, _style in RECITERS:
        if rid not in rebuilt:
            continue
        if rid in RANGE_BY_ID:
            rows = load_range_timings(RANGE_BY_ID[rid], word_counts)
        elif rid in CLIP_ALIGNED_RECITERS:
            rows = load_clip_alignment_timings(rid, word_counts)
            for key, segs in rows.items():  # a decoder runs a few ms past the length in the file's header
                segs[-1][2] = max(segs[-1][1] + 1, min(segs[-1][2], audio_durations.get((rid, *key), segs[-1][2])))
        else:
            source = fetch(YASSER_QUA_URL, "yasser-al-dosari-qua-v3.zip")
            verify_source(source, YASSER_QUA_SHA256, "Yasser QUA v3 corpus")
            rows = load_qua_timings(
                source, word_counts, word_text, audio_durations
            )
        if set(rows) != set(word_counts):
            raise SystemExit(f"reciter {slug} does not cover all 6,236 ayahs")
        timing_rows.extend(
            (rid, surah, ayah, json.dumps(rows[(surah, ayah)], separators=(",", ":")))
            for surah, ayah in sorted(rows)
        )
        print(f"  {slug}: added {len(rows)} source-locked highlight rows")
    return timing_rows


def rebase_timing_repair(current, repaired):
    """Apply a structural repair without replacing unrelated current timings."""
    current_positions = [s[0] for s in current]
    repaired_positions = [s[0] for s in repaired]
    use_repair = set()
    current_index = {}
    for tag, i1, i2, j1, j2 in SequenceMatcher(
        a=current_positions, b=repaired_positions, autojunk=False
    ).get_opcodes():
        if tag == "equal":
            current_index.update((j1 + offset, i1 + offset) for offset in range(j2 - j1))
        else:
            use_repair.update(range(max(0, j1 - 1), min(len(repaired), j2 + 1)))
    merged = [
        list(repaired[j] if j in use_repair or j not in current_index else current[current_index[j]])
        for j in range(len(repaired))
    ]
    starts = [max(0, seg[1]) for seg in merged]
    if starts != sorted(set(starts)):
        return repaired
    for i, seg in enumerate(merged):
        seg[1] = starts[i]
        next_start = starts[i + 1] if i + 1 < len(starts) else None
        if next_start is not None and seg[2] > next_start:
            seg[2] = next_start
        if seg[2] <= seg[1]:
            seg[2] = next_start if next_start is not None else seg[1] + 1
    return merged


def apply_boundary_repair(current, repaired, occurrence=None):
    """Replace named segments, or one explicitly numbered repeated occurrence."""
    if not repaired:
        raise ValueError("boundary repair must name at least one position")
    if occurrence is not None:
        if len(repaired) != 1:
            raise ValueError("occurrence boundary repair names exactly one segment")
        if occurrence < 1 or occurrence > len(current):
            raise ValueError("boundary repair occurrence is outside the source row")
        index = occurrence - 1
        if current[index][0] != repaired[0][0]:
            raise ValueError("boundary repair occurrence does not match its position")
        out = [list(seg) for seg in current]
        out[index] = list(repaired[0])
    else:
        replacement = {seg[0]: list(seg) for seg in repaired}
        if len(replacement) != len(repaired):
            raise ValueError("boundary repair positions must be unique")
        current_positions = [seg[0] for seg in current]
        if any(current_positions.count(pos) != 1 for pos in replacement):
            raise ValueError("boundary repair positions must occur once in the source row")
        out = [replacement.get(seg[0], list(seg)) for seg in current]
    starts = [seg[1] for seg in out]
    if starts != sorted(set(starts)):
        raise ValueError("boundary repair must preserve unique start order")
    if any(out[i][2] > out[i + 1][1] for i in range(len(out) - 1)):
        raise ValueError("boundary repair overlaps its neighbouring segment")
    if any(seg[2] <= seg[1] for seg in out):
        raise ValueError("boundary repair creates an empty segment")
    return out


def sanitize_timing_row(segs):
    """Clamp a translated opening to zero, or reject a collapsed timing row."""
    out = []
    for pos, start, end in segs:
        start = max(0, start)
        out.append([pos, start, max(start + 1, end)])
    starts = [seg[1] for seg in out]
    valid = starts == sorted(set(starts)) and not any(
        out[i][2] > out[i + 1][1] for i in range(len(out) - 1)
    )
    return out if valid else None


def apply_clocked_timing_repair(current, repaired, clock_offset, rebase=True):
    """Merge one structural repair on the current clock, failing open safely."""
    translated = translate_segments(repaired, clock_offset)
    merged = (
        rebase_timing_repair(current, translated)
        if current and rebase
        else translated
    )
    return sanitize_timing_row(merged) or current


def refit_displaced_rows(timing_rows, durations, onsets, eligible_rows=None):
    """Re-anchor a row that overruns its recording because it starts too late.

    A row whose marks run off the end may simply sit at the wrong offset —
    quran-align occasionally places an ayah seconds into a file that opens on
    the voice. Pulling it back to a *measured* onset makes every word reachable
    again. Rows without onset evidence are deliberately left alone: absence is
    unknown, not evidence that their audio begins at zero.
    """
    out = []
    refitted = []
    for rid, sid, ay, segs in timing_rows:
        key = (rid, sid, ay)
        row = json.loads(segs) if isinstance(segs, str) else segs
        duration = durations.get(key)
        onset = onsets.get(key)
        shift = onset - row[0][1] if row and onset is not None else 0
        if (
            (eligible_rows is not None and key not in eligible_rows)
            or fits_audio(row, duration)
            or shift >= 0
        ):
            out.append((rid, sid, ay, segs))
            continue
        shifted = translate_segments(row, shift)
        if fits_audio(shifted, duration) and strictly_increasing(shifted):
            out.append((rid, sid, ay, json.dumps(shifted, separators=(",", ":"))))
            refitted.append(key)
        else:
            out.append((rid, sid, ay, segs))
    return out, refitted


def apply_one_utterance(segs, positions):
    """Collapse one verified ``A,B,A,B`` aligner loop to a single utterance."""
    if len(positions) != 2 or positions[1] != positions[0] + 1:
        raise ValueError("one_utterance needs two consecutive positions")
    pattern = positions * 2
    matches = [
        i
        for i in range(len(segs) - 3)
        if [seg[0] for seg in segs[i : i + 4]] == pattern
    ]
    if len(matches) != 1:
        raise ValueError(
            f"one_utterance expected one {pattern} loop, found {len(matches)}"
        )
    i = matches[0]
    return [
        *[list(seg) for seg in segs[:i]],
        list(segs[i]),
        list(segs[i + 3]),
        *[list(seg) for seg in segs[i + 4 :]],
    ]


def discard_false_same_position_lead(segs, position, requires_audio_verdict=False, source_pair=None):
    """Discard one acoustically-vetted false lead before the real word.

    Equal positions can be a real re-say, so source topology alone is never
    enough. The correction file must explicitly declare its audio verdict.
    The preceding word owns the false lead until the independently aligned
    second onset; retaining the first onset would highlight this word early.
    """
    matches = [
        i
        for i in range(len(segs) - 1)
        if segs[i][0] == position == segs[i + 1][0]
    ]
    if len(matches) != 1:
        raise ValueError(
            f"discard_false_same_position_lead expected one duplicate {position}, "
            f"found {len(matches)}"
        )
    if not requires_audio_verdict:
        raise ValueError("discard_false_same_position_lead requires an audio verdict")
    i = matches[0]
    if source_pair is not None and segs[i:i + 2] != source_pair:
        raise ValueError("false lead source pair changed")
    if i == 0:
        raise ValueError("false lead has no preceding word to retain its time")
    out = [list(seg) for seg in segs]
    real = out[i + 1]
    out[i - 1][2] = real[1]
    return [
        *out[:i],
        real,
        *out[i + 2 :],
    ]


def discard_unspoken_rewind_onset(segs, source_window, requires_audio_verdict=False):
    """Remove an audio-proven false label before a rewind, on its exact clock.

    Substantial pre-rewind labels may be spoken words. Only a reviewed source
    window can authorize removal; ordinary cleaning keeps its short-word floor.
    The previous word retains the interval and the later real occurrence stays.

    The window is the previous word, one or more false labels, and the
    returning word. Several labels can run ahead together: Minshawi 5:2 has
    إِنَّ ٱللَّهَ labelled inside the held ٱللَّهَ before the reciter says them
    (#976). Each must be the next new word and be recited after the rewind.
    """
    if not requires_audio_verdict:
        raise ValueError("discard_unspoken_rewind_onset requires an audio verdict")
    if len(source_window) < 3:
        raise ValueError("discard_unspoken_rewind_onset needs a source window of at least three segments")
    size = len(source_window)
    matches = [i for i in range(1, len(segs) - size + 2) if segs[i - 1:i - 1 + size] == source_window]
    if len(matches) != 1:
        raise ValueError("discard_unspoken_rewind_onset source window changed or is ambiguous")
    i = matches[0]
    last = i + size - 3  # the final false label; segs[last + 1] is the rewind
    for k in range(i, last + 1):
        position = segs[k][0]
        if (position != segs[k - 1][0] + 1 or
                position <= max(seg[0] for seg in segs[:k]) or
                not any(seg[0] == position for seg in segs[last + 1:])):
            raise ValueError("discard_unspoken_rewind_onset needs a new word before a rewind, recited later")
    if segs[last + 1][0] >= segs[last][0]:
        raise ValueError("discard_unspoken_rewind_onset needs a new word before a rewind, recited later")
    out = [list(seg) for seg in segs]
    out[i - 1][2] = max(out[i - 1][2], *(out[k][2] for k in range(i, last + 1)))
    del out[i:last + 1]
    return out


def merge_verified_word_split(segs, source_pair, requires_audio_verdict=False):
    """Join one reviewed held word without merging other substantial peers."""
    if not requires_audio_verdict:
        raise ValueError("merge_verified_word_split requires an audio verdict")
    if (len(source_pair) != 2 or source_pair[0][0] != source_pair[1][0]
            or source_pair[0][2] != source_pair[1][1]):
        raise ValueError("merge_verified_word_split needs a contiguous same-word source pair")
    matches = [i for i in range(len(segs) - 1) if segs[i:i + 2] == source_pair]
    if len(matches) != 1:
        raise ValueError("merge_verified_word_split source pair changed or is ambiguous")
    i = matches[0]
    return [*[list(seg) for seg in segs[:i]],
            [segs[i][0], segs[i][1], segs[i + 1][2]],
            *[list(seg) for seg in segs[i + 2:]]]


def restore_flattened_resay(
    segs,
    position,
    resay_start_ms,
    next_onset_ms,
    source_pair,
    requires_audio_verdict=False,
):
    """Restore one acoustically-vetted re-say that qdc labelled as the next word.

    The mirror of [discard_false_same_position_lead]. qdc tiles gaplessly, so a
    word said twice with no second label hands its second utterance to the
    following word, which then starts a whole utterance early (Hani 21:46
    يَٰوَيۡلَنَآ ×2: qdc opens إِنَّا at 9800, quran-align at 11350). Neither
    source can show the repeat — qdc flattened it and the monotonic aligner
    cannot express one — and CTC fused the rewind into a single token
    (``وَيلنايا``), so no row shape reveals it. Only the audio does:
    tools/find_flattened_resays.py tests the repeat with both forced aligners
    and generates these entries; hand entries carry an ear verdict. The
    correction names the
    word, the re-say onset, the following word's onset, and the exact flat
    source pair it was verified against. Its onsets are absolute times, so a
    source or clock change that moves the pair at all must fail the build
    rather than carry the verdict onto different audio.
    """
    if not requires_audio_verdict:
        raise ValueError("restore_flattened_resay requires an audio verdict")
    if sum(1 for seg in segs if seg[0] == position) != 1:
        raise ValueError(f"restore_flattened_resay expected one {position}")
    matches = [
        i
        for i in range(len(segs) - 1)
        if segs[i][0] == position and segs[i + 1][0] == position + 1
    ]
    if len(matches) != 1:
        raise ValueError(
            f"restore_flattened_resay expected {position},{position + 1}"
        )
    i = matches[0]
    word, following = segs[i], segs[i + 1]
    if [list(word), list(following)] != [list(seg) for seg in source_pair]:
        raise ValueError(
            f"restore_flattened_resay source pair is now {word} {following}, "
            f"not the verified {source_pair}"
        )
    # The re-say may begin on either side of qdc's boundary: qdc can hand
    # the breath before it to either word.
    if not word[1] < resay_start_ms < next_onset_ms < following[2]:
        raise ValueError(
            "restore_flattened_resay onsets fall outside the source pair "
            f"{word} {following}"
        )
    return [
        *[list(seg) for seg in segs[:i]],
        [position, word[1], resay_start_ms],
        [position, resay_start_ms, next_onset_ms],
        [position + 1, next_onset_ms, following[2]],
        *[list(seg) for seg in segs[i + 2 :]],
    ]


def retime_late_tail(segs, source_tail, starts, requires_audio_verdict=False):
    """Move a verse's closing words back onto the voice they were timed after.

    Quran.com's timings sometimes drift late toward a verse's end, so its last
    word is timed only in the reverb after the voice has stopped and the ink
    sits on the word before while the reciter says it (Hani 109:6 دِينِ: said
    2390-3630 ms, timed 3780-4135). Topology cannot show it; the audio can:
    tools/find_late_tails.py forces the stored sequence through both acoustic
    models over every delivered row and generates these entries where both
    put the closing words well before their timing, and the last word starts
    no earlier than the models hear the voice end.

    ``source_tail`` is the exact closing run it was verified against, from the
    first moved occurrence to the row's end; ``starts`` its corrected starts.
    The word before the run gives up the gap, each moved word ends where the
    next starts, and the last keeps its end (not pinned: the finalizer clips
    it to the file later, Hani 31:27). Positions, order and every other
    boundary are unchanged. Absolute times: any source or clock drift that
    moves the run fails the build rather than carry the verdict elsewhere.
    """
    if not requires_audio_verdict:
        raise ValueError("retime_late_tail requires an audio verdict")
    tail = [list(seg) for seg in source_tail]
    n = len(tail)
    if n == 0 or len(starts) != n:
        raise ValueError("retime_late_tail needs one corrected start per tail occurrence")
    # The last end is kept, and the timing finalizer clips it to the file only
    # after corrections run, so it is the one value the guard does not pin.
    current = [list(seg) for seg in segs[-n:]] if n < len(segs) else None
    if current is None or [s[:2] for s in current] != [s[:2] for s in tail] or current[:-1] != tail[:-1]:
        raise ValueError(f"retime_late_tail source tail is now {segs[-n:]}, not the verified {tail}")
    tail[-1][2] = current[-1][2]
    before = segs[-n - 1]
    starts = [int(start) for start in starts]
    if not (before[1] < starts[0] and all(a < b for a, b in zip(starts, starts[1:]))
            and starts[-1] < tail[-1][2]):
        raise ValueError("retime_late_tail starts must stay ordered inside the row")
    if any(new >= old[1] for new, old in zip(starts, tail)):
        raise ValueError("retime_late_tail only moves late starts earlier")
    ends = starts[1:] + [tail[-1][2]]
    return [
        *[list(seg) for seg in segs[:-n - 1]],
        [before[0], before[1], starts[0]],
        *[[seg[0], start, end] for seg, start, end in zip(tail, starts, ends)],
    ]


def apply_timing_corrections(
    timing_rows,
    corrections_dir=CORRECTIONS_DIR,
    only_reciter_ids=None,
    source_profile="legacy",
    phase="before_repairs",
):
    """Apply narrow typed verdicts that cannot be inferred from row topology."""
    phases = {"before_repairs", "after_repairs"}
    if phase not in phases:
        raise ValueError(f"unknown timing correction phase {phase!r}")
    by_key = {
        (rid, sid, ay): json.loads(segs) if isinstance(segs, str) else segs
        for rid, sid, ay, segs in timing_rows
    }
    applied = 0
    files = sorted(corrections_dir.glob("*.json")) if corrections_dir.is_dir() else []
    for path in files:
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError) as e:
            print(f"  !! cannot parse correction {path.name}: {e}", file=sys.stderr)
            sys.exit(1)
        for edit in payload.get("edits") or []:
            edit_phase = edit.get("phase", "before_repairs")
            if edit_phase not in phases:
                raise SystemExit(f"correction {path.name}: unknown phase {edit_phase!r}")
            if edit_phase != phase:
                continue
            key = (
                int(edit["reciterId"]),
                int(edit["surahId"]),
                int(edit["ayah"]),
            )
            if only_reciter_ids is not None and key[0] not in only_reciter_ids:
                continue
            if key not in by_key:
                print(
                    f"  !! correction {path.name}: source row "
                    f"{key[1]}:{key[2]} missing",
                    file=sys.stderr,
                )
                sys.exit(1)
            op = edit.get("op")
            try:
                if retire_authenticated_edit(edit, by_key[key], source_profile):
                    continue
                if op == "one_utterance":
                    by_key[key] = apply_one_utterance(
                        by_key[key], [int(p) for p in edit.get("positions") or []]
                    )
                elif op == "discard_false_same_position_lead":
                    by_key[key] = discard_false_same_position_lead(
                        by_key[key],
                        int(edit["position"]),
                        bool(edit.get("requiresAudioVerdict")),
                        edit.get("sourcePair"),
                    )
                elif op == "restore_flattened_resay":
                    by_key[key] = restore_flattened_resay(
                        by_key[key],
                        int(edit["position"]),
                        int(edit["resayStartMs"]),
                        int(edit["nextOnsetMs"]),
                        edit["sourcePair"],
                        bool(edit.get("requiresAudioVerdict")),
                    )
                elif op == "discard_unspoken_rewind_onset":
                    by_key[key] = discard_unspoken_rewind_onset(
                        by_key[key], edit["sourceWindow"], bool(edit.get("requiresAudioVerdict"))
                    )
                elif op == "retime_late_tail":
                    by_key[key] = retime_late_tail(
                        by_key[key], edit["sourceTail"], edit["starts"],
                        bool(edit.get("requiresAudioVerdict")),
                    )
                elif op == "merge_verified_word_split":
                    by_key[key] = merge_verified_word_split(
                        by_key[key], edit["sourcePair"], bool(edit.get("requiresAudioVerdict"))
                    )
                else:
                    raise ValueError(f"unknown op {op!r}")
            except ValueError as e:
                print(
                    f"  !! correction {path.name}: {key[1]}:{key[2]}: {e}",
                    file=sys.stderr,
                )
                sys.exit(1)
            applied += 1
    print(f"  typed corrections ({phase}): {applied} verdict(s) across {len(files)} file(s)")
    return [
        (rid, sid, ay, json.dumps(segs, separators=(",", ":")))
        for (rid, sid, ay), segs in sorted(by_key.items())
    ]


def apply_timing_repairs(
    timing_rows,
    word_counts,
    clock_offsets=None,
    durations=None,
    only_keys=None,
    only_kinds=None,
    skip_missing_boundary_keys=None,
    word_text=None,
    only_reciter_ids=None,
    references=None,
    file_clock_keys=None,
    source_profile="legacy",
):
    """Apply auto-generated CTC-arbitrated repairs (tools/timing_repairs/*.json)
    on top of the current source rows. Structural differences and their
    immediate neighbours use the repair; matching segments retain current
    timing so stale full-row patches cannot overwrite unrelated improvements.
    Repairs that erase an existing multi-position span-repeat are skipped.
    Substantial same-position re-says are restored per position, so an
    unrelated repair can still land without flattening a genuine repeat —
    unless quran-align witnesses that pair as a false lead, which only its
    own rebased rows can be asked about."""
    clock_offsets = clock_offsets or {}
    durations = durations or {}
    word_text = word_text or {}
    references = references or {}
    file_clock_keys = file_clock_keys or set()
    skip_missing_boundary_keys = skip_missing_boundary_keys or set()
    slug_by_id = {r[0]: r[1] for r in RECITERS}
    by_key = {(rid, sid, ay): segs for (rid, sid, ay, segs) in timing_rows}
    files = sorted(REPAIRS_DIR.glob("*.json")) if REPAIRS_DIR.is_dir() else []
    files = [f for f in files if not f.name.endswith(".flagged.json")]
    if not files:
        return timing_rows
    by_kind = {}
    applied = 0
    span_protected = 0
    peer_protected = 0
    rebased = 0
    clock_rejected = 0
    clock_untranslated = 0
    flush_collapsed = 0
    false_leads = 0
    for path in files:
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError) as e:
            print(f"  !! cannot parse repair {path.name}: {e}", file=sys.stderr)
            sys.exit(1)
        for edit in payload.get("edits") or []:
            rid, sid, ay = int(edit["reciterId"]), int(edit["surahId"]), int(edit["ayah"])
            if only_reciter_ids is not None and rid not in only_reciter_ids:
                continue
            if rid not in slug_by_id:
                print(f"  !! repair {path.name}: unknown reciterId {rid}", file=sys.stderr)
                sys.exit(1)
            n_words = word_counts.get((sid, ay))
            if n_words is None:
                print(f"  !! repair {path.name}: surah {sid} ayah {ay} not in corpus", file=sys.stderr)
                sys.exit(1)
            segs = []
            for s in edit.get("segments") or []:
                pos, start, end = int(s[0]), int(s[1]), int(s[2])
                if pos < 1 or pos > n_words or start < 0 or end <= start:
                    print(f"  !! repair {path.name}: surah {sid} ayah {ay} bad segment {s}", file=sys.stderr)
                    sys.exit(1)
                segs.append([pos, start, end])
            segs.sort(key=lambda s: s[1])
            key = (rid, sid, ay)
            offset = clock_offsets.get(key, 0)
            pre_raw = by_key.get(key)
            kind = edit.get("kind", "repair")
            if only_keys is not None and key not in only_keys:
                continue
            if only_kinds is not None and kind not in only_kinds:
                continue
            pre = json.loads(pre_raw) if isinstance(pre_raw, str) else pre_raw
            if retire_authenticated_edit(edit, pre, source_profile):
                continue
            # A boundary repair cannot create a missing position either. Defer
            # it when this row has a validated singleton-gap fallback; it is
            # replayed immediately after that fallback is admitted below.
            if kind == "boundary" and key in skip_missing_boundary_keys:
                continue
            if kind == "boundary":
                if pre_raw is None:
                    print(
                        f"  !! repair {path.name}: boundary source row {sid}:{ay} missing",
                        file=sys.stderr,
                    )
                    sys.exit(1)
                current = json.loads(pre_raw) if isinstance(pre_raw, str) else pre_raw
                try:
                    merged = sanitize_timing_row(
                        apply_boundary_repair(
                            current,
                            translate_segments(segs, offset),
                            edit.get("occurrence"),
                        )
                    )
                    if merged is None:
                        raise ValueError("clock translation collapses segment starts")
                except ValueError as e:
                    print(f"  !! repair {path.name}: surah {sid} ayah {ay}: {e}", file=sys.stderr)
                    sys.exit(1)
                by_key[key] = json.dumps(merged, separators=(",", ":"))
                by_kind[kind] = by_kind.get(kind, 0) + 1
                applied += 1
                continue
            if pre_raw is not None:
                pre = json.loads(pre_raw) if isinstance(pre_raw, str) else pre_raw
                if erases_span_repeat(pre, segs):
                    span_protected += 1
                    continue
            current = json.loads(pre_raw) if isinstance(pre_raw, str) else pre_raw or []
            collapsed = (
                segs if key in FLUSH_RESTORE_KEEP_INVENTED
                else collapse_invented_flush_repeats(current, segs)
            )
            if collapsed != segs:
                flush_collapsed += 1
                segs = collapsed
                if [s[0] for s in segs] == [s[0] for s in current]:
                    # Invented flush was the only structural change; keep qdc.
                    continue
            duration = durations.get(key)
            repair_clock = edit.get("clock")
            if repair_clock not in (None, "file"):
                raise RuntimeError(f"Unknown timing repair clock {repair_clock!r} for {key}")
            repair_has_file_clock = repair_clock == "file"
            merged = apply_clocked_timing_repair(
                current,
                segs,
                0 if repair_has_file_clock else offset,
                rebase=not repair_has_file_clock or key in file_clock_keys,
            )
            if offset and not fits_audio(merged, duration):
                # This repair was already written on the file clock: translating
                # it would run the ayah past the end of its own recording.
                untranslated = apply_clocked_timing_repair(current, segs, 0)
                if fits_audio(untranslated, duration):
                    merged = untranslated
                    clock_untranslated += 1
            if merged is current:
                # The translation collapsed the row; the source timings stand.
                clock_rejected += 1
                continue
            # Only a row rebased onto the everyayah clock can be compared with
            # quran-align; an abstained row is still on the source clock, where
            # the two sets of boundaries mean different instants.
            leads = (
                false_same_position_leads(
                    current, merged, references.get(key)
                )
                if kind == "unsplit" and key in file_clock_keys
                else []
            )
            merged, protected = preserve_peer_repeats(
                current, merged, unwitnessed={lead[0] for lead in leads}
            )
            peer_protected += protected
            if leads:
                merged = hand_lead_to_previous_word(merged, leads)
                false_leads += len(leads)
            merged = reject_reintroduced_orphans(current, merged)
            if merged != translate_segments(segs, offset):
                rebased += 1
            by_key[key] = json.dumps(merged, separators=(",", ":"))
            by_kind[kind] = by_kind.get(kind, 0) + 1
            applied += 1
    new_rows = [(rid, sid, ay, segs) for (rid, sid, ay), segs in sorted(by_key.items())]
    print(
        f"  repairs: {applied} ayah(s) across {len(files)} file(s), "
        f"{rebased} rebased, {span_protected} span-protected, "
        f"{peer_protected} peer repeat(s) preserved, "
        f"{clock_rejected} unsafe-clock skipped, "
        f"{clock_untranslated} kept on the file clock, "
        f"{flush_collapsed} invented flush restore(s) collapsed, "
        f"{false_leads} false same-position lead(s) returned — {by_kind}"
    )
    return new_rows


def offset_for_audio_onset(segs, onset_ms):
    """Hold the first wash until the first voiced sample of its everyayah file.

    Only the first boundary may move. If word two predates the measured voice,
    the row is on an unsafe clock and must fall back to a file-clock reference;
    onset evidence must never translate an entire uncertain row.
    """
    if not segs:
        return segs
    onset_ms = int(onset_ms)
    if len(segs) > 1 and onset_ms >= segs[1][1]:
        return None
    out = [list(seg) for seg in segs]
    out[0][1] = onset_ms
    if out[0][2] <= onset_ms:
        next_start = out[1][1] if len(out) > 1 else onset_ms + 1
        out[0][2] = max(onset_ms + 1, next_start)
    return out


def audio_evidence(evidence_dir=AUDIO_ONSETS_DIR):
    """Yield (path, reciter id, payload) for each measured-audio evidence file."""
    slug_by_id = {r[0]: r[1] for r in RECITERS}
    files = sorted(evidence_dir.glob("*.json")) if evidence_dir.is_dir() else []
    for path in files:
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
            rid = int(payload["reciterId"])
            slug = payload["reciterSlug"]
        except (OSError, json.JSONDecodeError, KeyError, TypeError, ValueError) as e:
            print(f"  !! audio evidence {path.name}: invalid file ({e})", file=sys.stderr)
            sys.exit(1)
        if slug_by_id.get(rid) != slug:
            print(
                f"  !! audio evidence {path.name}: reciter {rid}/{slug!r} does not match",
                file=sys.stderr,
            )
            sys.exit(1)
        yield path, rid, payload


def load_audio_durations(evidence_dir=AUDIO_ONSETS_DIR):
    """Playable length of every measured everyayah recording, keyed per ayah.

    This is the hard ceiling for a timing row: marks past the end of the file
    can never be reached, so a clock translation that crosses it is wrong.
    """
    durations = {}
    for path, rid, payload in audio_evidence(evidence_dir):
        for verse_key, raw_duration in (payload.get("durations") or {}).items():
            try:
                sid, ay = (int(part) for part in verse_key.split(":"))
                duration = int(raw_duration)
            except (AttributeError, TypeError, ValueError) as e:
                print(
                    f"  !! audio duration {path.name}: bad entry "
                    f"{verse_key!r}: {raw_duration!r} ({e})",
                    file=sys.stderr,
                )
                sys.exit(1)
            if duration <= 0:
                print(
                    f"  !! audio duration {path.name}: {verse_key} is {duration} ms",
                    file=sys.stderr,
                )
                sys.exit(1)
            durations[(rid, sid, ay)] = duration
    return durations


def load_audio_onsets(evidence_dir=AUDIO_ONSETS_DIR):
    """Measured first sustained voice, keyed by reciter and ayah."""
    onsets = {}
    for path, rid, payload in audio_evidence(evidence_dir):
        for verse_key, raw_onset in (payload.get("offsets") or {}).items():
            try:
                sid, ay = (int(part) for part in verse_key.split(":"))
                onset = int(raw_onset)
            except (AttributeError, TypeError, ValueError) as e:
                print(
                    f"  !! audio onset {path.name}: bad entry "
                    f"{verse_key!r}: {raw_onset!r} ({e})",
                    file=sys.stderr,
                )
                sys.exit(1)
            if onset < 0 or onset > MAX_AUDIO_ONSET_MS:
                print(
                    f"  !! audio onset {path.name}: {verse_key} onset "
                    f"{onset} ms out of range",
                    file=sys.stderr,
                )
                sys.exit(1)
            onsets[(rid, sid, ay)] = onset
    return onsets


def _complete_from_reference(segs, reference, n_words, same_clock):
    """Fill safe source holes from its file-clock witness, or use it whole."""
    if not segs:
        return reference
    present = {seg[0] for seg in segs}
    missing = set(range(1, n_words + 1)) - present
    if not missing:
        return [list(seg) for seg in segs]
    if not reference:
        return None
    if not same_clock:
        return [list(seg) for seg in reference]
    additions = [list(seg) for seg in reference if seg[0] in missing]
    if {seg[0] for seg in additions} != missing:
        return [list(seg) for seg in reference]
    completed = sorted([list(seg) for seg in segs] + additions, key=lambda seg: seg[1])
    if _repeat_signature(completed) != _repeat_signature(segs):
        return [list(seg) for seg in reference]
    return completed


def project_onto_reference(segs, reference):
    """Affine-fit repeat topology into the monotonic file-clock window."""
    if not segs or not reference:
        return None
    source_start, source_end = segs[0][1], segs[-1][2]
    target_start, target_end = reference[0][1], reference[-1][2]
    source_span = source_end - source_start
    target_span = target_end - target_start
    if source_span <= 0 or target_span <= 0:
        return None

    def project(value):
        return target_start + (value - source_start) * target_span // source_span

    out = [
        [pos, project(start), project(end)] for pos, start, end in segs
    ]
    starts = [seg[1] for seg in out]
    if starts != sorted(set(starts)) or any(seg[2] <= seg[1] for seg in out):
        return None
    return out


def normalize_timing_row(
    segs, onset_ms=None, duration_ms=None, monotonic_fallback=False
):
    """Return one playable file-clock row, or ``None`` when it cannot be safe."""
    if not segs:
        return None
    row = [list(seg) for seg in sorted(segs, key=lambda seg: seg[1])]
    starts = [seg[1] for seg in row]
    if starts != sorted(set(starts)):
        return None
    if onset_ms is not None:
        corrected = offset_for_audio_onset(row, onset_ms)
        if corrected is None and monotonic_fallback:
            corrected = translate_segments(row, onset_ms - row[0][1])
        if corrected is None:
            return None
        row = corrected
    row = trim_to_next_start(row)
    if duration_ms:
        if any(seg[1] >= duration_ms for seg in row):
            return None
        row[-1][2] = min(row[-1][2], duration_ms)
    if any(seg[1] < 0 or seg[2] <= seg[1] for seg in row):
        return None
    return row


def preserve_complete_repeat_topology(segs, n_words, onset_ms, duration_ms):
    """Keep a complete source re-say when only its final tail exceeds the MP3.

    Quran-align has one monotonic occurrence per word, so falling back to it
    would erase an audible multi-word re-say. A source row that already names
    every canonical word can stay on its own clock: normalization clips only
    its final fade to the measured recording. Incomplete sources stay on the
    reference path, because inserting missing words can change topology.
    """
    if not (
        _covers_all_words(segs, n_words)
        and multi_position_span_repeat(segs)
    ):
        return None
    return normalize_timing_row(segs, onset_ms, duration_ms)


def apply_audit_holds(timing_rows, onsets, holds_path=AUDIT_HOLDS_FILE):
    """Hold rows the dual-model forced-alignment audit refused to clear.

    The delta gate is fail-closed: a rebuilt row ships only when Arabic XLSR
    **and** MMS/uroman both score its candidate at least as well as the row we
    already ship (tools/timing_verdicts/README.md). A handful of rows fail that
    bar — the models are not persuaded, so the previously-evidenced row stands.

    This is a *hold*, not an override: it can only restore a payload the
    baseline database already shipped, never invent timings. The delta gate
    proves that — a held row that did not match the baseline byte-for-byte
    would still appear in the delta and still need its own verdict.
    """
    if not holds_path.is_file():
        return timing_rows, onsets, 0
    try:
        payload = json.loads(holds_path.read_text(encoding="utf-8"))
    except (OSError, json.JSONDecodeError) as e:
        print(f"  !! cannot parse {holds_path.name}: {e}", file=sys.stderr)
        sys.exit(1)
    held = {}
    for row in payload.get("rows") or []:
        key = (int(row["reciterId"]), int(row["surahId"]), int(row["ayah"]))
        if not row.get("reason"):
            print(f"  !! {holds_path.name}: {key} needs a reason", file=sys.stderr)
            sys.exit(1)
        held[key] = row
    if not held:
        return timing_rows, onsets, 0
    onsets = dict(onsets)
    out = []
    seen = set()
    for rid, sid, ay, segs in timing_rows:
        key = (rid, sid, ay)
        row = held.get(key)
        if row is None:
            out.append((rid, sid, ay, segs))
            continue
        seen.add(key)
        if row.get("segments") is None:
            continue  # the baseline shipped no row for this ayah either
        out.append((rid, sid, ay, json.dumps(row["segments"], separators=(",", ":"))))
        onsets[key] = int(row.get("audioOnsetMs", 0))
    for key, row in sorted(held.items()):
        if key in seen or row.get("segments") is None:
            continue
        # The rebuild dropped a row the baseline still ships: restore it.
        out.append((key[0], key[1], key[2], json.dumps(row["segments"], separators=(",", ":"))))
        onsets[key] = int(row.get("audioOnsetMs", 0))
    return sorted(out), onsets, len(held)


def finalize_timing_rows(
    timing_rows,
    word_counts,
    references,
    durations,
    onsets,
    file_clock_rows=None,
):
    """Complete, normalize, and physically validate every shippable timing row.

    A bad repeat-aware candidate falls back to complete quran-align timing.
    Only when neither candidate is playable is the row withheld, which makes
    the reader use honest whole-ayah highlighting.
    """
    file_clock_rows = file_clock_rows or set()
    current = {
        (rid, sid, ay): json.loads(segs) if isinstance(segs, str) else segs
        for rid, sid, ay, segs in timing_rows
    }
    out = []
    completed = 0
    projected = 0
    fallback = 0
    withheld = 0
    for key in sorted(current.keys() | references.keys()):
        rid, sid, ay = key
        n_words = word_counts.get((sid, ay))
        if n_words is None:
            continue
        source = current.get(key)
        reference = references.get(key)
        source_complete = _covers_all_words(source, n_words)
        projection = (
            project_onto_reference(source, reference)
            if source is not None and reference is not None
            else None
        )
        candidate = _complete_from_reference(
            source,
            reference,
            n_words,
            key in file_clock_rows,
        )
        if (
            source is not None
            and key not in file_clock_rows
            and not source_complete
            and projection is not None
        ):
            candidate = _complete_from_reference(
                projection, reference, n_words, True
            )
            projected += 1
        if candidate is not None and source is not None:
            completed += not source_complete
        normalized = normalize_timing_row(
            candidate, onsets.get(key), durations.get(key)
        )
        if normalized is None and projection is not None:
            projected_candidate = _complete_from_reference(
                projection, reference, n_words, True
            )
            normalized = normalize_timing_row(
                projected_candidate, onsets.get(key), durations.get(key)
            )
            projected += normalized is not None
        if not _covers_all_words(normalized, n_words):
            normalized = normalize_timing_row(
                reference,
                onsets.get(key),
                durations.get(key),
                monotonic_fallback=True,
            )
            fallback += normalized is not None
        if not _covers_all_words(normalized, n_words):
            withheld += 1
            continue
        out.append((rid, sid, ay, json.dumps(normalized, separators=(",", ":"))))
    print(
        f"  timing finalizer: {completed} row(s) completed, "
        f"{projected} topology projection(s), "
        f"{fallback} monotonic fallback(s), {withheld} withheld"
    )
    shipped = {(rid, sid, ay) for rid, sid, ay, _ in out}
    return out, {key: onset for key, onset in onsets.items() if key in shipped}


def apply_timing_overrides(
    timing_rows, reciter_rows, word_counts, word_text, alignment_references=None
):
    """Apply every JSON file in tools/timing_overrides/ on top of the built
    timing rows, replacing or adding (reciter, surah, ayah) rows.

    The patch shape is exactly what the in-app Timings Lab exports (see
    docs/TIMINGS_LAB.md):

      {"schema": 1, "device": "...", "appVersion": "...",
       "edits": [
         {"reciterId": 1, "reciterSlug": "Alafasy_128kbps",
          "surahId": 2, "ayah": 14,
          "segments": [[pos, start_ms, end_ms], ...]}, ...]}

    Positions and suspicious adjacent duration/word-length ratios are
    validated; either fails the build rather than shipping a bad patch.
    Ear-verified pacing outliers may be listed in ``reviewedShortPositions``;
    independent-source conflicts use ``reviewedBoundaryPositions``.
    Slug mismatches warn but still apply — the reciterId is authoritative.
    """
    slug_by_id = {r[0]: r[1] for r in RECITERS}
    by_key = {(rid, sid, ay): segs for (rid, sid, ay, segs) in timing_rows}
    alignment_references = alignment_references or {}
    applied = 0
    files = sorted(OVERRIDES_DIR.glob("*.json")) if OVERRIDES_DIR.is_dir() else []
    if not files:
        return timing_rows, reciter_rows
    for path in files:
        try:
            payload = json.loads(path.read_text(encoding="utf-8"))
        except (OSError, json.JSONDecodeError) as e:
            print(f"  !! cannot parse override {path.name}: {e}", file=sys.stderr)
            sys.exit(1)
        for edit in payload.get("edits") or []:
            try:
                rid = int(edit["reciterId"])
                sid = int(edit["surahId"])
                ay = int(edit["ayah"])
            except (KeyError, TypeError, ValueError) as e:
                print(f"  !! override {path.name}: missing reciterId/surahId/ayah ({e})", file=sys.stderr)
                sys.exit(1)
            expected_slug = slug_by_id.get(rid)
            if expected_slug is None:
                print(f"  !! override {path.name}: unknown reciterId {rid}", file=sys.stderr)
                sys.exit(1)
            slug = edit.get("reciterSlug")
            if slug and slug != expected_slug:
                print(f"  !  override {path.name}: reciterSlug {slug!r} != {expected_slug!r} for id {rid}; applying by id")
            n_words = word_counts.get((sid, ay))
            if n_words is None:
                print(f"  !! override {path.name}: surah {sid} ayah {ay} not in corpus", file=sys.stderr)
                sys.exit(1)
            raw = edit.get("segments") or []
            if not raw:
                print(f"  !! override {path.name}: surah {sid} ayah {ay} has no segments", file=sys.stderr)
                sys.exit(1)
            segs = []
            for s in raw:
                if len(s) < 3:
                    print(f"  !! override {path.name}: segment {s} needs [pos, start, end]", file=sys.stderr)
                    sys.exit(1)
                pos, start, end = int(s[0]), int(s[1]), int(s[2])
                if pos < 1 or pos > n_words:
                    print(f"  !! override {path.name}: surah {sid} ayah {ay} position {pos} out of [1,{n_words}]", file=sys.stderr)
                    sys.exit(1)
                if start < 0 or end <= start:
                    print(f"  !! override {path.name}: surah {sid} ayah {ay} segment {s} has bad start/end", file=sys.stderr)
                    sys.exit(1)
                segs.append([pos, start, end])
            segs.sort(key=lambda s: s[1])
            reviewed = {int(pos) for pos in edit.get("reviewedShortPositions", [])}
            words = word_text[(sid, ay)]
            unreviewed = [
                outlier for outlier in suspicious_pacing(segs, words)
                if outlier[0][0] not in reviewed
            ]
            if unreviewed:
                for fast, fast_word, fast_units, slow, slow_word, slow_units in unreviewed:
                    fast_ms, slow_ms = fast[2] - fast[1], slow[2] - slow[1]
                    print(
                        f"  !! override {path.name}: surah {sid} ayah {ay} "
                        f"position {fast[0]} {fast_word} has {fast_ms} ms/{fast_units} letters "
                        f"beside position {slow[0]} {slow_word} with {slow_ms} ms/{slow_units} letters",
                        file=sys.stderr,
                    )
                print(
                    "     Re-listen and fix the boundary, or add the intentional "
                    "position to reviewedShortPositions after ear verification.",
                    file=sys.stderr,
                )
                sys.exit(1)
            key = (rid, sid, ay)
            sources = {}
            if key in by_key:
                sources["bundled"] = json.loads(by_key[key])
            if key in alignment_references:
                sources["quran-align"] = alignment_references[key]
            reviewed_boundaries = {
                int(pos) for pos in edit.get("reviewedBoundaryPositions", [])
            }
            conflicts = [
                conflict for conflict in boundary_conflicts(segs, sources)
                if conflict[0] not in reviewed_boundaries
            ]
            if conflicts:
                for pos, start, evidence in conflicts:
                    detail = ", ".join(
                        f"{name} {delta:+.0f} ms"
                        f" ({boundary_evidence(delta)}, "
                        f"weight {BOUNDARY_SOURCE_WEIGHTS.get(name, 1)})"
                        for name, delta in evidence.items()
                    )
                    print(
                        f"  !! override {path.name}: surah {sid} ayah {ay} "
                        f"boundary {pos - 1}->{pos} at {start} ms: {detail}",
                        file=sys.stderr,
                    )
                print(
                    "     Re-listen to each boundary; if intentional, add its "
                    "destination position to reviewedBoundaryPositions.",
                    file=sys.stderr,
                )
                sys.exit(1)
            by_key[key] = json.dumps(segs, separators=(",", ":"))
            applied += 1
            print(f"  override {path.name}: {expected_slug} surah {sid} ayah {ay} -> {len(segs)} segments")
    new_rows = [(rid, sid, ay, segs) for (rid, sid, ay), segs in sorted(by_key.items())]
    # A reciter with any timing row (DB or override) offers word highlighting.
    has = {rid for (rid, _sid, _ay, _segs) in new_rows}
    new_reciter_rows = [
        (r[0], r[1], r[2], r[3], 1 if r[0] in has else r[4]) for r in reciter_rows
    ]
    print(f"  overrides: {applied} ayah(s) across {len(files)} file(s)")
    return new_rows, new_reciter_rows


DDL = """
CREATE TABLE surahs (
  id INTEGER PRIMARY KEY,
  name_arabic TEXT NOT NULL,
  name_transliteration TEXT NOT NULL,
  name_translation TEXT NOT NULL,
  revelation_place TEXT NOT NULL,
  ayah_count INTEGER NOT NULL
);
CREATE TABLE ayahs (
  surah_id INTEGER NOT NULL,
  ayah_number INTEGER NOT NULL,
  text_uthmani TEXT NOT NULL,
  translation_en TEXT NOT NULL,
  page INTEGER NOT NULL,
  PRIMARY KEY (surah_id, ayah_number)
);
CREATE TABLE words (
  surah_id INTEGER NOT NULL,
  ayah_number INTEGER NOT NULL,
  position INTEGER NOT NULL,
  arabic TEXT NOT NULL,
  translation_en TEXT NOT NULL,
  transliteration TEXT NOT NULL,
  qcf_v2 TEXT NOT NULL,
  qcf_page INTEGER NOT NULL,
  qcf_line INTEGER NOT NULL,
  qcf_span_end INTEGER NOT NULL,
  PRIMARY KEY (surah_id, ayah_number, position)
);
CREATE TABLE reciters (
  id INTEGER PRIMARY KEY,
  slug TEXT NOT NULL,
  name TEXT NOT NULL,
  style TEXT NOT NULL,
  has_timings INTEGER NOT NULL,
  riwaya TEXT NOT NULL
);
CREATE TABLE riwaya_words (
  riwaya TEXT NOT NULL,
  surah_id INTEGER NOT NULL,
  ayah_number INTEGER NOT NULL,
  position INTEGER NOT NULL,
  arabic TEXT NOT NULL,
  PRIMARY KEY (riwaya, surah_id, ayah_number, position)
) WITHOUT ROWID;
CREATE TABLE audio_clips (
  reciter_id INTEGER NOT NULL,
  surah_id INTEGER NOT NULL,
  ayah_number INTEGER NOT NULL,
  source_url TEXT NOT NULL,
  source_bytes INTEGER NOT NULL,
  start_byte INTEGER NOT NULL,
  end_byte INTEGER NOT NULL,
  lead_bytes INTEGER NOT NULL,
  trim_samples INTEGER NOT NULL,
  PRIMARY KEY (reciter_id, surah_id, ayah_number)
) WITHOUT ROWID;
CREATE TABLE timings (
  reciter_id INTEGER NOT NULL,
  surah_id INTEGER NOT NULL,
  ayah_number INTEGER NOT NULL,
  segments TEXT NOT NULL,
  audio_onset_ms INTEGER NOT NULL,
  PRIMARY KEY (reciter_id, surah_id, ayah_number)
);
CREATE TABLE word_morphology (
  surah_id INTEGER NOT NULL,
  ayah_number INTEGER NOT NULL,
  position INTEGER NOT NULL,
  root TEXT NOT NULL,
  lemma TEXT NOT NULL,
  pos TEXT NOT NULL,
  features TEXT NOT NULL,
  PRIMARY KEY (surah_id, ayah_number, position)
);
CREATE TABLE roots (
  root TEXT PRIMARY KEY,
  occurrence_count INTEGER NOT NULL
);
CREATE TABLE root_occurrences (
  root TEXT NOT NULL,
  surah_id INTEGER NOT NULL,
  ayah_number INTEGER NOT NULL,
  position INTEGER NOT NULL,
  PRIMARY KEY (root, surah_id, ayah_number, position)
);
CREATE TABLE data_provenance (
  key TEXT PRIMARY KEY NOT NULL,
  value TEXT NOT NULL
);
"""


# Buckwalter extended → Arabic (letters used in QAC ROOT:/LEM: values).
_BW_TO_AR = {
    "'": "ء",
    "|": "آ",
    ">": "أ",
    "&": "ؤ",
    "<": "إ",
    "}": "ئ",
    "A": "ا",
    "b": "ب",
    "t": "ت",
    "v": "ث",
    "j": "ج",
    "H": "ح",
    "x": "خ",
    "d": "د",
    "*": "ذ",
    "r": "ر",
    "z": "ز",
    "s": "س",
    "$": "ش",
    "S": "ص",
    "D": "ض",
    "T": "ط",
    "Z": "ظ",
    "E": "ع",
    "g": "غ",
    "f": "ف",
    "q": "ق",
    "k": "ك",
    "l": "ل",
    "m": "م",
    "n": "ن",
    "h": "ه",
    "w": "و",
    "y": "ي",
    "Y": "ى",
    "p": "ة",
    "{": "ٱ",
    "`": "ٰ",
    "^": "ٓ",
    "@": "\u06df",  # small high rounded zero
    "#": "\u0654",  # hamza above
    ":": "ۜ",
    '"': "\u06e0",  # small high rectangular zero
    "[": "ۢ",
    ";": "ۣ",
    ",": "ۥ",
    ".": "\u06e6",  # small yeh
    "!": "\u06e8",  # small high noon
    "-": "-",
    "_": "ـ",
    "~": "ّ",
    "o": "ْ",
    "a": "َ",
    "u": "ُ",
    "i": "ِ",
    "F": "ً",
    "N": "ٌ",
    "K": "ٍ",
}


def buckwalter_to_arabic(text: str) -> str:
    """Decode a Buckwalter (extended) string to Arabic letters."""
    return "".join(_BW_TO_AR.get(ch, ch) for ch in text)


def _feature_map(features: str) -> dict[str, str]:
    out = {}
    for part in features.split("|"):
        if ":" in part:
            k, _, v = part.partition(":")
            out[k] = v
        elif part:
            out[part] = ""
    return out


# Verses where the Quranic Arabic Corpus counts words differently from our text:
# (our first word, how many of ours, its first word, how many of its).
QAC_TOPOLOGY_RULES = {
    (2, 72): (4, 2, 4, 1),  # only where the text still splits that word (split_2_72)
    (2, 181): (3, 2, 3, 1),
    (8, 6): (4, 2, 4, 1),
    (13, 37): (8, 2, 8, 1),
    (15, 7): (1, 1, 1, 2),
    (27, 20): (4, 1, 4, 2),
    (36, 22): (1, 1, 1, 2),
    (37, 130): (3, 2, 3, 1),
    (37, 164): (1, 1, 1, 2),
    (41, 47): (25, 1, 25, 2),
}


def on_our_words(words, n_words, rule):
    """One verse's QAC words ({number: segments}) keyed by our word positions.

    Where we have two words for its one, each takes its own segment (بَعۡدَ مَا), or
    both take the only one there is (إِلۡ يَاسِينَ). Where we have one for its two, the
    word holds the segments of both and is known by the first word's stem."""
    if len(words) == n_words:
        return words
    if rule is None:
        raise SystemExit(f"QAC has {len(words)} words where our text has {n_words}")
    ours, our_count, theirs, their_count = rule
    if len(words) - their_count + our_count != n_words:
        raise SystemExit(f"QAC topology rule {rule} does not fit {len(words)} words to {n_words}")
    out = {}
    for w, segs in words.items():
        if w < theirs:
            out[w] = segs
        elif w >= theirs + their_count:
            out[w + our_count - their_count] = segs
    if their_count == 1:
        segs = sorted(words[theirs], key=lambda x: x[0])
        out[ours] = segs[:1]
        out[ours + 1] = segs[1:] or segs
    else:
        out[ours] = [
            (w * 100 + seg, tag, features)
            for w in range(theirs, theirs + their_count)
            for seg, tag, features in words[w]
        ]
    return out


def load_qac_morphology(path: Path, word_counts: dict) -> tuple[list, list, list]:
    """Collapse QAC sub-word segments onto our space-split word positions.

    Returns (word_morphology_rows, roots_rows, root_occurrence_rows).
    """
    # (s,a,w) -> list of (seg, tag, features)
    by_verse: dict[tuple[int, int], dict[int, list]] = {}
    with path.open(encoding="utf-8", newline="") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#") or line.startswith("LOCATION"):
                continue
            parts = line.split("\t")
            if len(parts) < 4:
                continue
            loc, _form, tag, features = parts[0], parts[1], parts[2], parts[3]
            m = re.match(r"\((\d+):(\d+):(\d+):(\d+)\)", loc)
            if not m:
                continue
            s, a, w, seg = (int(m.group(1)), int(m.group(2)), int(m.group(3)), int(m.group(4)))
            by_verse.setdefault((s, a), {}).setdefault(w, []).append((seg, tag, features))

    morph_rows = []
    occ_rows = []
    root_counts: dict[str, int] = {}
    for (s, a), n in word_counts.items():
        by_word = on_our_words(by_verse[s, a], n, QAC_TOPOLOGY_RULES.get((s, a)))
        for pos in range(1, n + 1):
            segs = sorted(by_word[pos], key=lambda x: x[0])
            # Prefer the STEM segment for root/lemma/POS; else first with ROOT.
            stem = next((x for x in segs if x[2].startswith("STEM") or "POS:" in x[2]), None)
            if stem is None:
                stem = next((x for x in segs if "ROOT:" in x[2]), segs[0])
            _seg, tag, features = stem
            fmap = _feature_map(features)
            root_bw = fmap.get("ROOT", "")
            lemma_bw = fmap.get("LEM", "")
            pos_tag = fmap.get("POS", tag)
            root_ar = buckwalter_to_arabic(root_bw) if root_bw else ""
            lemma_ar = buckwalter_to_arabic(lemma_bw) if lemma_bw else ""
            # Keep a compact leftover feature string (drop keys we already lifted).
            leftover = "|".join(
                p for p in features.split("|")
                if p and not p.startswith("POS:") and not p.startswith("LEM:")
                and not p.startswith("ROOT:") and p != "STEM"
            )
            morph_rows.append((s, a, pos, root_ar, lemma_ar, pos_tag, leftover))
            if root_ar:
                root_counts[root_ar] = root_counts.get(root_ar, 0) + 1
                occ_rows.append((root_ar, s, a, pos))

    roots_rows = [(r, c) for r, c in sorted(root_counts.items())]
    print(
        f"  morphology rows: {len(morph_rows)}; roots: {len(roots_rows)}; "
        f"occurrences: {len(occ_rows)}"
    )
    return morph_rows, roots_rows, occ_rows


def write_morphology(db: sqlite3.Connection, morph_rows, roots_rows, occ_rows):
    db.executemany(
        "INSERT INTO word_morphology VALUES (?,?,?,?,?,?,?)",
        morph_rows,
    )
    db.executemany("INSERT INTO roots VALUES (?,?)", roots_rows)
    db.executemany(
        "INSERT INTO root_occurrences VALUES (?,?,?,?)",
        occ_rows,
    )
    db.execute(
        "CREATE INDEX IF NOT EXISTS idx_morph_ayah ON word_morphology(surah_id, ayah_number)"
    )
    db.execute(
        "CREATE INDEX IF NOT EXISTS idx_root_occ ON root_occurrences(root)"
    )


def load_reviewed_timing_baseline(path=OUT):
    """Retain the accepted timing table unless a maintainer requests a refresh."""
    if not path.exists():
        return None
    db = sqlite3.connect(f"file:{path}?mode=ro", uri=True)
    try:
        provenance = dict(db.execute("SELECT key,value FROM data_provenance"))
        if provenance.get("qdc_delivery") not in (QF_DELIVERY, QF_RUNTIME_DELIVERY):
            return None
        timing_rows = [
            (rid, s, a, json.dumps(one_word_2_72((s, a), json.loads(segments), WORDS_IN_2_72),
                                   separators=(",", ":")) if (s, a) == (2, 72) else segments)
            for rid, s, a, segments in db.execute(
                "SELECT reciter_id,surah_id,ayah_number,segments FROM timings"
            )
        ]
        audio_onsets = {
            (rid, surah, ayah): onset
            for rid, surah, ayah, onset in db.execute(
                "SELECT reciter_id,surah_id,ayah_number,audio_onset_ms FROM timings"
            )
            if onset
        }
        reciters = list(db.execute("SELECT id,slug,name,style,has_timings FROM reciters"))
        return timing_rows, reciters, audio_onsets
    finally:
        db.close()


def declared_reciter_rows(timing_rows):
    """Materialize the declared catalog and derive highlight support."""
    timed_ids = {row[0] for row in timing_rows}
    return [
        (rid, slug, name, style, int(rid in timed_ids))
        for rid, slug, name, style in RECITERS
    ]


def authenticated_evidence_problem(change):
    """Enforce the acoustic criteria used to review this source transition."""
    before, after = change["old"], change["new"]
    evidence = change["verdict"]["evidence"]
    models = evidence["models"]
    topology = change["kinds"] == ["topology"]
    metric = "viterbiLogProbabilityPerFrame" if topology else "meanAbsStartResidualMs"

    def finite(value):
        return isinstance(value, (int, float)) and not isinstance(value, bool) and math.isfinite(value)

    if before is None or after is None or change["kinds"] not in (["topology"], ["timestamp"]):
        return "new, withheld, or onset changes need a separate review"
    if (len(models) != 2 or
            {model.get("name") for model in models} != {"arabic-xlsr-ctc", "mms-uroman-ctc"} or
            any(model.get("metric") != metric or
                not all(finite(model.get(field)) for field in ("baselineScore", "candidateScore")) or
                model["candidateScore"] < model["baselineScore"] for model in models)):
        return "independent model witnesses regress or use the wrong metric"
    if topology:
        opcodes = difflib.SequenceMatcher(
            a=[s[0] for s in before["segments"]], b=[s[0] for s in after["segments"]],
            autojunk=False,
        ).get_opcodes()
        has_new_occurrence = any(tag != "equal" and start < end for tag, _, _, start, end in opcodes)
        has_removed_occurrence = any(tag != "equal" and start < end for tag, start, end, _, _ in opcodes)
        if any(model["candidateScore"] - model["baselineScore"] <= 0.001 or
               (has_new_occurrence and
                (not finite(model.get("newOccurrenceMinLabelProbability")) or
                 not 0.5 <= model["newOccurrenceMinLabelProbability"] <= 1)) for model in models):
            return "topology preference or new-occurrence confidence is insufficient"
        if has_removed_occurrence:
            from word_split_evidence import ownership_problem
            from orphan_reassignment_evidence import orphan_reassignment_problem
            from rewind_run_evidence import rewind_run_problem

            for model in models:
                confidence = model.get("removedOccurrenceMaxLabelProbability")
                if not finite(confidence) or not 0 <= confidence <= 1:
                    return "a removed occurrence is heard or lacks baseline confidence on either model"
                if confidence < 0.5:
                    continue
                # A label ordinal can disappear while its confident phonetic
                # frames remain in the candidate's held word/adjacent speech.
                # Exact held-word merges, disconnected interior orphans and
                # runs dropped before a rewind have separate frame proofs; none
                # can discard confident speech the candidate does not retain.
                if (ownership_problem(before["segments"], after["segments"], model) is not None and
                        orphan_reassignment_problem(before["segments"], after["segments"], model) is not None and
                        rewind_run_problem(before["segments"], after["segments"], model) is not None):
                    return "a removed occurrence is heard or lacks baseline confidence on either model"
    elif (all(old[1] == new[1] for old, new in zip(before["segments"], after["segments"])) or
          any(not finite(model.get(field)) or model[field] < 0
              for model in models for field in ("baselineResidualMs", "candidateResidualMs")) or
          any(model["baselineScore"] != -model["baselineResidualMs"] or
              model["candidateScore"] != -model["candidateResidualMs"] for model in models)):
        return "end-only changes or invalid start residuals lack boundary evidence"
    waveform = evidence.get("waveform", {})
    duration = waveform.get("decodedDurationMs")
    if (not finite(duration) or duration <= 0 or
            waveform.get("boundsWithinTolerance") is not True or
            waveform.get("durationToleranceMs") != 50 or
            waveform.get("voicedEndToleranceMs") != 250 or
            waveform.get("voicedTailCutRisks") != [] or
            not all(0 <= seg[1] < seg[2] <= duration + 50 for seg in after["segments"])):
        return "decoded waveform physics are missing or veto the candidate"
    return None


def apply_authenticated_verdicts(timing_rows, onsets, baseline_path):
    """Accept reviewed deltas; restore every rejected row from the private baseline."""
    from timing_delta import (
        build_delta, load_verdict_ledger, make_payload, payload_hash,
        read_timing_rows, rejected_changes, topology_hash,
    )

    slug_by_id = {rid: slug for rid, slug, _, _ in RECITERS}
    own_aligned = {slug_by_id[rid] for rid in OWN_ALIGNMENT_IDS if rid not in QDC_REPEAT_RECITERS}
    baseline = {key: row for key, row in read_timing_rows(baseline_path).items() if key[0] not in own_aligned}
    id_by_slug = {slug: rid for rid, slug in slug_by_id.items()}
    # Independent voices added after the baseline have nothing here to compare with, and
    # the ones it holds from before we aligned them ourselves are not what we ship any more.
    # They are never runtime-published (runtime_pack exports only the QF voices);
    # the release database's own delta gate reviews them. Every other voice
    # the baseline holds, independent or QF, still needs a verdict for any change.
    baseline_voices = {slug for slug, _, _ in baseline}
    unbaselined, unbaselined_onsets = [], {}
    candidate = {}
    for rid, surah, ayah, value in timing_rows:
        row = json.loads(value) if isinstance(value, str) else value
        if rid not in QDC_REPEAT_RECITERS and slug_by_id[rid] not in baseline_voices:
            unbaselined.append((rid, surah, ayah, json.dumps(row, separators=(",", ":"))))
            if onsets.get((rid, surah, ayah)):
                unbaselined_onsets[(rid, surah, ayah)] = onsets[(rid, surah, ayah)]
            continue
        key = (slug_by_id[rid], surah, ayah)
        if key in candidate:
            raise SystemExit(f"duplicate authenticated timing row: {key}")
        payload = make_payload(row, int(onsets.get((rid, surah, ayah), 0)))
        candidate[key] = {
            **payload, "payloadHash": payload_hash(payload),
            "topologyHash": topology_hash(row),
        }
    metadata = json.loads(QF_VERDICTS_FILE.read_text())
    if (metadata.get("schemaVersion") != 1 or metadata.get("sourceProfile") != "authenticated" or
            metadata.get("baselineDbSha256") != QF_TIMING_BASELINE_SHA256 or
            metadata.get("sourceHashes") != {str(key): value for key, value in QF_SOURCE_SHA256.items()}):
        raise SystemExit("authenticated verdict source profile or baseline is stale")
    ledger = load_verdict_ledger(QF_VERDICTS_FILE)
    changes = build_delta(baseline, candidate, ledger)["changes"]
    rejected = {change["key"]: reason for change, reason in rejected_changes(changes)}
    held = 0
    for change in changes:
        entry = change["verdict"]
        before, after = change["old"], change["new"]
        if (not entry or entry.get("kinds") != change["kinds"] or
                entry.get("baselinePayloadHash") != (before["payloadHash"] if before else None) or
                entry.get("candidatePayloadHash") != (after["payloadHash"] if after else None)):
            raise SystemExit(f"unreviewed or stale authenticated timing delta: {change['key']}")
        if entry["verdict"] == "accept":
            if change["key"] in rejected:
                raise SystemExit(f"invalid authenticated verdict: {change['key']}: {rejected[change['key']]}")
            if problem := authenticated_evidence_problem(change):
                raise SystemExit(f"invalid authenticated acoustic verdict: {change['key']}: {problem}")
            continue
        if entry["verdict"] != "hold" or not entry.get("reason"):
            raise SystemExit(f"authenticated rejected row needs a reviewed hold: {change['key']}")
        key = (change["reciter"], change["surah"], change["ayah"])
        if key in baseline:
            candidate[key] = baseline[key]
        else:
            candidate.pop(key, None)
        held += 1
    rows, accepted_onsets = [], {}
    for (slug, surah, ayah), payload in sorted(candidate.items()):
        rid = id_by_slug[slug]
        rows.append((rid, surah, ayah, json.dumps(payload["segments"], separators=(",", ":"))))
        if payload["audioOnsetMs"]:
            accepted_onsets[(rid, surah, ayah)] = payload["audioOnsetMs"]
    print(f"[authenticated verdicts] {len(changes) - held} accepted, {held} held at the exact baseline")
    if unbaselined:
        print(f"[authenticated verdicts] {len(unbaselined)} row(s) of independent voices "
              "absent from the baseline left to the release delta gate")
    return sorted(rows + unbaselined), {**accepted_onsets, **unbaselined_onsets}


def main(argv=None):
    global CACHE
    ap = argparse.ArgumentParser()
    ap.add_argument("--skip-timings", action="store_true")
    timing_mode = ap.add_mutually_exclusive_group()
    timing_mode.add_argument(
        "--quran-align-only",
        action="store_true",
        help="omit repeat topology and build only the quran-align fallback",
    )
    timing_mode.add_argument(
        "--refresh-qdc-timings",
        action="store_true",
        help="regenerate repeat rows for explicit full-corpus review",
    )
    timing_mode.add_argument(
        "--qf-snapshots", type=Path,
        help="private backend build from reviewed authenticated Content Sync snapshots",
    )
    ap.add_argument("--output", type=Path, help="explicit candidate output database")
    ap.add_argument("--timing-baseline", type=Path, help="private reviewed timing baseline for authenticated builds")
    ap.add_argument("--source-cache", type=Path, help="local cache of pinned build-time sources")
    ap.add_argument(
        "--include-quran-com-content",
        action="store_true",
        help="build a local parity candidate with Quran.com word/QCF fields",
    )
    args = ap.parse_args(argv)
    if args.source_cache:
        CACHE = args.source_cache
    output = args.output or OUT
    source_profile = "authenticated" if args.qf_snapshots else "legacy"
    if args.qf_snapshots:
        if args.skip_timings or args.output is None or args.timing_baseline is None:
            ap.error("--qf-snapshots requires --output and --timing-baseline, with timings enabled")
        if (ROOT.resolve() in output.resolve().parents or output.resolve() == ROOT.resolve() or
                output.resolve() == args.timing_baseline.resolve()):
            ap.error("authenticated timing output must be private, outside the repository and baseline")
        verify_source(args.timing_baseline, QF_TIMING_BASELINE_SHA256, "reviewed private timing baseline")
    elif args.timing_baseline:
        ap.error("--timing-baseline requires --qf-snapshots")
    if ((args.refresh_qdc_timings or args.quran_align_only) and
            (args.output is None or ROOT.resolve() in output.resolve().parents or
             output.resolve() == ROOT.resolve())):
        ap.error("timing audits require an explicit private --output outside the repository")
    include_qdc_timings = args.refresh_qdc_timings or bool(args.qf_snapshots)

    print("[1/6] fetching text + metadata (quran-json)")
    qj = fetch(QURAN_JSON_TGZ, "quran-json.tgz")
    # The private Quran.com views go only to versions whose 2:72 has 11 words, and
    # their reviewed repairs, verdicts and baseline are numbered that way.
    surahs, ayahs = load_text_and_meta(qj, split_2_72=include_qdc_timings)
    assert len(surahs) == 114 and len(ayahs) == 6236, "unexpected corpus shape"

    if args.include_quran_com_content:
        print("[2/6] fetching word-by-word gloss")
        wbw_tgz = fetch(WBW_TGZ, "wbw.tgz")
        wbw, page_of = load_wbw(wbw_tgz)

        print("[3/6] fetching QCF V2 mushaf layout")
        qcf_v2 = load_qcf_v2_layout()
        assert_qcf_v2_runs(qcf_v2)
        print(f"  qcf v2 ayahs: {len(qcf_v2)}")
    else:
        print("[2/6] Quran.com word data excluded (runtime cache only)")
        print("[3/6] Quran.com QCF layout excluded (runtime cache only)")
        wbw, page_of, qcf_v2 = {}, {}, {}

    print("[4/6] building words table")
    words = []
    gloss_mismatch = []
    for (s, a), (text, _tr) in sorted(ayahs.items()):
        arabic_words = text.split()
        glosses = wbw.get((s, a), [])
        if args.include_quran_com_content and len(glosses) != len(arabic_words):
            gloss_mismatch.append((s, a, len(arabic_words), len(glosses)))
        try:
            qcf_aligned = (
                align_qcf_words(arabic_words, qcf_v2.get((s, a), []), s, a)
                if args.include_quran_com_content
                else {}
            )
        except ValueError as e:
            print(f"  !! {e}", file=sys.stderr)
            sys.exit(1)
        for i, w in enumerate(arabic_words):
            g, t = glosses[min(i, len(glosses) - 1)] if glosses else ("", "")
            qcf = qcf_aligned.get(i + 1)
            if qcf is None:
                qcf = ("", 0, 0, i + 1)
            words.append((s, a, i + 1, w, g, t, qcf[0], qcf[1], qcf[2], qcf[3]))
    print(f"  words: {len(words)}; gloss count mismatches (clamped): {len(gloss_mismatch)}")
    for m in gloss_mismatch:
        print(f"    surah {m[0]} ayah {m[1]}: text={m[2]} wbw={m[3]}")

    print("[4a/6] fetching the ad-Duri text")
    duri_zip = fetch(riwaya_text.DURI_URL, "quran-data-duri-2.0.zip")
    verify_source(duri_zip, riwaya_text.DURI_SHA256, "King Fahd Complex ad-Duri text")
    slots = [row[:4] for row in words]
    # The private views number 2:72 as older versions do, and none of those shows ad-Duri.
    riwaya_rows = [] if include_qdc_timings else riwaya_text.differing_rows(
        riwaya_text.DURI, slots, riwaya_text.on_slots(slots, riwaya_text.load_duri_surahs(duri_zip)))
    print(f"  ad-Duri writes {len(riwaya_rows)} words otherwise")

    word_counts = {}
    word_text = {}
    for s, a, pos, arabic, *_ in words:
        word_counts[(s, a)] = max(word_counts.get((s, a), 0), pos)
        word_text.setdefault((s, a), {})[pos] = arabic

    print("[4b/6] fetching Quranic Arabic Corpus morphology")
    qac_path = fetch(QAC_MORPHOLOGY_URL, "quranic-corpus-morphology-0.4.txt")
    morph_rows, roots_rows, occ_rows = load_qac_morphology(qac_path, word_counts)

    timing_rows = []
    reciter_rows = []
    alignment_references = {}
    timing_clock_offsets = {}
    file_clock_rows = set()
    singleton_gap_candidates = {}
    audio_durations = load_audio_durations()
    audio_onsets = load_audio_onsets()
    reviewed_baseline = (
        None
        if args.skip_timings or args.quran_align_only or include_qdc_timings
        else load_reviewed_timing_baseline()
    )
    if reviewed_baseline is not None:
        timing_rows, reciter_rows, audio_onsets = reviewed_baseline
        print(f"[5/6] preserving {len(timing_rows)} reviewed repeat timing rows")
    elif not (args.skip_timings or args.quran_align_only or include_qdc_timings):
        sys.exit(
            "no reviewed timing asset found; use --qf-snapshots for private runtime "
            "data or --quran-align-only for the fallback"
        )
    elif args.skip_timings:
        print("[5/6] SKIPPING timings (--skip-timings)")
        reciter_rows = [(r[0], r[1], r[2], r[3], 0) for r in RECITERS]
    else:
        print("[5/6] TimingEngine V1.5: building word timings")
        zp = fetch(ALIGN_ZIP, "quran-align-data.zip")
        verify_source(zp, ALIGN_ZIP_SHA256, "quran-align release")
        for rid, slug, name, style in RECITERS:
            reciter_alignment = alignment_reference(
                zp, rid, slug, word_counts, word_text
            )
            alignment_references.update(reciter_alignment)
            qdc_id = QDC_REPEAT_RECITERS.get(rid)
            if qdc_id is not None and include_qdc_timings:
                # Repeat-aware timings from quran.com instead of quran-align.
                print(f"  {slug}: repeat-aware timings ({source_profile} source {qdc_id})")
                data = (
                    load_qf_timings(args.qf_snapshots, qdc_id)
                    if args.qf_snapshots else load_qdc_timings(qdc_id)
                )
                stats = {
                    "zero_len": 0, "clamped": 0, "repeats": 0, "missing": 0,
                    "opening_shift": 0,
                    "merged_splits": 0, "dropped_strays": 0,
                    "noncontiguous_orphans": 0, "gap_phantoms": 0,
                    "rewind_onsets": 0, "clock_rebased": 0,
                    "clock_abstained": 0, "quran_align_fallback": 0,
                    "repeat_tail_clamped": 0,
                    "fragment_leads": 0,
                }

                def adjust_qdc(key, n):
                    cleaned = adjust_qdc_segments(
                        data.get(key),
                        n,
                        stats,
                        words=word_text.get(key),
                    )
                    row_key = (rid, key[0], key[1])
                    reference = reciter_alignment.get(row_key)
                    duration = audio_durations.get(row_key)
                    if not _covers_all_words(cleaned, n):
                        rescue_stats = {name: 0 for name in stats}
                        rescued = adjust_qdc_segments(
                            data.get(key), n, rescue_stats,
                            recover_singleton_gap=True,
                            words=word_text.get(key),
                        )
                        rescued, _ = rebase_qdc_clock(rescued, reference, duration)
                        if _covers_all_words(rescued, n) and fits_audio(rescued, duration):
                            singleton_gap_candidates[row_key] = rescued
                    rebased, offset = rebase_qdc_clock(cleaned, reference, duration)
                    if offset is not None:
                        file_clock_rows.add(row_key)
                        if offset:
                            stats["clock_rebased"] += 1
                            timing_clock_offsets[row_key] = offset
                        leads = fragment_same_position_leads(
                            data.get(key), rebased, reference, offset,
                        )
                        stats["fragment_leads"] += len(leads)
                        return hand_lead_to_previous_word(rebased, leads)
                    if cleaned and reference:
                        stats["clock_abstained"] += 1
                    if reference and not fits_audio(cleaned, duration):
                        preserved_repeat = preserve_complete_repeat_topology(
                            cleaned,
                            n,
                            audio_onsets.get(row_key),
                            duration,
                        )
                        if preserved_repeat:
                            # The source contains the complete repeated phrase;
                            # only its final fade ran past the file. Retain the
                            # real topology instead of replacing the ayah with
                            # monotonic timings.
                            stats["repeat_tail_clamped"] += 1
                            file_clock_rows.add(row_key)
                            return preserved_repeat
                    if (
                        reference
                        and not fits_audio(cleaned, duration)
                        and fits_audio(reference, duration)
                    ):
                        # No translation reconciles this row with the recording,
                        # but quran-align was aligned against the very file we
                        # stream. Trade this ayah's repeat topology for a row
                        # that actually tracks the voice.
                        witness = sanitize_timing_row(trim_to_next_start(reference))
                        if witness:
                            stats["quran_align_fallback"] += 1
                            file_clock_rows.add(row_key)
                            return witness
                    return rebased

                covered = ingest_reciter_timings(
                    rid, word_counts, timing_rows, stats,
                    adjust_qdc,
                )
                print(
                    f"  {slug}: ayahs covered {covered}/6236, "
                    f"repeat spans {stats['repeats']}, clamped {stats['clamped']}, "
                    f"zero-len {stats['zero_len']}, missing {stats['missing']}, "
                    f"opening-shift {stats.get('opening_shift', 0)}, "
                    f"split-words merged {stats['merged_splits']}, "
                    f"fragment leads returned {stats['fragment_leads']}, "
                    f"stray mislabels dropped {stats['dropped_strays']}, "
                    f"noncontiguous orphans {stats['noncontiguous_orphans']}, "
                    f"gap phantoms {stats.get('gap_phantoms', 0)}, "
                    f"rewind onsets {stats.get('rewind_onsets', 0)}, "
                    f"clock-rebased {stats['clock_rebased']}, "
                    f"clock-abstained {stats['clock_abstained']}, "
                    f"quran-align fallback {stats['quran_align_fallback']}, "
                    f"repeat tails clamped {stats['repeat_tail_clamped']}"
                )
            else:
                if not reciter_alignment:
                    print(f"  !! no timing file matched slug {slug}")
                    reciter_rows.append((rid, slug, name, style, 0))
                    continue
                stats = {"basmalah_shift": 0, "clamped": 0, "missing": 0}

                def adjust_aligned(key, n):
                    segs = reciter_alignment.get((rid, key[0], key[1]))
                    if segs:
                        file_clock_rows.add((rid, key[0], key[1]))
                    return segs

                covered = ingest_reciter_timings(
                    rid, word_counts, timing_rows, stats,
                    adjust_aligned,
                )
                source_label = (
                    "quran-align offline fallback"
                    if qdc_id is not None
                    else "quran-align"
                )
                print(
                    f"  {slug} ({source_label}): ayahs covered {covered}/6236, "
                    f"basmalah-shifted {stats['basmalah_shift']}, "
                    f"clamped segs {stats['clamped']}, missing {stats['missing']}"
                )
            if covered < COVERAGE_THRESHOLD:
                print(f"  !! coverage below threshold for {slug}", file=sys.stderr)
                sys.exit(1)
            reciter_rows.append((rid, slug, name, style, 1))

        if include_qdc_timings:
            print("[typed corrections] applying irreducible timing verdicts")
            timing_rows = apply_timing_corrections(timing_rows, source_profile=source_profile)

            # A boundary repair cannot create the singleton gap itself. Hold
            # this candidate row's boundary edits until its coverage fallback
            # is chosen; other repairs can still complete the source row.
            deferred_boundary_keys = set(singleton_gap_candidates)
            print("[repairs] applying tools/timing_repairs/*.json")
            timing_rows = apply_timing_repairs(
                timing_rows,
                word_counts,
                timing_clock_offsets,
                audio_durations,
                skip_missing_boundary_keys=deferred_boundary_keys,
                word_text=word_text,
                references=alignment_references,
                file_clock_keys=file_clock_rows,
                source_profile=source_profile,
            )

        print("[overrides] applying tools/timing_overrides/*.json")
        timing_rows, reciter_rows = apply_timing_overrides(
            timing_rows, reciter_rows, word_counts, word_text, alignment_references
        )

        # A qdc singleton-gap rescue is a last resort: use it only when no
        # independently aligned or CTC-repaired row completed this ayah.
        rescued = 0
        rescued_keys = set()
        if singleton_gap_candidates:
            recovered_rows = []
            for rid, sid, ay, segs in timing_rows:
                key = (rid, sid, ay)
                current = json.loads(segs) if isinstance(segs, str) else segs
                candidate = singleton_gap_candidates.get(key)
                if candidate and not _covers_all_words(current, word_counts[(sid, ay)]):
                    segs = json.dumps(candidate, separators=(",", ":"))
                    rescued += 1
                    rescued_keys.add(key)
                recovered_rows.append((rid, sid, ay, segs))
            timing_rows = recovered_rows
        if rescued:
            print(f"[coverage] recovered {rescued} singleton-gap qdc row(s)")
        if rescued_keys:
            print("[repairs] applying recovered-row boundary evidence")
            timing_rows = apply_timing_repairs(
                timing_rows,
                word_counts,
                timing_clock_offsets,
                audio_durations,
                only_keys=rescued_keys,
                only_kinds={"boundary"},
                word_text=word_text,
                source_profile=source_profile,
            )

        if audio_durations:
            timing_rows, refitted = refit_displaced_rows(
                timing_rows, audio_durations, audio_onsets, file_clock_rows
            )
            if refitted:
                print(f"[audit] {len(refitted)} displaced row(s) re-anchored on the voice")
                for rid, sid, ay in refitted:
                    print(f"    re-anchored: reciter {rid} {sid}:{ay}")
        if include_qdc_timings:
            # Reviewed held-word merges run after peer protection, preserving
            # repaired neighbour boundaries without weakening that protection.
            timing_rows = apply_timing_corrections(
                timing_rows, source_profile=source_profile, phase="after_repairs"
            )
        print("[timing finalizer] completing coverage and enforcing file physics")
        timing_rows, audio_onsets = finalize_timing_rows(
            timing_rows,
            word_counts,
            alignment_references,
            audio_durations,
            audio_onsets,
            file_clock_rows,
        )
        timing_rows, audio_onsets, held = apply_audit_holds(timing_rows, audio_onsets)
        if held:
            print(f"[audit holds] {held} row(s) held at the evidenced baseline")

    if not args.skip_timings:
        print("[timing sources] adding complete highlighted reciters")
        own_ids = [rid for rid in OWN_ALIGNMENT_IDS if not (include_qdc_timings and rid in QDC_REPEAT_RECITERS)]
        timing_rows = append_new_reciter_timings(
            timing_rows,
            word_counts,
            word_text,
            audio_durations,
            include_yasser_qua=not args.quran_align_only,
            own_ids=own_ids,
        )
        # Our own clip alignments stream EveryAyah files like the baseline voices, so they carry
        # those files' measured onsets too (a preserved baseline only holds its own voices'), and
        # as there no word starts before the file's first sustained voice: the aligner's first
        # frame can sit a few ms ahead of it (Maher 6:74, 27 ms).
        clip_onsets = {key: onset for key, onset in load_audio_onsets().items()
                       if key[0] in CLIP_ALIGNED_RECITERS and key[0] in own_ids}
        audio_onsets.update(clip_onsets)
        for i, (rid, surah, ayah, raw) in enumerate(timing_rows):
            onset = clip_onsets.get((rid, surah, ayah))
            segs = json.loads(raw) if onset is not None else None
            if segs and segs[0][1] < onset:
                if onset >= segs[0][2]:
                    raise SystemExit(f"reciter {rid} {surah}:{ayah}: first word ends before the voice")
                segs[0][1] = onset
                timing_rows[i] = (rid, surah, ayah, json.dumps(segs, separators=(",", ":")))
    if args.qf_snapshots:
        timing_rows, audio_onsets = apply_authenticated_verdicts(
            timing_rows, audio_onsets, args.timing_baseline
        )

    reciter_rows = declared_reciter_rows(timing_rows)
    output.parent.mkdir(parents=True, exist_ok=True)
    if output.exists():
        output.unlink()
    db = sqlite3.connect(output)
    db.executescript(DDL)
    db.executemany("INSERT INTO surahs VALUES (?,?,?,?,?,?)", surahs)
    db.executemany(
        "INSERT INTO ayahs VALUES (?,?,?,?,?)",
        [(s, a, t, tr, page_of.get((s, a), 0)) for (s, a), (t, tr) in sorted(ayahs.items())],
    )
    db.executemany("INSERT INTO words VALUES (?,?,?,?,?,?,?,?,?,?)", words)
    db.executemany("INSERT INTO riwaya_words VALUES (?,?,?,?,?)", riwaya_rows)
    db.executemany(
        "INSERT INTO reciters VALUES (?,?,?,?,?,?)",
        [(*row, RECITER_RIWAYA.get(row[0], riwaya_text.HAFS)) for row in reciter_rows],
    )
    db.executemany(
        "INSERT INTO audio_clips VALUES (?,?,?,?,?,?,?,?,?)", range_audio_clip_rows()
    )
    db.executemany(
        "INSERT INTO timings VALUES (?,?,?,?,?)",
        [
            (rid, sid, ay, segments, audio_onsets.get((rid, sid, ay), 0))
            for rid, sid, ay, segments in timing_rows
        ],
    )
    db.executemany(
        "INSERT INTO data_provenance VALUES (?,?)",
        [
            (
                "quran_com_content",
                "local parity candidate"
                if args.include_quran_com_content
                else "excluded from committed database; runtime cache only",
            ),
            *(
                [
                    (
                        "timings",
                        "our own alignments of the recordings streamed (tools/reciter_align); "
                        "Yasser Al-Dosari from Qur'anic Universal Audio v3",
                    ),
                    ("qdc_delivery", QF_DELIVERY),
                ]
                if reviewed_baseline is not None
                else [
                    ("timings", "QDC-derived repeat timings; private audit build, not for release"),
                    ("qdc_delivery", "private audit build"),
                ]
                if include_qdc_timings
                else [
                    (
                        "timings",
                        "cpfair/quran-align CC-BY-4.0; "
                        "QDC excluded by --quran-align-only",
                    ),
                    ("qdc_delivery", "quran-align-only audit build"),
                ]
            ),
        ],
    )
    if args.qf_snapshots:
        db.execute("UPDATE data_provenance SET value=? WHERE key='timings'", (
            "QF authenticated Content Sync; canonical EveryAyah clock; private runtime cache",))
        db.execute("UPDATE data_provenance SET value=? WHERE key='qdc_delivery'", (
            "runtime Content Sync; no build-time bundle",))
    write_morphology(db, morph_rows, roots_rows, occ_rows)
    db.execute("CREATE INDEX idx_words_ayah ON words(surah_id, ayah_number)")
    db.execute("CREATE INDEX idx_timings ON timings(reciter_id, surah_id)")
    db.commit()
    db.execute("VACUUM")
    db.close()
    size_mb = output.stat().st_size / 1e6
    print(f"OK -> {output} ({size_mb:.1f} MB, {len(timing_rows)} timing rows, {len(morph_rows)} morph rows)")


if __name__ == "__main__":
    main()
