"""Unit tests for build_silence (no network, no engine):

    python3 tools/test_build_silence.py

The pause rules are held to the app's from both sides: here, this tool's
`pauses()` must reproduce the fixture, and EnglishPausesParityTest makes the
app's EnglishPauses reproduce the same fixture.
"""
import sqlite3
import sys
import unittest
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_silence import (  # noqa: E402
    ASSETS, DEFAULT_DB, EVERY_VERSE, ROOT, PARITY_FIXTURE, clips_stamp, every_verse, gapless_id3_tag,
    hizb_verses, pauses, read_header, with_opening,
)


class BuildSilenceTest(unittest.TestCase):
    def test_a_click_before_the_opening_quiet_joins_it(self):
        # Hani 39:32: 160 ms of click, then the quiet until the voice.
        self.assertEqual(with_opening([(180, 3341), (9000, 9400)]), [(0, 3341), (9000, 9400)])

    def test_a_first_word_is_not_a_click(self):
        self.assertEqual(with_opening([(600, 1200)]), [(600, 1200)])
        self.assertEqual(with_opening([]), [])

    def test_quiet_is_twenty_db_under_the_loud_for_180_ms(self):
        hop = 10.0
        db = [-10.0] * 100 + [-40.0] * 30 + [-10.0] * 100 + [-40.0] * 10 + [-10.0] * 100
        self.assertEqual(pauses(db, hop, 0.0), [(1000, 1300)])

    def test_the_gapless_tag_is_the_players(self):
        # VerseClipStream.gaplessId3Tag: ID3v2.3, one COMM frame, syncsafe size.
        tag = gapless_id3_tag(2927, 529)
        self.assertEqual(tag[:6], b"ID3\x03\x00\x00")
        size = (tag[6] << 21) | (tag[7] << 14) | (tag[8] << 7) | tag[9]
        self.assertEqual(len(tag), 10 + size)
        self.assertIn(b"iTunSMPB\x00 00000000 00000B6F 00000211 0000000000000000", tag)


    def test_the_tool_finds_the_pauses_the_fixture_holds(self):
        lines = [line for line in PARITY_FIXTURE.read_text().splitlines() if not line.startswith("#")]
        self.assertEqual(len(lines) % 4, 0)
        for i in range(0, len(lines), 4):
            name, clock, levels, expected = lines[i:i + 4]
            hop, origin = map(float, clock.split())
            db = np.array([float(x) for x in levels.split()], dtype=np.float32)
            want = [tuple(map(int, span.split("-"))) for span in expected.split()]
            self.assertEqual(pauses(db, hop, origin), want, name)


class SilenceTablesTest(unittest.TestCase):
    """The committed tables still describe the audio quran.db plays."""

    def test_every_murattal_reciter_has_a_table_read_from_its_current_clips(self):
        con = sqlite3.connect(DEFAULT_DB)
        reciters = [r[0] for r in con.execute("select id from reciters where style = 'Murattal'")]
        verses = {"all": every_verse(con), "hizb": hizb_verses(con)}
        for reciter_id in reciters:
            path = ASSETS / ("%d.txt" % reciter_id)
            self.assertTrue(path.exists(), "%s: run tools/build_silence.py --reciter %d" % (path.name, reciter_id))
            header = read_header(path)
            kind = "all" if reciter_id in EVERY_VERSE else "hizb"
            self.assertEqual(header.get("verses"), kind, path.name)
            self.assertEqual(header.get("clips"), clips_stamp(con, reciter_id, verses[kind]),
                             "%s: its clips changed in quran.db; run tools/build_silence.py --reciter %d"
                             % (path.name, reciter_id))

    def test_hanis_openings_keep_to_the_hand_measured_table(self):
        # The table this replaced (Sep 2026) measured where his voice returns
        # in 115 verse openings. A rule or engine change that drifts from it
        # fails here. 4:163 opens on a faint voiced lead-in the old table
        # split in two; the engine takes all of it as quiet (4477 vs 3889).
        def spans(path):
            out = {}
            for line in path.read_text().splitlines():
                if line and not line.startswith("#"):
                    surah, ayah, start, end = map(int, line.split())
                    out.setdefault((surah, ayah), []).append((start, end))
            return out

        truth = spans(ROOT / "native/quiet/prototype/hani-measured-quiet.txt")
        table = spans(ASSETS / "7.txt")
        drift = []
        for verse, measured in truth.items():
            start, end = measured[0]
            if start != 0:
                continue
            found = [b for a, b in table.get(verse, []) if a <= 20 < b]
            drift.append(abs(found[0] - end) if found else None)
        found = [d for d in drift if d is not None]
        self.assertGreaterEqual(len(found) / len(drift), 0.97, "openings found")
        self.assertLessEqual(float(np.median(found)), 15, "median drift, ms")
        self.assertGreaterEqual(float(np.mean([d <= 150 for d in found])), 0.95, "within 150 ms")


if __name__ == "__main__":
    unittest.main()
