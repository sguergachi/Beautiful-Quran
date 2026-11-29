#!/usr/bin/env python3
"""Offline tests for tools/reciter_align (synthetic emissions: no models, no audio files)."""

import sys
import tempfile
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))

from reciter_align import artifact  # noqa: E402
from reciter_align.acoustics import Energy, SAMPLE_RATE  # noqa: E402
from reciter_align.route import RouteConfig, _rivals, resolve_route  # noqa: E402
from reciter_align.text import ISTIADHA, Word, letters, opening_words, surah_words  # noqa: E402
from reciter_align.viterbi import forced_align, segments  # noqa: E402
from reciter_align.windowed import AlignConfig, align_route  # noqa: E402

STRIDE = 0.02
V = 44  # blank + one id per Arabic letter


class FakeBackend:
    """Arabic letters as tokens; emissions built by `speak`."""

    name = "fake"
    stride_s = STRIDE
    blank = 0
    star = V
    word_delimiter = None

    def tokens(self, word):
        return [ord(c) - 0x620 for c in letters(word)]


def speak(backend, script, tail_s=3.0, faint=frozenset(), faint_prob=0.95):
    """script: [(word_text, silence_before_s)] -> (emissions, [first-token frame per word]).

    Words whose index is in `faint` are heard only at `faint_prob`."""
    frames, starts, t = [], [], 0.0
    plan = []
    for i, (text, gap) in enumerate(script):
        t += gap
        start = round(t / STRIDE)
        starts.append(start)
        toks = backend.tokens(text)
        for k, tok in enumerate(toks):
            plan.append((start + 2 * k, tok, faint_prob if i in faint else 0.95))
        t += (2 * len(toks) + 3) * STRIDE
    total = round((t + tail_s) / STRIDE)
    em = np.full((total, V + 1), np.log(0.03 / (V - 1)), dtype=np.float32)
    em[:, backend.blank] = np.log(0.97)
    for f, tok, prob in plan:
        em[f, :] = np.log(0.01 / (V - 1))
        em[f, tok] = np.log(prob)
        em[f, backend.blank] = np.log(0.99 - prob)
    em[:, V] = 0.0  # star
    return em, starts


def words_of(route):
    return [(w.ayah, w.pos) for w in route]


def test_letters_fold_marks_and_hamza():
    assert letters("ٱلرَّحۡمَٰنِ") == "الرحمن"
    assert letters("أُوْلَـٰٓئِكَ") == "اوليك"
    assert letters("۝١") == ""


def test_letters_double_a_merged_first_letter():
    # Idgham writes the merged tanween/nun as a shadda on the next word's first letter;
    # that sound (and its ghunna) is the word's own start.
    assert letters("مُّبِينٞ") == "ممبين"
    assert letters("لِّلۡمُتَّقِينَ") == "لللمتقين"
    # A shadda further in is an ordinary doubled consonant inside the word.
    assert letters("إِنَّ") == "ان"
    assert letters("رَبِّ") == "رب"


def test_spoken_forms_follow_the_verse():
    from reciter_align.text import spoken, unmerged
    assert letters(spoken("مِن", "نُّطۡفَةٖ")) == "م"  # the nun is the next word's merged letter
    assert spoken("مِنۡ", "نُّطۡفَةٖ") == "مِنۡ"  # a written sukun: said, not merged
    assert spoken("إِن", "يُرِدۡنِ") == "إِن"  # nothing doubled to merge into
    assert letters(unmerged("مَّآ")) == "ما"  # a verse's first word is begun after a stop


def test_forced_align_places_tokens_on_their_frames():
    em = np.full((12, 4), np.log(0.02), dtype=np.float32)
    em[:, 0] = np.log(0.94)
    for frame, tok in [(2, 1), (5, 2), (8, 2)]:
        em[frame, :] = np.log(0.02)
        em[frame, tok] = np.log(0.94)
    labels, scores = forced_align(em, [1, 2, 2], blank=0)
    runs = segments(labels, scores, 0)
    assert [(r[0], r[1]) for r in runs] == [(1, 2), (2, 5), (2, 8)], runs


def test_windowed_alignment_survives_many_window_hops():
    backend = FakeBackend()
    words = surah_words(2)[:300]
    script = [(w.text, 0.5 if i % 7 == 0 else 0.0) for i, w in enumerate(words)]
    em, starts = speak(backend, script)
    placed = align_route(em, backend.blank, backend.star, [backend.tokens(w.text) for w in words],
                         STRIDE, AlignConfig(window_s=20.0))
    got = [p.start for p in placed]
    assert got == starts, [(i, a, b) for i, (a, b) in enumerate(zip(got, starts)) if a != b][:5]


def test_opening_and_repeat_are_recovered_from_the_audio_alone():
    backend = FakeBackend()
    verse = surah_words(1)
    ayah2 = [w for w in verse if w.ayah == 2]
    spoken = (
        [Word(0, i, t, "istiadha") for i, t in enumerate(ISTIADHA, 1)]
        + verse[:4 + len(ayah2)]            # basmala (ayah 1) and ayah 2 ...
        + ayah2                             # ... said again in full
        + [w for w in verse if w.ayah >= 3]
    )
    script = [(w.text, 0.6 if i in (0, len(ISTIADHA)) else 0.0) for i, w in enumerate(spoken)]
    em, starts = speak(backend, script)
    route, placed, report = resolve_route(em, backend, verse, STRIDE, AlignConfig(window_s=30.0),
                                          RouteConfig(min_gain=8.0))
    assert words_of(route) == words_of(spoken)
    assert [p.start for p in placed] == starts
    assert sorted(c.kind for c in report.changes) == ["opening", "repeat"]


def test_verses_said_again_as_a_pass_are_recovered():
    # 10, 11, then 10, 11 again (Ajmi, 63:10-11): the repeat can only go after the second
    # verse, far from where the first reading's words went unexplained.
    backend = FakeBackend()
    verse = surah_words(63)
    pass_ = [w for w in verse if w.ayah in (10, 11)]
    spoken = [w for w in verse if w.ayah <= 11] + pass_
    script = [(w.text, 0.6 if i == len(spoken) - len(pass_) else 0.05) for i, w in enumerate(spoken)]
    em, starts = speak(backend, script)
    route, placed, report = resolve_route(em, backend, verse, STRIDE, AlignConfig(window_s=60.0))
    assert words_of(route) == words_of(spoken), [c.detail for c in report.changes]
    assert [p.start for p in placed] == starts


def test_a_repeat_the_primary_barely_hears_is_carried_by_the_check_model():
    # Ghamdi 3:7: "ayatun muhkamatun" said again, which MMS all but misses (gain 2.8 where 12 is
    # needed) and XLSR spells out (gain 49). The primary leans to it; the check model makes it.
    backend = FakeBackend()
    verse = surah_words(112)
    ayah3 = [w for w in verse if w.ayah == 3]
    spoken = [w for w in verse if w.ayah <= 3] + ayah3 + [w for w in verse if w.ayah >= 4]
    script = [(w.text, 0.05) for w in spoken]
    first = sum(1 for w in verse if w.ayah <= 2)  # the first reading of 3 is the faint one
    faint, _ = speak(backend, script, faint=set(range(first, first + len(ayah3))), faint_prob=0.55)
    clear, starts = speak(backend, script)
    alone, _, _ = resolve_route(faint, backend, verse, STRIDE, AlignConfig(window_s=60.0))
    assert words_of(alone) == words_of(verse), "the faint reading alone must not pass min_gain"
    route, placed, report = resolve_route(faint, backend, verse, STRIDE, AlignConfig(window_s=60.0),
                                          check=(clear, backend))
    assert words_of(route) == words_of(spoken), [c.detail for c in report.changes]
    assert [p.start for p in placed] == starts


def test_ghamdi_3_7_holds_both_readings_of_ayatun_muhkamatun():
    # Issue #961 (Timings Lab, Pixel 10): 7, 8 said again before 9, and 19-22 said again.
    aligned = artifact.load(Path(__file__).resolve().parent / "timing_sources" / "ghamdi-alignment.json.gz")
    record = aligned["surahs"]["3"]
    run = next(r for r in record["runs"] if r["ayah"] == 7)
    order = [w[1] for w in record["words"][run["first"]:run["last"] + 1]]
    assert order == list(range(1, 9)) + [7] + list(range(8, 23)) + list(range(19, 47)), order


def test_one_reading_said_again_is_inserted_once():
    # Ajmi 57:12: a whole-verse repeat from one gap and the same repeat found the ordinary way
    # from the next gap are rivals, whichever kind each is; distinct repeats nearby are not.
    verse12 = [None] * 22
    span = (202, verse12, True, 171.0, None)
    assert _rivals(span, 202, verse12, False)
    assert _rivals((202, verse12, False, 232.0, None), 202, verse12, True)
    assert not _rivals((48, [None] * 4, False, 42.0, None), 50, [None] * 2, False)
    assert not _rivals(span, 190, [None] * 2, False)  # a word repeated inside the verse's first reading


def test_clean_recitation_is_left_alone():
    backend = FakeBackend()
    verse = surah_words(112)
    em, starts = speak(backend, [(w.text, 0.2) for w in verse])
    route, placed, report = resolve_route(em, backend, verse, STRIDE)
    assert words_of(route) == words_of(verse) and not report.changes
    assert [p.start for p in placed] == starts


def test_energy_edges_bracket_a_burst():
    rng = np.random.default_rng(1)
    audio = (rng.standard_normal(SAMPLE_RATE * 4) * 0.001).astype(np.float32)
    audio[SAMPLE_RATE * 1:SAMPLE_RATE * 2 + 8000] += (rng.standard_normal(SAMPLE_RATE + 8000) * 0.2).astype(np.float32)
    energy = Energy(audio)
    level = energy.level(1.1, 1.9)
    assert abs(energy.onset(1.1, 0.0, level) - 1.0) < 0.05
    assert abs(energy.offset(1.9, 4.0, level) - 2.5) < 0.05


def test_artifact_round_trip():
    with tempfile.TemporaryDirectory() as tmp:
        work, audio = Path(tmp) / "w", Path(tmp) / "a.mp3"
        audio.write_bytes(b"abc")
        for s in (1, 2):
            artifact.save_surah(work, s, {"durationMs": s, "words": [[1, 1, 0, 100, -0.1]], "runs": [], "openings": [], "review": {}})
        out = Path(tmp) / "x.json.gz"
        sources = {s: {"bytes": 3, "sha256": artifact.sha256_file(audio)} for s in (1, 2)}
        artifact.pack(work, out, "slug", {"primary": "m"}, sources, surahs=[1, 2])
        loaded = artifact.load(out)
        assert loaded["reciter"] == "slug" and sorted(loaded["surahs"]) == ["1", "2"]
        assert loaded["sources"]["1"]["bytes"] == 3


def test_slices_split_a_reading_said_again_in_verse_order():
    from build_verse_index import assign_passes

    def unit(key, lo, hi):
        return (lo, hi, "verse", key, lo + 10, hi - 10)
    # 9, then 10 and 11 read, then 10 and 11 again (Ajmi, 63:10-11), then 12.
    units = [unit("63:9", 0, 9000), unit("63:10", 10000, 36000), unit("63:11", 36500, 48000),
             unit("63:10", 52000, 78000), unit("63:11", 79000, 92000), unit("63:12", 93000, 99000),
             (2000, 3000, "basmala", "basmala", 2000, 3000)]
    spans = assign_passes(units)
    # Verse 10 keeps both its readings (the first reading of 11 is heard inside it), and 11
    # its second reading: more own-verse time than any other split, and no overlap.
    assert spans["63:10"][:2] == (10000, 78000) and spans["63:11"][:2] == (79000, 92000), spans
    assert spans["63:9"][:2] == (0, 9000) and spans["63:12"][:2] == (93000, 99000), spans
    # The ordinary case: one pass per verse, each its own slice.
    plain = [unit(f"1:{a}", a * 1000, a * 1000 + 800) for a in range(1, 8)]
    assert assign_passes(plain) == {u[3]: (u[0], u[1], u[4], u[5]) for u in plain}


def test_a_verse_ending_in_tanwin_keeps_its_nasal_at_a_run_together_seam():
    from build_verse_index import RATE, SAMPLES_PER_FRAME, ms_to_samples, plan_cuts

    # Two verses read without a pause: sound throughout, the last word of the first aligned to end
    # at 2500 ms. Its tanwin's n is quieter (2560-2640 ms) than the real joint (2760-2840 ms).
    pcm = np.full(ms_to_samples(6000), 3000, dtype=np.int16)
    pcm[ms_to_samples(2560):ms_to_samples(2640)] = 800
    pcm[ms_to_samples(2760):ms_to_samples(2840)] = 1500
    units = [(0, 3600, "verse", "82:13", 100, 2500), (3400, 5900, "verse", "82:14", 3500, 5800)]
    frames = len(pcm) // SAMPLES_PER_FRAME

    def seam_ms(tanwin):
        end = plan_cuts(82, pcm, units, frames, tanwin)["82:13"][1]
        return end * SAMPLES_PER_FRAME * 1000 / RATE
    assert 2500 < seam_ms(frozenset()) < 2660, seam_ms(frozenset())  # without: cut in the nasal
    assert 2700 < seam_ms({"82:13"}) < 2860, seam_ms({"82:13"})      # with: cut at the joint
    # Where the next verse's first word follows at once (Tawfeek 4:62 tawfiqan ula'ika), the n is
    # carried onto it: the nasal is kept only up to that word's attack, never cut into it.
    units[1] = (2400, 5900, "verse", "82:14", 2520, 5800)
    assert seam_ms({"82:13"}) <= 2520, seam_ms({"82:13"})
    # Which verses keep it: tanwin said as a nasal (82:13 before wa-), not one assimilated whole
    # into a following lam (56:32 kathiratin, then la).
    from build_verse_index import tanwin_endings
    assert "82:13" in tanwin_endings(82) and "56:32" not in tanwin_endings(56)


def test_clip_alignment_rebases_each_verse_onto_its_own_clip():
    import build_db
    from reciter_align.clips import clips_digest

    # Surah 1's first two verses, joined with a 1 s gap: clip 2 starts at 3.0 s.
    source = {"kind": "clips", "rate": 16000, "gapSamples": 16000, "sha256": clips_digest([]),
              "clips": [[1, 0, 32000, 1], [2, 48000, 32000, 1]]}
    words = [
        [1, 1, 100, 400, -0.1], [1, 2, 500, 900, -0.1],     # verse 1 in clip 1
        [2, 1, 2950, 3300, -0.1], [2, 2, 3400, 4000, -0.1],  # verse 2: first spike 50 ms into the gap
        [2, 2, 4200, 4600, -0.1],                            # ... and its last word said again
    ]
    runs = [{"ayah": 1, "first": 0, "last": 1, "onsetMs": 90, "offsetMs": 1500},
            {"ayah": 2, "first": 2, "last": 3, "onsetMs": 2990, "offsetMs": 4100},
            {"ayah": 2, "first": 4, "last": 4, "onsetMs": 4190, "offsetMs": 9000}]
    rid = next(iter(build_db.CLIP_ALIGNED_RECITERS))
    slug, _name, file_name = build_db.CLIP_ALIGNED_RECITERS[rid]
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        artifact.save_surah(work, 1, {"durationMs": 5000, "words": words, "runs": runs, "openings": [], "review": {}})
        artifact.pack(work, work / file_name, slug, {}, {1: source}, surahs=[1])
        rows = build_db.load_clip_alignment_timings(rid, {(1, 1): 2, (1, 2): 2}, timing_dir=work)
    assert rows[(1, 1)][0][:2] == [1, 100] and rows[(1, 1)][-1][2] <= 2000, rows[(1, 1)]
    # Rebased by the clip's 3000 ms origin, the early spike held at the clip's start, and the
    # repeat kept as a second pass, ending inside the clip rather than at the far offset.
    assert [seg[:2] for seg in rows[(1, 2)]] == [[1, 0], [2, 400], [2, 1200]], rows[(1, 2)]
    assert rows[(1, 2)][-1][2] <= 2000, rows[(1, 2)]


def main():
    tests = [v for k, v in sorted(globals().items()) if k.startswith("test_")]
    for test in tests:
        test()
        print(f"ok  {test.__name__}")
    print(f"all {len(tests)} reciter_align tests pass")


if __name__ == "__main__":
    main()
