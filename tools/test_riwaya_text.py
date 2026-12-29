#!/usr/bin/env python3
"""The bundled ad-Duri words: complete, on the right slots, and his. Run: python3 tools/test_riwaya_text.py"""

import sqlite3
import sys
import unicodedata
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import riwaya_text as rt  # noqa: E402

DB = Path(__file__).resolve().parents[1] / "data" / "quran.db"

# Letters one stroke shape apart share a key: a reading may dot or seat them otherwise.
SHAPES = {ord(c): group[0] for group in ("بتثنيىئ", "جحخ", "دذ", "رز", "سش", "صض", "طظ", "عغ", "فق", "وؤ", "هة")
          for c in group}


def skeleton(word):
    letters = "".join(c for c in word if unicodedata.category(c) == "Lo" and c not in "ءاأإآٱ")
    return letters.translate(SHAPES)


class OnSlots(unittest.TestCase):
    HAFS = [(2, 1, 1, "a"), (2, 1, 2, "۞b"), (2, 1, 3, "c")]

    def test_words_land_in_order_and_the_hizb_stays_where_the_app_has_it(self):
        with self.assertRaises(IndexError):  # no an-Naml here to take the basmalah from
            rt.on_slots([(1, 1, 1, "x")], {})
        self.assertEqual([r[3] for r in rt.on_slots(self.HAFS, {2: ["A", "B", "C"]})], ["A", "۞B", "C"])

    def test_two_words_in_one_slot_and_one_word_over_two(self):
        self.assertEqual([r[3] for r in rt.on_slots(self.HAFS, {2: ["A", "A2", "B"]},
                                                    {(2, 1, 1): (1, 2), (2, 1, 2): (2, 1)})],
                         ["A\u00a0A2", "۞B", ""])

    def test_a_text_that_does_not_fit_stops_the_build(self):
        for words in (["A", "B"], ["A", "B", "C", "D"]):
            with self.assertRaises(SystemExit):
                rt.on_slots(self.HAFS, {2: words})


class Bundled(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        db = sqlite3.connect(f"file:{DB}?mode=ro", uri=True)
        cls.hafs = {r[:3]: r[3] for r in db.execute("SELECT surah_id,ayah_number,position,arabic FROM words")}
        cls.duri = {r[:3]: r[3] for r in db.execute(
            "SELECT surah_id,ayah_number,position,arabic FROM riwaya_words WHERE riwaya='duri'")}
        cls.reciters = dict(db.execute("SELECT id,riwaya FROM reciters"))

    def test_only_noreen_siddique_recites_ad_duri(self):
        self.assertEqual([i for i, r in self.reciters.items() if r != rt.HAFS], [26])
        self.assertEqual(self.reciters[26], rt.DURI)

    def test_every_row_is_a_real_slot_written_otherwise(self):
        self.assertGreater(len(self.duri), 15_000)
        for slot, word in self.duri.items():
            self.assertNotEqual(self.hafs[slot], word, slot)

    def test_a_word_sits_on_the_slot_of_the_same_word(self):
        # Every slot keeps its Hafs word's letters, save the readings below.
        off = {slot for slot, word in self.duri.items() if skeleton(word) != skeleton(self.hafs[slot])}
        self.assertEqual(off, READ_WITH_OTHER_LETTERS)

    def test_known_readings(self):
        for slot, word in {
            (1, 1, 2): "اِ۬للَّهِ", (1, 4, 1): "مَلِكِ",
            (2, 10, 12): "يُكَذِّبُونَ", (2, 259, 53): "نُنشِرُهَا", (6, 57, 18): "يَقۡضِ",
            (40, 26, 13): "وَأَن", (40, 26, 14): "", (73, 20, 21): "أَلَّن", (73, 20, 22): "",
            (72, 16, 1): "وَأَن\u00a0لَّوِ",
        }.items():
            self.assertEqual(*(unicodedata.normalize("NFC", w) for w in (self.duri[slot], word)), slot)

    def test_the_hizb_marks_are_the_apps(self):
        for slot, word in self.duri.items():
            self.assertEqual(word.startswith(rt.HIZB), self.hafs[slot].startswith(rt.HIZB), slot)


# The readings that change a letter's shape, and the words divided otherwise.
READ_WITH_OTHER_LETTERS = {
    (6, 63, 12),    # أَنجَىٰنَا, his أَنجَيۡتَنَا
    (43, 68, 1),    # يَٰعِبَادِ, his يَٰعِبَادِي
    (43, 71, 9),    # تَشۡتَهِيهِ, his تَشۡتَهِي
    (81, 24, 5),    # بِضَنِينٖ, his بِظَنِينٖ: the print sets a small ظ over the ض, encoded ضظ
    (40, 26, 13), (40, 26, 14), (72, 16, 1), (73, 20, 21), (73, 20, 22),
}

if __name__ == "__main__":
    unittest.main()
