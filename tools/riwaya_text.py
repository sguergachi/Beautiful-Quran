"""The Quran's words in a reciter's own riwaya, on the app's word slots.

Every timing, gloss, root and page in the app is keyed to a slot: a verse and word
position of the Hafs text. The readings say the same words in the same order with other
vowels and letters (1:4 مَٰلِكِ, ad-Duri مَلِكِ), so another reading is another spelling per
slot, and nothing keyed to a slot has to know which reading is on the page.

The words are the King Fahd Complex's own text of each riwaya, unaltered. Two things are
the app's rather than the text's, and stay as the Hafs text has them: where verses end
(ad-Duri's print counts 6,217 by another school, the app's audio is cut at 6,236) and where
the ۞ stands (his print divides a hizb in eighths; the app's pages, rail and juz do not).
"""

import json
import unicodedata
import zipfile
from pathlib import Path

HAFS = "hafs"
DURI = "duri"

DURI_URL = "https://qurancomplex.gov.sa/files/quran-data-duri-2.0.zip"
DURI_SHA256 = "84e5569790f96b05896b8f44ebe8d82d98377a929ac0e87dd8af4dbec52cb0c1"  # as the site states
DURI_JSON = "UthmanicDouri_v2-0 data/DouriData_v2-0.json"

HIZB = "۞"

# Where ad-Duri's text divides its words otherwise than the Hafs slots do:
# (surah, verse, position) -> (slots, his words). Everything else is word for word.
DURI_DIVISIONS = {
    (37, 164, 1): (1, 2),   # وَمَا مِنَّآ, one slot in quran-json
    (40, 26, 13): (2, 1),   # أَوۡ أَن is his وَأَن
    (41, 47, 25): (1, 2),   # مَا مِنَّا, one slot in quran-json
    (72, 16, 1): (1, 2),    # وَأَلَّوِ, which his print writes وَأَن لَّوِ
    (73, 20, 21): (2, 1),   # أَن لَّن, which his print writes أَلَّن
}
# The basmalah of al-Fatihah is not a numbered verse in his count, so his text leaves it
# out; an-Naml 27:30 closes on the same four words.
BASMALAH = (1, 1)
BASMALAH_SOURCE = (27, 30)


def is_word(token):
    """A word, not a verse mark (U+FBxx-FDxx in this text) or a ۞."""
    return any(unicodedata.category(c) == "Lo" and c < "\ufb50" for c in token)


def load_duri_surahs(archive: Path):
    """surah -> ad-Duri's words in order. Verses are his own count's, so they are dropped."""
    with zipfile.ZipFile(archive) as z:
        rows = json.loads(z.read(DURI_JSON).decode("utf-8-sig"))
    surahs = {}
    for row in sorted(rows, key=lambda r: r["id"]):
        surahs.setdefault(row["sura_no"], []).extend(t for t in row["aya_text"].split() if is_word(t))
    return surahs


def on_slots(hafs_words, surahs, divisions=DURI_DIVISIONS):
    """[(surah, verse, position, word)] for every slot of [hafs_words] ((s, a, p, arabic) rows).

    Two of his words in one slot are held together by a no-break space. Where one word of his
    covers two slots the first holds it and the second is empty: the text is then exactly his,
    and the times of both slots still have an owner."""
    out = []
    left = {surah: iter(words) for surah, words in surahs.items()}
    hafs_words = list(hafs_words)
    at = 0
    while at < len(hafs_words):
        s, a, p, arabic = hafs_words[at]
        if (s, a) == BASMALAH:
            out.append((s, a, p, None))
            at += 1
            continue
        slots, taken = divisions.get((s, a, p), (1, 1))
        words = [next(left[s], None) for _ in range(taken)]
        if None in words:
            raise SystemExit(f"riwaya text of surah {s} ends before {s}:{a}:{p}")
        mark = HIZB if arabic.startswith(HIZB) else ""
        out.append((s, a, p, mark + "\u00a0".join(words)))
        out.extend((*row[:3], "") for row in hafs_words[at + 1:at + slots])
        at += slots
    for surah, words in left.items():
        if extra := list(words):
            raise SystemExit(f"riwaya text of surah {surah} has {len(extra)} words left over")
    closing = [w for s, a, _p, w in out if (s, a) == BASMALAH_SOURCE][-4:]
    return [(s, a, p, closing[p - 1] if (s, a) == BASMALAH else w) for s, a, p, w in out]


def differing_rows(riwaya, hafs_words, words):
    """The rows the database keeps: only the slots this riwaya writes otherwise."""
    return [(riwaya, *new) for old, new in zip(hafs_words, words, strict=True) if old[3] != new[3]]
