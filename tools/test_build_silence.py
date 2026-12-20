"""Unit tests for build_silence (no network, no engine):

    python3 tools/test_build_silence.py

The pause rules themselves are held to the app's by EnglishPausesParityTest.
"""
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_silence import gapless_id3_tag, pauses, with_opening  # noqa: E402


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


if __name__ == "__main__":
    unittest.main()
