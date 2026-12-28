"""Canonical Quran words and the letter form the acoustic models are given."""

from __future__ import annotations

import sqlite3
import unicodedata
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

DEFAULT_DB = Path(__file__).resolve().parents[2] / "data" / "quran.db"

# Rasm variants the models were never trained to tell apart.
_FOLD = {"ٱ": "ا", "أ": "ا", "إ": "ا", "آ": "ا", "ى": "ي", "ة": "ه", "ؤ": "و", "ئ": "ي"}


SHADDA = "\u0651"


def starts_merged(word: str) -> bool:
    """Whether the word's first letter carries a shadda.

    It is written there only where the previous word's tanween or nun merges into
    it (idgham: مُّبِينٞ after عَدُوّٞ is said "ʿaduwwum-mubīn"), and the merged
    sound, with its ghunna, belongs to this word.
    """
    seen_letter = False
    for ch in unicodedata.normalize("NFKD", word):
        if ch == SHADDA:
            return seen_letter
        if not unicodedata.category(ch).startswith("M") and "ء" <= _FOLD.get(ch, ch) <= "ي":
            if seen_letter:
                return False
            seen_letter = True
    return False


def letters(word: str) -> str:
    """Bare consonant skeleton: no marks, tatweel or Quranic signs, hamza/alif folded.

    A merged first letter (see `starts_merged`) is the one shadda kept, as a
    doubled letter. Given one letter, the models start the word where the ghunna
    ends, up to 0.8 s late.
    """
    out = []
    for ch in unicodedata.normalize("NFKD", word):
        if unicodedata.category(ch).startswith("M") or ch == "ـ":
            continue
        ch = _FOLD.get(ch, ch)
        if "ء" <= ch <= "ي":
            out.append(ch)
    if out and starts_merged(word):
        out.insert(0, out[0])
    return "".join(out)


_HAMZA = "\u0621\u0623\u0625\u0624\u0626\u0654\u0655"
_LONG = {"\u06e5": "\u0648", "\u06e6": "\u064a", "\u06e7": "\u064a"}  # small waw, small yehs


_VOWELLED = set("\u064b\u064c\u064d\u064e\u064f\u0650\u0651\u0652\u0670\u06e1")
# The letters some surahs open with are said by their names, here as `consonants` would give them.
_NAMES = {"\u0627": "\u0621\u0644\u0641", "\u0644": "\u0644\u0645", "\u0645": "\u0645\u064a\u0645",
          "\u0631": "\u0631", "\u0643": "\u0643\u0641", "\u0647": "\u0647", "\u064a": "\u064a",
          "\u0639": "\u0639\u064a\u0646", "\u0635": "\u0635\u062f", "\u0637": "\u0637",
          "\u0633": "\u0633\u064a\u0646", "\u062d": "\u062d", "\u0642": "\u0642\u0641",
          "\u0646": "\u0646\u0648\u0646"}


def letter_names(word: str) -> str:
    """The sounds of a word that is a row of letter names (alif lam meem), or "" for any other.

    It is the only kind of word written with no vowel at all. The final nun or meem of a name is one
    held sound with the meem after it (lam-meem, and seen-meem in ta seen meem).
    """
    if any(ch in _VOWELLED for ch in word):
        return ""
    names = [_NAMES.get(ch) for ch in word if "\u0621" <= ch <= "\u064a" and ch != "\u0640"]
    if not names or None in names:
        return ""
    out = names[0]
    for name in names[1:]:
        out = (out[:-1] if name[0] == "\u0645" and out[-1] in "\u0645\u0646" else out) + name
    return out


@lru_cache(maxsize=None)  # the route search asks for the same few words thousands of times
def consonants(word: str) -> str:
    """What is sounded of the word besides its short vowels and long a: consonants (a shadda's
    once: it is one sound, held), hamza, and long u and i as waw and yeh.

    For a phoneme model, which hears what is said and not what is written: the lam of "ar-rahman",
    letters the Mushaf marks silent (U+0652 here) and hamzat wasl are left out, and a nun marked
    with a small meem is a meem. Taa marbuta (t or h) and tanween (n, or nothing) turn on whether
    the reciter stopped, so they are left out too.
    """
    if names := letter_names(word):
        return names
    units = []  # [letter, marks]
    for ch in word:
        if unicodedata.category(ch).startswith("M") and ch not in _HAMZA and ch not in _LONG or ch == "\u0670":
            if units:
                units[-1][1] += ch
        elif ch in "\u0654\u0655" and units and units[-1][0] in "\u0648\u064a\u0649\u0640\u0627":
            units[-1][0] = "\u0621"  # on a seat: the seat is not sounded
        else:
            units.append([ch, ""])
    out = []
    for i, (letter, marks) in enumerate(units):
        following = units[i + 1] if i + 1 < len(units) else None
        if "\u0652" in marks:
            continue
        if letter in _HAMZA:
            sound = "\u0621"
        elif letter in _LONG:
            sound = _LONG[letter]
            if units[i - 1][0] == sound:
                continue  # "fa'wu", "yastahyi": the glide runs into its own long vowel, one sound
        elif letter == "\u0649" and out and i and "\u0650" in units[i - 1][1]:
            sound = "\u064a"
        elif letter == "\u0646" and "\u06e2" in marks:
            sound = "\u0645"
        elif letter in "\u0622\u0627\u0671\u0649\u0629\u0640" or not "\u0621" <= letter <= "\u064a":
            continue
        elif letter == "\u0648" and "\u0670" in marks and not set(marks) & _VOWELLED - {"\u0670"}:
            continue  # "as-salah", "az-zakah", "ar-riba": a waw written for a long a
        elif not marks and following and SHADDA in following[1]:
            continue  # said as the letter after it, whether its lam's ("ar-rahman", "lit-taghin") or its own ("'abattum")
        else:
            sound = letter
        out.append(sound)
    return "".join(out)


# What a reciter may say before the first verse (the app stores neither as verse text).
ISTIADHA = ("أعوذ", "بالله", "من", "الشيطان", "الرجيم")
BASMALA = ("بسم", "الله", "الرحمن", "الرحيم")
OPENINGS = {
    (): (),
    ("basmala",): BASMALA,
    ("istiadha",): ISTIADHA,
    ("istiadha", "basmala"): ISTIADHA + BASMALA,
}


@dataclass(frozen=True)
class Word:
    """One spoken word of the route. ayah 0 = a spoken opening (istiadha / basmala)."""

    ayah: int
    pos: int
    text: str
    kind: str = "verse"  # "verse", "istiadha", "basmala", or "fragment" (a word broken off and restarted)
    inserted: bool = False  # found in the audio, not in the canonical text


def surah_words(surah: int, db_path: Path = DEFAULT_DB, merged: bool = True, spoken_ends: bool = True) -> list[Word]:
    """The surah's words in order. `merged=False` gives every word its bare letters,
    without the idgham forms of `spoken` (what the route search runs on, see pipeline).
    `spoken_ends=False` keeps each last letter, as before a stop."""
    db = sqlite3.connect(f"file:{db_path}?mode=ro", uri=True)
    try:
        rows = db.execute(
            "SELECT ayah_number, position, arabic FROM words WHERE surah_id=? "
            "ORDER BY ayah_number, position",
            (surah,),
        ).fetchall()
    finally:
        db.close()
    if not rows:
        raise ValueError(f"surah {surah} has no words in {db_path}")
    if not merged:
        return [Word(a, p, unmerged(w)) for a, p, w in rows]
    words = []
    for i, (a, p, w) in enumerate(rows):
        if i == 0 or rows[i - 1][0] != a:
            # A verse is begun after a stop, where nothing merges into it: the shadda some
            # verses carry on their first letter is not said doubled (4:79 مَّآ). Given one,
            # the models reach back into the previous verse's last word, up to a second.
            w = unmerged(w)
        following = rows[i + 1][2] if i + 1 < len(rows) and rows[i + 1][0] == a else None
        words.append(Word(a, p, spoken(w, following) if spoken_ends else w))
    return words


def unmerged(word: str) -> str:
    """The word without a merged first letter's shadda: `letters` gives its plain skeleton."""
    return word.replace(SHADDA, "", 1) if starts_merged(word) else word


_CLOSERS = frozenset("بتدذرعفلمنو")  # every letter the text leaves bare before a merged one


def spoken(word: str, following: str | None) -> str:
    """The word as the models should hear it before `following` in the same verse.

    A bare final consonant (no sukun) before a word whose first letter carries a
    shadda is fully merged into that letter (idgham: مِن نُّطۡفَةٖ is "min-nuṭfa", one
    long nasal; جَآءَكُم مُّوسَىٰ one long mim; قُل رَّبِّ "qur-rabbi"). That sound is the
    next word's doubled first letter, so this word stops at its vowel; otherwise the
    models give the merged sound to the letter here and the next word starts after
    it, up to 0.8 s late.
    """
    if following is not None and word.endswith("\u0648\u0627\u0652") and unmerged(following) != following:
        # "fanadaw-walata": only a waw with no vowel of its own (never a long u) merges into the next.
        return word[:-3] if following.lstrip("\u06de ").startswith("\u0648") else word
    if following is None or word[-1] not in _CLOSERS or not starts_merged(following):
        return word
    return word[:-1]


def opening_words(opening: tuple[str, ...]) -> list[Word]:
    words = []
    for kind in opening:
        for i, text in enumerate(OPENINGS[(kind,)], 1):
            words.append(Word(0, i, text, kind, inserted=True))
    return words
