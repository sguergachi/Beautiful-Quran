#!/usr/bin/env python3
"""The C engine's reading of a voice (native/quiet qs_hops): checked on voices
made to order, and held to the fixtures the app's tests judge.

Unit tests cannot load the engine, so the clips they judge come with what it
says of them (`.hops`). Needs the desktop engine:

    cmake -S native/quiet -B build/quiet -DCMAKE_BUILD_TYPE=Release && cmake --build build/quiet

After a deliberate change to hops.c, `tools/test_voice_hops.py --write`.
"""
import array
import base64
import ctypes
import json
import math
import pathlib
import random
import sys
import unittest
import wave

ROOT = pathlib.Path(__file__).resolve().parent.parent
LIB = ROOT / "build" / "quiet" / "libquiet.so"
CLIPS = ROOT / "app" / "src" / "test" / "resources" / "tarji"
FIELDS = 5  # QS_HOP_FIELDS
PITCH_HZ, CLARITY = 2, 3
WAVS = ("dosari_37_8_8k", "minshawi_1_7_w9_from_6240_8820", "hani_2_14_from_12270_8820")
# The Tarji Lab's own captures, each with the sound before it.
CAPTURES = ("alafasy_2_51_w8", "abbad_3_7_w36", "dosari_37_8_w9", "minshawi_5_2_w14", "tawfeek_114_2_w2")


def hops_of(samples, rate, hop):
    n = len(samples)
    out = (ctypes.c_float * (n // hop * FIELDS))()
    lib = ctypes.CDLL(str(LIB))
    rows = lib.qs_hops((ctypes.c_float * n)(*samples), n, rate, hop, out)
    assert rows == n // hop, rows
    return array.array("f", out)


def read(name):
    """(samples, rate, samples in a hop of about 20 ms)"""
    if name in WAVS:
        with wave.open(str(CLIPS / (name + ".wav"))) as clip:
            rate, pcm = clip.getframerate(), array.array("h", clip.readframes(clip.getnframes()))
        hop = rate // 50
    else:
        lab = json.loads((CLIPS / (name + "_tuned.json")).read_text())
        pcm = array.array("h", base64.b64decode(lab["leadInPcmB64"]) + base64.b64decode(lab["pcmB64"]))
        hop = lab["hopSamples"]
        rate = round(hop * 1000 / lab["hopContentDurationMs"])
    return [v / 32768 for v in pcm], rate, hop


def voice(rate, seconds, note, seed=1):
    """A sung vowel whose pitch at t is note(t): harmonics under two formants, a breath of noise."""
    noise, phase, out = random.Random(seed), 0.0, []
    for i in range(int(rate * seconds)):
        hz = note(i / rate)
        phase += hz / rate
        total = 0.0
        for k in range(1, int(min(3500, rate / 2 - 100) / hz) + 1):
            f = k * hz
            total += math.sin(2 * math.pi * k * phase) * (
                1 / (1 + ((f - 600) / 120) ** 2) + 0.5 / (1 + ((f - 1200) / 150) ** 2) + 0.05 / k)
        out.append(0.2 * total + 0.004 * noise.gauss(0, 1))
    return out


@unittest.skipUnless(LIB.exists(), "no desktop engine (see the module doc)")
class VoiceHops(unittest.TestCase):
    def test_the_engine_still_reads_the_fixtures(self):
        for name in WAVS + CAPTURES:
            kept = array.array("f", (CLIPS / (name + ".hops")).read_bytes())
            got = hops_of(*read(name))
            self.assertEqual(len(kept), len(got))
            for i, (a, b) in enumerate(zip(kept, got)):
                self.assertAlmostEqual(a, b, delta=1e-3 * max(1.0, abs(a)), msg="%s row %d field %d" % (name, i // FIELDS, i % FIELDS))

    def test_the_pitch_is_followed_through_a_glide_and_a_tremble_in_its_own_octave(self):
        for base in (90, 160, 420):
            def note(t):
                return base * 2 ** ((3 * t + (0.3 * math.sin(2 * math.pi * 5.5 * t) if t > 1 else 0)) / 12)
            for rate in (8000, 11025):
                hop = rate // 50
                rows = hops_of(voice(rate, 2, note), rate, hop)
                for h in range(3, len(rows) // FIELDS - 3):
                    cents = 1200 * math.log2(max(rows[h * FIELDS + PITCH_HZ], 1) / note((h + 0.5) * hop / rate))
                    self.assertLess(abs(cents), 15, "%d Hz at %d, hop %d" % (base, rate, h))

    def test_silence_and_breath_have_no_pitch(self):
        noise = random.Random(2)
        for samples in ([0.0] * 8000, [0.1 * noise.gauss(0, 1) for _ in range(8000)]):
            rows = hops_of(samples, 8000, 160)
            pitched = sum(rows[i + PITCH_HZ] > 0 for i in range(0, len(rows), FIELDS))
            self.assertLessEqual(pitched, 3)
            self.assertTrue(all(math.isfinite(v) for v in rows))


if __name__ == "__main__":
    if "--write" in sys.argv:
        for clip in WAVS + CAPTURES:
            (CLIPS / (clip + ".hops")).write_bytes(hops_of(*read(clip)).tobytes())
    else:
        unittest.main()
