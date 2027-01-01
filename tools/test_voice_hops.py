#!/usr/bin/env python3
"""The C engine's reading of a voice (native/quiet qs_hops): checked on voices
made to order, and held to the fixtures the app's tests judge. And what it reads
in an MP3 (qs_read), held to the answer the web's build of it must also give.

Unit tests cannot load the engine, so the clips they judge come with what it
says of them (`.hops`). Needs the desktop engine:

    cmake -S native/quiet -B build/quiet -DCMAKE_BUILD_TYPE=Release && cmake --build build/quiet

After a deliberate change to the engine, `tools/test_voice_hops.py --write`.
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
MP3 = ROOT / "web" / "src" / "playback" / "__tests__" / "quiet"  # voice.mp3, and what is in it
FIELDS = 6  # QS_HOP_FIELDS
PITCH_HZ, CLARITY, CHANGE = 2, 3, 5
WAVS = ("abdulbaset_2_88_to_14000_8k", "dosari_37_8_8k", "dosari_4_142_8k", "minshawi_1_7_w9_from_6240_8820",
        "hani_2_14_from_12270_8820", "tawfeek_19_29_11025", "alafasy_2_51_11025")
# The Tarji Lab's own captures, each with the sound before it.
CAPTURES = ("alafasy_2_51_w8", "abbad_3_7_w36", "dosari_37_8_w9", "dosari_4_142_w12", "minshawi_5_2_w14",
            "tawfeek_114_2_w2", "tawfeek_19_29_w10")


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
        hop = (rate + 25) // 50  # as the engine is asked for a recording (quiet_jni.c)
    else:
        lab = json.loads((CLIPS / (name + "_tuned.json")).read_text())
        pcm = array.array("h", base64.b64decode(lab["leadInPcmB64"]) + base64.b64decode(lab["pcmB64"]))
        hop = lab["hopSamples"]
        rate = round(hop * 1000 / lab["hopContentDurationMs"])
    return [v / 32768 for v in pcm], rate, hop


def read_mp3(name):
    """[rate, trim], the levels and the hops of an MP3, as quiet_jni.c and quietEngine.ts read them."""
    lib = ctypes.CDLL(str(LIB))
    data = (MP3 / name).read_bytes()
    most = len(data) // 24 + 64
    db, rate, trim = (ctypes.c_float * most)(), ctypes.c_int(), ctypes.c_int()
    slow = ctypes.POINTER(ctypes.c_float)()
    n = lib.qs_read(data, len(data), db, most, ctypes.byref(rate), 4000, ctypes.byref(trim), ctypes.byref(slow))
    step = lib.qs_step(rate.value)
    kept, low = n * (576 // step), rate.value // step
    hop = (low + 25) // 50
    out = (ctypes.c_float * ((kept // hop + 1) * FIELDS))()
    rows = lib.qs_hops(slow, kept, low, hop, out)
    return array.array("i", [rate.value, trim.value]), array.array("f", db[:n]), array.array("f", out[:rows * FIELDS])


def write_mp3():
    """A made-up voice in stereo: a note that swells and trembles, a breath, and a falling one."""
    import subprocess

    rate = 44100
    first = voice(rate, 1.6, lambda t: 150 * 2 ** (0.3 * math.sin(2 * math.pi * 5.5 * t) / 12 if t > 0.5 else 0))
    first = [v * (1 + 0.3 * math.sin(2 * math.pi * 5.5 * i / rate)) for i, v in enumerate(first)]
    left = first + [0.0] * (rate // 2) + voice(rate, 0.9, lambda t: 220 * 2 ** (-2 * t / 12), seed=2)
    pcm = array.array("h")
    for i, v in enumerate(left):
        for side in (v, 0.8 * v + 0.1 * left[max(0, i - 40)]):
            pcm.append(max(-32768, min(32767, round(side * 20000))))
    subprocess.run(["lame", "--quiet", "-r", "-s", "44.1", "-m", "j", "-b", "64", "-", str(MP3 / "voice.mp3")],
                   input=pcm.tobytes(), check=True)


def voice(rate, seconds, note, seed=1, formants=lambda t: (600, 1200), loud=lambda t: 1):
    """A sung vowel whose pitch at t is note(t): harmonics under two formants, a breath of noise."""
    noise, phase, out = random.Random(seed), 0.0, []
    for i in range(int(rate * seconds)):
        hz = note(i / rate)
        phase += hz / rate
        total = 0.0
        low, high = formants(i / rate)
        for k in range(1, int(min(3500, rate / 2 - 100) / hz) + 1):
            f = k * hz
            total += math.sin(2 * math.pi * k * phase) * (
                1 / (1 + ((f - low) / 120) ** 2) + 0.5 / (1 + ((f - high) / 150) ** 2) + 0.05 / k)
        out.append(0.2 * loud(i / rate) * total + 0.004 * noise.gauss(0, 1))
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

    def test_the_engine_still_reads_the_mp3_the_web_is_held_to(self):
        for part, got in zip(("tag", "levels", "hops"), read_mp3("voice.mp3")):
            kept = array.array(got.typecode, (MP3 / ("voice." + part)).read_bytes())
            self.assertEqual(len(kept), len(got), part)
            for i, (a, b) in enumerate(zip(kept, got)):
                self.assertAlmostEqual(a, b, delta=1e-3 * max(1.0, abs(a)), msg="%s %d" % (part, i))

    def test_the_pitch_is_followed_through_a_glide_and_a_tremble_in_its_own_octave(self):
        for base in (90, 160, 420):
            def note(t):
                return base * 2 ** ((3 * t + (0.3 * math.sin(2 * math.pi * 5.5 * t) if t > 1 else 0)) / 12)
            for rate in (8000, 11025):
                hop = (rate + 25) // 50  # as the engine is asked for a recording (quiet_jni.c)
                rows = hops_of(voice(rate, 2, note), rate, hop)
                for h in range(3, len(rows) // FIELDS - 3):
                    cents = 1200 * math.log2(max(rows[h * FIELDS + PITCH_HZ], 1) / note((h + 0.5) * hop / rate))
                    self.assertLess(abs(cents), 15, "%d Hz at %d, hop %d" % (base, rate, h))

    def test_one_vowel_keeps_its_colour_and_syllables_do_not(self):
        def shake(t):
            return math.sin(2 * math.pi * 5.5 * t)
        for base in (110, 220, 380):
            for rate in (8000, 11025):
                hop = (rate + 25) // 50  # as the engine is asked for a recording (quiet_jni.c)

                def changes(**how):
                    how.setdefault("note", lambda t: base)
                    rows = hops_of(voice(rate, 2, **how), rate, hop)
                    return sorted(rows[h * FIELDS + CHANGE] for h in range(10, len(rows) // FIELDS - 10))

                where = "%d Hz at %d" % (base, rate)
                held = changes(note=lambda t: base * 2 ** (0.6 * shake(t) / 12), loud=lambda t: 1 + 0.4 * shake(t))
                self.assertLess(held[-1], 3.5, where + ": a tarjīʿ is one vowel")
                # Four syllables a second, a to i and back.
                said = changes(formants=lambda t: (600, 1200) if t * 4 % 1 < 0.5 else (300, 2300))
                self.assertGreater(said[len(said) * 3 // 4], 4, where + ": syllables are not")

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
        MP3.mkdir(exist_ok=True)
        if not (MP3 / "voice.mp3").exists():
            write_mp3()
        for suffix, found in zip(("tag", "levels", "hops"), read_mp3("voice.mp3")):
            (MP3 / ("voice." + suffix)).write_bytes(found.tobytes())
    else:
        unittest.main()
