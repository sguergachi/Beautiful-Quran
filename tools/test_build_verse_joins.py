"""Unit tests for build_verse_joins (no models, no audio):

    python3 tools/test_build_verse_joins.py
"""
import json
import sqlite3
import sys
import unittest
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_silence import DEFAULT_DB, clips_stamp, read_header  # noqa: E402
from build_verse_joins import ASSETS, RATE, heard, joined, last_letter, listed_verses, met_ms, quiet_edges_ms, verse_edges  # noqa: E402

CON = sqlite3.connect(f"file:{DEFAULT_DB}?mode=ro", uri=True)
EDGES = verse_edges(CON)


def at(surah, ayah, tail, head):
    return heard(EDGES[surah, ayah][1], EDGES[surah, ayah + 1][0], tail, head)


class HeardTest(unittest.TestCase):
    """Spellings the models wrote for real recordings."""

    def test_the_vowel_said_into_the_next_word_is_a_join(self):
        self.assertEqual(at(78, 33, "بَءَترَاابَوو", "وَكَءسَم"), "join")  # Alafasy: atrabaw-waka'san
        self.assertEqual(at(86, 6, "ںںںدَاافِقِيي", "يَخرج"), "join")  # Shuraym: dafiqiy-yakhruj
        self.assertEqual(at(56, 13, "نَلءَووَلِۦۦنَ", "وَقَلِۦۦلُ"), "join")  # Hani
        self.assertEqual(at(14, 1, "ِۦۦزِلحَمِۦۦدِ", "للَااهِ"), "join")  # Sudais, before hamzat wasl
        self.assertEqual(at(80, 18, "يءِنخَلَقَهُۥۥ", "مِننننُطڇفَت"), "join")  # Shuraym: the ha's long u

    def test_the_letter_may_fall_past_the_cut(self):
        self.assertEqual(at(41, 6, "ِلمُشرِكِۦۦنَل", "لَذِۦۦنَل"), "join")
        self.assertEqual(at(26, 92, "ُمتَعبُدُۥۥنَم", "ِںںںدُۥۥن"), "join")

    def test_a_dropped_vowel_or_silent_tanwin_is_a_stop(self):
        self.assertEqual(at(26, 16, "لعَاالَمِۦۦۦن", "ءَنءَرسِلمَع"), "stop")
        self.assertEqual(at(18, 4, "لَااهُوَلَدَاا", "مَاالَهُم"), "stop")  # waladan said with an alif
        self.assertEqual(at(36, 18, "ذَاابُنءَلِۦۦم", "قَاالُۥۥ"), "stop")

    def test_too_little_heard_decides_nothing(self):
        self.assertEqual(at(14, 1, "د", "للَااهِ"), "?")

    def test_a_word_said_alike_either_way_is_not_asked_about(self):
        self.assertIsNone(last_letter("فِيهَا"))
        self.assertIsNone(last_letter("لَكُمۡ"))
        self.assertEqual(last_letter("وَلِيّٗا"), "ي")

    def test_one_model_hearing_a_stop_or_a_pause_leaves_it_out(self):
        word, following = EDGES[14, 1][1], EDGES[14, 2][0]
        join, stop = ("ِلحَمِۦۦدِ", "للَااهِ"), ("ِلحَمِۦۦد", "ءَللَااهِ")
        self.assertTrue(joined(word, following, 40, [join, join]))
        self.assertTrue(joined(word, following, 40, [("د", ""), join]))
        self.assertFalse(joined(word, following, 40, [join, stop]))
        self.assertFalse(joined(word, following, 520, [join, join]))

    def test_when_the_sound_the_verses_meet_on_begins(self):
        """As-Sawaigh's 19:5, 18,129 ms: waliyya said again, and the next verse's ya held to the cut and past it."""
        words = EDGES[19, 5][1], EDGES[19, 6][0]
        one = ("وَلِييَيي", "يَرِثُنِۦۦ"), [-1880, -1800, -1680, -1600, -1480, -1280, -1240, -1000, -840]
        two = ("وَلِييَيي", "يَرِثُنِۦۦ"), [-1920, -1840, -1720, -1640, -1520, -1360, -1240, -1040, -880]
        self.assertEqual(met_ms(*words, 18129, [one[0], two[0]], [one[1], two[1]]), 17109)
        # The other model heard too little to say: the one that heard the join times it.
        self.assertEqual(met_ms(*words, 18129, [one[0], ("ي", "")], [one[1], [-40]]), 17129)
        # Marks the comparison leaves out still count in the times.
        shaded = "وَڇلِييَيي", [-1880, -1800, -1700, -1680, -1600, -1480, -1280, -1240, -1000, -840]
        self.assertEqual(met_ms(*words, 18129, [(shaded[0], one[0][1])] * 2, [shaded[1]] * 2), 17129)

    def test_a_sound_that_falls_in_the_next_file_is_not_timed(self):
        self.assertIsNone(met_ms(EDGES[14, 1][1], EDGES[14, 2][0], 9000, [("ِلحَمِۦۦدِ", "للَااهِ")] * 2, [[-90] * 9] * 2))

    def test_the_quiet_a_clip_opens_and_closes_on(self):
        voice = (np.sin(np.arange(RATE) * 0.3) * 8000).astype(np.int16)
        clip = np.concatenate([np.zeros(RATE // 5, np.int16), voice, np.zeros(RATE // 2, np.int16)])
        opens, closes = quiet_edges_ms(clip)
        self.assertAlmostEqual(opens, 200, delta=40)
        self.assertAlmostEqual(closes, 500, delta=40)


class JoinTablesTest(unittest.TestCase):
    """The committed tables name verses that can be joined, read from the clips quran.db plays."""

    tables = {int(p.stem): p for p in ASSETS.glob("*.txt")}

    def verses(self, reciter):
        return list(listed_verses(self.tables[reciter]))

    def test_every_listed_verse_has_a_next_and_a_letter_to_carry(self):
        reciters = {r[0] for r in CON.execute("select id from reciters where has_timings = 1")}
        self.assertTrue(set(self.tables) <= reciters)
        for reciter in self.tables:
            verses = self.verses(reciter)
            self.assertEqual(verses, sorted(set(verses)), reciter)
            for surah, ayah in verses:
                self.assertIn((surah, ayah + 1), EDGES, (reciter, surah, ayah))
                self.assertIsNotNone(last_letter(EDGES[surah, ayah][1]), (reciter, surah, ayah))

    def test_a_meeting_lies_at_the_end_of_its_verse(self):
        """After the closing word has begun, up to the end of the clip the word is timed in."""
        for reciter in self.tables:
            for (surah, ayah), span in listed_verses(self.tables[reciter]).items():
                if not span:
                    continue
                segments = json.loads(CON.execute(
                    "select segments from timings where reciter_id = ? and surah_id = ? and ayah_number = ?",
                    (reciter, surah, ayah)).fetchone()[0])
                at = (reciter, surah, ayah)
                self.assertLess(segments[-1][1], span[0], at)
                self.assertLess(span[0], span[1], at)
                self.assertLess(span[1] - span[0], 2200, at)
                self.assertGreater(span[1] + 60, segments[-1][2], at)

    def test_range_reciters_tables_follow_their_clips(self):
        every = sorted(EDGES)
        for reciter, path in self.tables.items():
            self.assertEqual(read_header(path).get("clips"), clips_stamp(CON, reciter, every),
                             f"reciter {reciter}'s verse clips moved; hear them again (tools/build_verse_joins.py)")

    def test_joins_checked_by_ear_are_listed(self):
        # As-Sawaigh stops on 19:5's last word, then says it again into 19:6.
        self.assertIn((19, 5), self.verses(20))
        self.assertNotIn((19, 4), self.verses(20))


if __name__ == "__main__":
    unittest.main()
