import unittest

from qf_timing_assets import DELIVERY, corpus_digest, retired_rows, verify_asset_transition

YASSER, ALAFASY = ("Yasser_Ad-Dussary_128kbps", 1, 1), ("Alafasy_128kbps", 1, 1)


class TimingAssetTest(unittest.TestCase):
    def setUp(self):
        self.old_qf = {ALAFASY: {"payloadHash": "a" * 64}}
        self.independent = {YASSER: {"payloadHash": "b" * 64}}
        self.shipped = self.independent | {ALAFASY: {"payloadHash": "d" * 64}}
        self.manifest = {"schemaVersion": 2, "delivery": DELIVERY,
            "shippedTimingRows": 2, "shippedTimingsSha256": corpus_digest(self.shipped),
            "removedTimingRows": 1, "removedTimingsSha256": corpus_digest(self.old_qf)}

    def test_our_own_times_are_new_rows_against_either_older_asset(self):
        for before in (self.old_qf | self.independent, self.independent):
            self.assertEqual(verify_asset_transition(before, self.shipped, self.manifest), self.independent)
        self.assertEqual(verify_asset_transition(self.shipped, self.shipped, self.manifest), self.shipped)

    def test_quran_com_rows_cannot_come_back(self):
        after = self.old_qf | self.independent
        with self.assertRaises(ValueError):
            verify_asset_transition(self.independent, after, self.manifest)
        self.manifest["shippedTimingsSha256"] = corpus_digest(after)  # not even with the manifest changed
        with self.assertRaises(ValueError):
            verify_asset_transition(after, after, self.manifest)

    def test_a_later_edit_of_our_own_rows_stays_visible_to_the_delta_gate(self):
        changed = self.shipped | {ALAFASY: {"payloadHash": "c" * 64}}
        with self.assertRaises(ValueError):
            verify_asset_transition(self.shipped, changed, self.manifest)
        self.manifest["shippedTimingsSha256"] = corpus_digest(changed)
        self.assertEqual(verify_asset_transition(self.shipped, changed, self.manifest), self.shipped)

    def test_only_the_exact_retired_corpora_are_recognised(self):
        self.assertEqual(retired_rows(self.old_qf | self.independent, self.manifest), self.old_qf)
        self.assertEqual(retired_rows(self.shipped, self.manifest), {})


if __name__ == "__main__":
    unittest.main()
