#!/usr/bin/env python3
"""Offline tests for tools/reciter_align (synthetic emissions: no models, no audio files)."""

import sys
import tempfile
from dataclasses import replace
from pathlib import Path

import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parent))

from reciter_align import artifact  # noqa: E402
from reciter_align.acoustics import Energy, SAMPLE_RATE  # noqa: E402
from reciter_align import spelling  # noqa: E402
from reciter_align.backends import MuaalemSkeleton, one_per_hold  # noqa: E402
from reciter_align.acoustics import Energy  # noqa: E402
from reciter_align.pipeline import (_after_the_stop, _at_the_breath, _first_sounds, _heard_only_by_check,  # noqa: E402
                                    _held_starts, _merged_from_the_check, _misspelt, _spoken_forms, _without_false_starts)
from reciter_align.reorder import (  # noqa: E402
    WHOLE_VERSES, best_order, heard_by_one, reorder, said_again, whole_words, with_neighbours)
from reciter_align.slices import on_recording  # noqa: E402
from reciter_align.route import RouteConfig, _rivals, resolve_route  # noqa: E402
from reciter_align.text import ISTIADHA, Word, consonants, letter_names, letters, opening_words, surah_words  # noqa: E402
from reciter_align.viterbi import forced_align, segments  # noqa: E402
from reciter_align.windowed import AlignConfig, Placement, align_route  # noqa: E402

STRIDE = 0.02
V = 44  # blank + one id per Arabic letter


class FakeBackend:
    """Arabic letters as tokens; emissions built by `speak`."""

    name = "fake"
    stride_s = STRIDE
    blank = 0
    star = V
    word_delimiter = None
    spells = False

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
    assert letters(spoken("جَآءَكُم", "مُّوسَىٰ")) == letters("جَآءَكُ")  # and so is a mim, or "qur-rabbi"
    assert letters(spoken("قُل", "رَّبِّ")) == "ق"
    assert spoken("هُدٗى", "لِّلۡمُتَّقِينَ") == "هُدٗى"  # a tanwin's seat is no letter of its own
    assert spoken("مِنۡ", "نُّطۡفَةٖ") == "مِنۡ"  # a written sukun: said, not merged
    assert spoken("إِن", "يُرِدۡنِ") == "إِن"  # nothing doubled to merge into
    assert letters(unmerged("مَّآ")) == "ما"  # a verse's first word is begun after a stop


def test_what_a_stop_and_a_silent_waw_do_to_a_words_letters():
    assert [consonants(w) for w in ("ٱلصَّلَوٰةِ", "ٱلرِّبَوٰٓاْ", "ٱلسَّمَٰوَٰتِ")] == ["صل", "رب", "سموت"]
    verse = [w for w in surah_words(7, merged=False) if w.ayah == 42][10:13]  # "as-habu l-jannati hum"
    forms = lambda words: [consonants(w.text) for w in _spoken_forms(
        words, surah_words(7), surah_words(7, spoken_ends=False), by_sound=True)]
    assert forms(verse)[1] == "لجن" and forms([verse[1], verse[0]])[0] == "لجنه"
    lahu = [w for w in surah_words(49, merged=False) if w.ayah == 2][11:13]
    assert consonants(lahu[0].text) == "لهو"
    at_a_stop = _spoken_forms(lahu[:1], surah_words(49), surah_words(49, spoken_ends=False), by_sound=True)
    assert consonants(at_a_stop[0].text) == "له"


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
    # Al-Shatri 2:22: one restart explained from two gaps, as words 8-15 and as 8-14.
    assert _rivals((14, [None] * 8, False, 287.0, None), 13, [None] * 7, False)
    assert not _rivals((14, [None] * 8, False, 287.0, None), 7, [None], False)  # "wa-anzala" first said twice


class SpellingBackend(FakeBackend):
    """A phoneme model: the letters sounded, and the bars such a model sets."""

    spells = True
    route = MuaalemSkeleton.route
    vocab = {chr(0x620 + i): i for i in range(1, V)}

    def tokens(self, word):
        return [ord(c) - 0x620 for c in consonants(word)]


def test_a_shadda_is_one_sound_and_wasl_none():
    assert consonants("إِنَّ") == "ءن"
    assert consonants("ٱللَّهُ") == "له"
    assert consonants("ٱلرَّحۡمَٰنِ") == "رحمن"
    assert consonants("فَأۡوُۥٓاْ") == "فءو"
    assert consonants("يُحۡيِيكُمۡ") == "يحييكم"  # said twice
    # The letters surahs open with are said by name. Given as written (l, m, r), Al-Shatri's 13:1
    # lit its first word on the closing raa, 9 s after he began it.
    assert consonants("الٓمٓرۚ") == "ءلفلميمر"
    assert consonants("طسٓمٓ") == "طسيميم"
    assert consonants("كٓهيعٓصٓ") == "كفهيعينصد"
    named = [(s, w.ayah) for s in range(1, 115) for w in surah_words(s) if letter_names(w.text)]
    assert len(named) == 30 and (42, 2) in named, named


def test_a_held_letter_is_heard_once():
    # A ghunna comes out as m . m . m; "mama" as m a m, and a letter said again much later is new.
    m, a = 1, 2
    p = np.full((40, 3), 0.01)
    p[:, 0] = 0.98
    for t, k in ((2, m), (5, m), (8, m), (12, a), (15, m), (35, m)):
        p[t] = 0.01
        p[t, k] = 0.98
    best = one_per_hold(p, np.array([0, 10, 10])).argmax(axis=1)
    assert [t for t in range(40) if best[t]] == [2, 12, 15, 35]


def _said_again(ayah, order):
    """`resolve_route` on al-Baqara `ayah` read in the word order given, by a phoneme model."""
    backend = SpellingBackend()
    verse = [w for w in surah_words(2) if w.ayah == ayah]
    # As sure of its letters as these models are (a letter left out costs about 9, not 3).
    em, _ = speak(backend, [(verse[p - 1].text, 0.4) for p in order], faint=range(len(order)), faint_prob=0.9899)
    bars = RouteConfig(**{**backend.route, "max_phrase": 8})  # as far as these cases go back
    route, placed, _ = resolve_route(em, backend, verse, STRIDE, cfg=bars)
    return backend, em, route, placed


def test_quick_and_early_ending_repeats_are_found_by_a_phoneme_model():
    for ayah, order in (
        (8, [*range(1, 11), 9, 10, 11]),              # Al-Shatri: "wa ma hum" twice
        (14, [*range(1, 12), *range(11, 17)]),        # Al-Shatri: "qalu" twice
        (14, [*range(1, 14), *range(7, 17)]),         # Abdul Basit: was given 1-9 again
        (22, [*range(1, 18), *range(12, 24)]),        # Abdul Basit: was given 13-19 again
        (22, [*range(1, 9), *range(8, 16), *range(8, 24)]),  # Al-Shatri: two restarts, one inside the other
    ):
        backend, em, route, _ = _said_again(ayah, order)
        assert [w.pos for w in route] == order, (ayah, [w.pos for w in route])
        assert spelling.mismatches(em, backend, route) == []


def test_the_check_model_settles_a_near_tie():
    # Minshawi 67:20, whole verse twice: the primary barely hears the first reading's last word.
    backend = SpellingBackend()
    verse = [w for w in surah_words(67) if w.ayah == 20]
    script = [(w.text, 0.4) for w in verse * 2]
    clear, _ = speak(backend, script, faint=range(30), faint_prob=0.9899)
    dim, starts = speak(backend, script, faint=range(30), faint_prob=0.9899)
    last = slice(starts[14], starts[14] + 4)  # two of its letters
    dim[last, :V] = np.log(0.001 / (V - 1))
    dim[last, 0] = np.log(0.999)
    route, _, _ = resolve_route(dim, backend, verse, STRIDE, cfg=RouteConfig(**backend.route),
                                check=(clear, backend))
    assert [w.pos for w in route] == [*range(1, 16)] * 2, [w.pos for w in route]


def test_the_whole_verse_pass_finds_every_restart_and_invents_none():
    # Three restarts close together, as in Al-Shatri 4:56, where the route search left one out.
    backend = SpellingBackend()
    verse = [w for w in surah_words(2) if w.ayah == 8]
    order = [*range(1, 5), *range(3, 8), *range(7, 10), *range(5, 12)]
    em, _ = speak(backend, [(verse[p - 1].text, 0.12) for p in order], 0.3, range(len(order)), 0.9899)
    tokens = [backend.tokens(w.text) for w in verse]
    assert [i + 1 for i in best_order(em, backend.blank, tokens)] == order
    route = reorder(verse, [(em, backend)] * 2)
    assert [w.pos for w in route] == order
    assert [w.inserted for w in route] == [p in order[:i] for i, p in enumerate(order)]
    assert reorder(route, [(em, backend)] * 2) is route  # already the best
    plain, _ = speak(backend, [(w.text, 0.12) for w in verse], 0.3, range(len(verse)), 0.9899)
    assert reorder(verse, [(plain, backend)] * 2) is verse
    assert [w.pos for w in reorder(route, [(plain, backend)] * 2)] == list(range(1, len(verse) + 1))


def test_words_both_models_heard_need_not_convince_both_alike():
    """Ash-Shuraym 44:37 "a-hum khayrun am" twice, the first time faintly for the second model."""
    backend = SpellingBackend()
    verse = [w for w in surah_words(44) if w.ayah == 37]
    order = [1, 2, 3, *range(1, len(verse) + 1)]
    em, starts = speak(backend, [(verse[p - 1].text, 0.12) for p in order], 0.3, range(len(order)), 0.9899)
    unsure = em.copy()
    for t in range(starts[3]):
        letter = int(em[t].argmax())
        if letter != backend.blank:
            unsure[t, letter], unsure[t, backend.blank] = np.log(0.2), np.log(0.79)
    both = [(em, backend), (unsure, backend)]
    assert reorder(verse, both) is verse
    assert [w.pos for w in reorder(verse, both, left_over=True)] == order


def test_a_word_said_twice_that_one_model_caught_only_the_tail_of():
    """Alafasy 9:50 "wa yatawallaw", the second time w-l-w to one model; 7:42, a stopped ta marbuta."""
    backend = SpellingBackend()
    joined = lambda s: lambda words: _spoken_forms(words, surah_words(s), surah_words(s, spoken_ends=False), by_sound=True)
    verse = [w for w in surah_words(9, merged=False) if w.ayah == 50]
    order = [*range(1, 15), 14, 15, 16]
    said = [w.text for w in joined(9)([replace(verse[p - 1], inserted=i == 14) for i, p in enumerate(order)])]
    em, starts = speak(backend, [(w, 0.12) for w in said], 0.3)
    tail, letters_in = em.copy(), 0
    for t in range(starts[14], starts[15]):  # its first two letters not heard
        if tail[t].argmax() != backend.blank and letters_in < 2:
            tail[t] = em[starts[14] - 1]
            letters_in += 1
    route = said_again(verse, [(em, backend), (tail, backend)], joined(9))
    assert [w.pos for w in route] == order and [w.pos for w in route if w.inserted] == [14]
    plain, _ = speak(backend, [(w.text, 0.12) for w in joined(9)(verse)], 0.3)
    assert said_again(verse, [(plain, backend)] * 2, joined(9)) is verse  # nor is anything made up

    # "... as-habu l-jannah", back to "ula'ika": no "hum" before the step
    verse = [w for w in surah_words(7, merged=False) if w.ayah == 42]
    order = [*range(1, 13), *range(10, 16)]
    words = joined(7)([verse[p - 1] for p in order])
    em, _ = speak(backend, [(w.text, 0.12) for w in words], 0.3)
    wrong = [*verse[:13], *(replace(w, inserted=True) for w in verse[9:])]
    assert [w.pos for w in said_again(wrong, [(em, backend)] * 2, joined(7))] == order


def test_one_letter_held_is_not_a_word_said_twice():
    backend = SpellingBackend()  # Husary 23:44 "li-qawmil-la", the lam held
    verse = [w for w in surah_words(23, merged=False) if w.ayah == 44]
    joined = lambda words: _spoken_forms(words, surah_words(23), surah_words(23, spoken_ends=False), by_sound=True)
    said = [w.text for w in joined(verse)]
    em, _ = speak(backend, [(w, 0.12) for w in [*said[:17], "لَ", *said[17:]]], 0.3)
    assert said_again(verse, [(em, backend)] * 2, joined) is verse


def test_a_reciter_who_runs_into_the_next_verse_and_comes_back():
    backend = SpellingBackend()
    around = [w for w in surah_words(81, merged=False) if w.ayah in (16, 17, 18)]
    verse = [w for w in around if w.ayah == 17]
    script = verse + [w for w in around if w.ayah == 18] + verse
    em, _ = speak(backend, [(w.text, 0.12) for w in script], 0.3)
    false_repeats = verse + [replace(w, inserted=True) for w in verse[1:] + verse]
    told = with_neighbours(false_repeats, [(em, backend)] * 2, around)
    assert [(w.ayah, w.pos) for w in told] == [(w.ayah, w.pos) for w in script]
    assert [w.inserted for w in told] == [False] * 3 + [True] * 6
    plain, _ = speak(backend, [(w.text, 0.12) for w in verse], 0.3)
    assert with_neighbours(verse, [(plain, backend)] * 2, around) is verse
    # The other verse alone never stands in for this one's words.
    other, _ = speak(backend, [(w.text, 0.12) for w in script[3:6]], 0.3)
    assert with_neighbours(verse, [(other, backend)] * 2, around) is verse


def test_a_reciter_who_reads_on_for_verses_and_takes_them_again():
    # Al-Ajmi 70:10 reads 10, then 6 to 10; the route began before its verse and lost the first reading.
    backend = SpellingBackend()
    around = [w for w in surah_words(70, merged=False) if w.ayah <= 20]
    at = lambda *ayahs: [w for a in ayahs for w in around if w.ayah == a]  # noqa: E731
    script = at(10, 6, 7, 8, 9, 10)
    em, _ = speak(backend, [(w.text, 0.12) for w in script], 0.3)
    route = [replace(w, inserted=True) for w in at(6, 7, 8, 9)] + at(10)
    told = with_neighbours(route, [(em, backend)] * 2, around, {10}, 24.0)  # synthetic letters weigh less than real ones
    assert [(w.ayah, w.pos) for w in told] == [(w.ayah, w.pos) for w in script]
    # A few letters that would pass for a word of a verse further off are not enough.
    plain, _ = speak(backend, [(w.text, 0.12) for w in at(10) + at(3)[:1]], 0.3)
    assert with_neighbours(at(10), [(plain, backend)] * 2, around, {10}, WHOLE_VERSES) == at(10)


def test_a_repeat_one_model_is_silent_in_is_settled_by_the_third():
    # Noreen Siddique 28:80: "waylakum thawabu 'llahi khayrun liman amana" twice, four letters of it to one model.
    backend = SpellingBackend()
    verse = [w for w in surah_words(28, merged=False) if w.ayah == 80]
    order = [*range(1, 11), *range(6, 17)]
    said = [verse[p - 1] for p in order]
    full, starts = speak(backend, [(w.text, 0.12) for w in said], 0.3)
    deaf = full.copy()
    deaf[starts[10]:starts[15]] = full[-1]  # the second model writes nothing through the repeat
    once, _ = speak(backend, [(w.text, 0.12) for w in verse], 0.3)
    both = [(full, backend), (deaf, backend)]
    told = heard_by_one(verse, both, verse, lambda: (full, backend))
    assert [w.pos for w in told] == order
    assert [w.inserted for w in told] == [False] * 10 + [True] * 5 + [False] * 6
    assert heard_by_one(verse, both, verse, lambda: (deaf, backend)) is verse

    def never():
        raise AssertionError("asked for nothing")
    assert heard_by_one(verse, [(once, backend)] * 2, verse, never) is verse


def test_a_word_said_whole_before_the_restart_is_a_repeat_not_a_fragment():
    # Al-Muaiqly 34:16 "jannatayni, jannatayni": it had been a word broken off after three letters.
    backend = SpellingBackend()
    verse = [w for w in surah_words(34, merged=False) if w.ayah == 16]
    part = replace(verse[7], text=letters(verse[7].text)[:3], kind="fragment", inserted=True)
    route = [*verse[:7], part, *verse[7:]]
    twice, _ = speak(backend, [(w.text, 0.12) for w in [*verse[:8], *verse[7:]]], 0.3)
    told = whole_words(route, [(twice, backend)] * 2)
    assert [w.pos for w in told] == [*range(1, 9), *range(8, 17)] and all(w.kind == "verse" for w in told)
    broken, _ = speak(backend, [(w.text, 0.12) for w in route], 0.3)
    assert whole_words(route, [(broken, backend)] * 2) is route


def test_speech_without_a_word_and_words_without_speech_are_reported():
    backend, em, route, _ = _said_again(8, [*range(1, 11), 9, 10, 11])
    verse = [w for w in route if not w.inserted]
    (kind, _at, n), = spelling.mismatches(em, backend, verse)
    assert (kind, n) == ("heard", 4), (kind, n)
    again = route[:4] + route[1:]
    assert {kind for kind, _at, _n in spelling.mismatches(em, backend, again)} == {"written"}
    both = [(em, backend), (em, backend)]
    assert [m["kind"] for m in _misspelt(verse, {}, both)] == ["heard"]
    assert _misspelt(route, {}, both) == []


def test_a_wasl_word_after_a_stop_starts_at_its_hamza():
    backend = SpellingBackend()
    verse = [w for w in surah_words(2) if w.ayah == 15]  # "Allahu yastahzi'u"
    em, starts = speak(backend, [("ء", 0.5)] + [(w.text, 0.6 if i == 0 else 0.2) for i, w in enumerate(verse)])
    placed = align_route(em, backend.blank, backend.star, [backend.tokens(w.text) for w in verse], STRIDE)
    assert placed[0].start == starts[1]
    opened = _first_sounds(em, backend, verse, placed)
    assert opened[0].start == starts[0]
    assert [p.start for p in opened[1:]] == starts[2:]
    marked = [replace(verse[0], text="\u06de" + verse[0].text), *verse[1:]]  # 24:35 opens on the hizb mark
    assert _first_sounds(em, backend, marked, placed)[0].start == starts[0]
    # The hamza that ends the word before is that word's own (2:20 "sha'a Allahu").
    pair = [w for w in surah_words(2) if w.ayah == 20][14:16]
    em, starts = speak(backend, [(w.text, 0.3) for w in pair])
    placed = align_route(em, backend.blank, backend.star, [backend.tokens(w.text) for w in pair], STRIDE)
    assert [p.start for p in _first_sounds(em, backend, pair, placed)] == starts


def test_a_word_whose_first_letter_is_held_starts_at_its_first_hearing():
    backend = SpellingBackend()
    pair = [w for w in surah_words(2) if w.ayah == 43][:2]  # "wa aqimu s-salah"
    for gap, moved in ((0.4, True), (2.2, False)):
        em, starts = speak(backend, [("وَءقيم", 0.3), ("صَ", 0.2), (pair[1].text, gap)])
        # The long u of "aqimu" is not said, so its waw may lie anywhere up to the second sad.
        late = [Placement(starts[0], starts[2] - 1, 0.0), Placement(starts[2], starts[2] + 5, 0.0)]
        got = _first_sounds(em, backend, pair, late)
        assert [p.start for p in got] == [starts[0], starts[1 if moved else 2]], (gap, got)
        assert got[0].end <= got[1].start


def test_a_word_does_not_take_the_letter_of_the_word_before():
    backend = SpellingBackend()
    pair = [w for w in surah_words(3) if w.ayah == 190][-2:]  # "li-uli l-albab": one lam each
    em, starts = speak(backend, [(w.text, 0.3) for w in pair])
    placed = align_route(em, backend.blank, backend.star, [backend.tokens(w.text) for w in pair], STRIDE)
    assert _first_sounds(em, backend, pair, placed) == placed


def test_a_word_does_not_take_the_letter_the_word_before_stopped_on():
    backend = SpellingBackend()
    # "al-haqq. qad", its qaf bounced; "al-jannah. hum", its ta marbuta a ha at the stop.
    for (surah, ayah, position), extra in (((7, 105, 10), "ق"), ((2, 82, 8), "ه")):
        pair = [w for w in surah_words(surah) if w.ayah == ayah][position - 2:position]
        em, starts = speak(backend, [(pair[0].text, 0.3), (extra, 0.1), (pair[1].text, 1.0)])
        late = [Placement(starts[0], starts[1] - 2, 0.0), Placement(starts[2], starts[2] + 5, 0.0)]
        assert _first_sounds(em, backend, pair, late) == late
    # But "ghuduwwan wa'ashiyyan" is said "ghuduwwaw-wa": that waw opens the second word.
    pair = [w for w in surah_words(40) if w.ayah == 46][3:5]
    em, starts = speak(backend, [(pair[0].text, 0.3), ("و", 0.2), (pair[1].text, 0.6)])
    late = [Placement(starts[0], starts[1] - 2, 0.0), Placement(starts[2], starts[2] + 5, 0.0)]
    assert _first_sounds(em, backend, pair, late)[1].start == starts[1]


def test_a_first_sound_counts_only_where_both_models_hear_it():
    backend = SpellingBackend()
    pair = [w for w in surah_words(2) if w.ayah == 70][5:7]  # "lana ma", its nun misheard as a mim
    em, starts = speak(backend, [("لَ", 0.3), ("مَ", 0.3), (pair[1].text, 0.6)])
    other, _ = speak(backend, [("لَ", 0.3), ("نَ", 0.3), (pair[1].text, 0.6)])
    late = [Placement(starts[0], starts[2] - 1, 0.0), Placement(starts[2], starts[2] + 5, 0.0)]
    assert _first_sounds(em, backend, pair, late, (em, backend))[1].start == starts[1]
    assert _first_sounds(em, backend, pair, late, (other, backend)) == late


def test_a_last_letter_merges_only_into_the_word_said_next():
    lahum, ma = [w for w in surah_words(50) if w.ayah == 35][:2]
    route = _spoken_forms([lahum, lahum, ma], surah_words(50), surah_words(50, spoken_ends=False))
    assert [consonants(w.text) for w in route] == ["لهم", "له", "م"]


def test_a_nun_before_a_ya_or_waw_is_not_listened_for():
    an, yakhafa = [w for w in surah_words(2) if w.ayah == 229][16:18]
    words, whole = surah_words(2), surah_words(2, spoken_ends=False)
    pair = [an, yakhafa]
    assert consonants(_spoken_forms(pair, words, whole, by_sound=True)[0].text) == "ء"
    assert consonants(_spoken_forms(pair, words, whole)[0].text) == "ءن"  # the letter models keep it
    assert consonants(_spoken_forms([an, an], words, whole, by_sound=True)[0].text) == "ءن"  # stopped on


def test_a_held_first_letter_both_models_hear_is_no_question():
    backend = SpellingBackend()
    pair = [w for w in surah_words(30) if w.ayah == 54][16:18]  # "da'fan wa shaybatan", its waw held
    em, starts = speak(backend, [(pair[0].text, 0.3), ("وَ", 0.2), (pair[1].text, 0.8)])
    placed = [Placement(starts[0], starts[1], 0.0), Placement(starts[1], starts[2] + 5, 0.0)]
    later = {1: (starts[2] - starts[1]) * STRIDE}
    assert _held_starts(em, backend, em, backend, pair, placed, later) == {1}
    assert _held_starts(em, backend, em, backend, pair, placed, {1: -0.6}) == set()
    assert _held_starts(em, backend, em, backend, pair, placed, {1: 4.0}) == set()  # stopped on, not held
    deaf, _ = speak(backend, [(pair[0].text, 0.3), ("سَ", 0.2), (pair[1].text, 0.8)])
    assert _held_starts(em, backend, deaf, backend, pair, placed, later) == set()


def test_a_step_back_falls_at_the_breath():
    backend = SpellingBackend()
    verse = {w.pos: w for w in surah_words(3, merged=False) if w.ayah == 55}  # "alladhina kafaru" is 11-12 and 17-18
    tokens = lambda ayah, pos: backend.tokens(verse[pos].text) if pos in verse else None
    wanted = {17: [*range(1, 19), *range(13, 31)], 15: [*range(1, 17), *range(11, 31)]}
    for breath, (order, other) in {18: (wanted[17], wanted[15]), 16: (wanted[15], wanted[17])}.items():
        said = [Word(55, q, verse[q].text, inserted=q in other[:i]) for i, q in enumerate(other)]
        em, starts = speak(backend, [(w.text, 3.0 if i == breath else 0.3) for i, w in enumerate(said)])
        placed = align_route(em, backend.blank, backend.star, [backend.tokens(w.text) for w in said], STRIDE)
        got = _at_the_breath(said, placed, tokens, STRIDE)
        assert [w.pos for w in got] == order, (breath, [w.pos for w in got])
        assert [w.inserted for w in got] == [q in order[:i] for i, q in enumerate(order)]
        assert _at_the_breath(got, placed, tokens, STRIDE) is got
        # The longer gap is a held sound, the shorter one silence: silence is the breath.
        audio = np.random.default_rng(1).normal(0, 0.1, round(len(em) * STRIDE * 16000)).astype(np.float32)
        real = 16 if breath == 18 else 18
        audio[round(placed[real - 1].end * STRIDE * 16000):round(placed[real].start * STRIDE * 16000)] *= 1e-3
        assert [w.pos for w in _at_the_breath(got, placed, tokens, STRIDE, Energy(audio))] == other


def test_the_letter_before_a_word_is_not_its_start():
    backend = SpellingBackend()
    pair = [w for w in surah_words(77) if w.ayah == 24][:2]  # "waylun yawma'idhin", a ya in each
    em, starts = speak(backend, [("وَ", 0.1), ("يَ", 0.08), ("لَ", 0.08), ("يَ", 0.2), (pair[1].text, 0.8)])
    placed = [Placement(starts[0], starts[3], 0.0), Placement(starts[3], starts[4] + 5, 0.0)]
    later = {1: (starts[4] - starts[3]) * STRIDE}
    assert _held_starts(em, backend, em, backend, pair, placed, later) == {1}


def test_a_letter_misheard_for_the_words_first_is_the_word_befores():
    backend = SpellingBackend()  # Hani 55:56 "qablahum wa la": the m a w to one model, an m to the other
    pair = [w for w in surah_words(55) if w.ayah == 56][6:8]
    em, starts = speak(backend, [("قَبۡلَهُ", 0.1), ("وَ", 0.2), (pair[1].text, 0.6)])
    other, _ = speak(backend, [("قَبۡلَهُ", 0.1), ("مَ", 0.2), (pair[1].text, 0.6)])
    placed = [Placement(starts[0], starts[1], 0.0), Placement(starts[2], starts[2] + 5, 0.0)]
    assert _first_sounds(em, backend, pair, placed, (other, backend))[1].start == starts[2]
    assert _first_sounds(em, backend, pair, placed, (em, backend))[1].start == starts[1]  # both: held


def test_a_merged_letter_before_a_long_stop_closes_the_word_before():
    backend = SpellingBackend()
    pair = [w for w in surah_words(16) if w.ayah == 10][6:8]  # "lakum. minhu", the text written for no stop
    for gap, moved in ((0.6, False), (4.0, True)):
        em, starts = speak(backend, [("لَكُ", 0.1), ("مَ", 0.1), (pair[1].text, gap)])
        placed = [Placement(starts[0], starts[1], 0.0), Placement(starts[1], starts[2] + 5, 0.0)]
        assert _first_sounds(em, backend, pair, placed)[1].start == starts[2 if moved else 1], gap


def test_a_verse_opens_on_its_first_sound_whichever_model_hears_it():
    backend = SpellingBackend()
    word = [w for w in surah_words(2) if w.ayah == 43][1:2]
    first = consonants(word[0].text)[0]
    em, starts = speak(backend, [(first + "َ", 0.2), (word[0].text, 0.6)])
    other, _ = speak(backend, [("سَ", 0.2), (word[0].text, 0.6)])
    late = [Placement(starts[1], starts[1] + 5, 0.0)]
    assert _first_sounds(em, backend, word, late, (other, backend))[0].start == starts[0]


def test_a_model_gone_silent_is_noticed():
    from reciter_align.batch import deaf_spans
    backend = SpellingBackend()
    verse = [w for w in surah_words(2) if w.ayah == 43]
    em, starts = speak(backend, [(w.text, 0.3) for w in verse])
    silent = em.copy()
    silent[starts[2]:starts[5]] = np.log(1e-4)
    silent[starts[2]:starts[5], backend.blank] = 0
    (lo, hi), = deaf_spans(silent, backend, em, backend)
    assert lo < starts[2] * STRIDE <= starts[5] * STRIDE <= hi + STRIDE, (lo, hi)
    assert deaf_spans(em, backend, silent, backend) == [] == deaf_spans(em, backend, em, backend)


def test_a_clip_is_placed_whole():
    """Minshawi's 30:21 "baynakum mawadda", slow: the mim at the seam went to the wildcard."""
    backend = SpellingBackend()
    verse = [w for w in surah_words(30) if w.ayah == 21]
    tokens = [backend.tokens(w.text) for w in verse]
    for gap in (1.6, 13):  # and a verse over the four minutes of a window (Husary 2:282)
        em, starts = speak(backend, [(w.text, gap) for w in verse])
        placed = align_route(em, backend.blank, backend.star, tokens, STRIDE, AlignConfig(whole=True))
        assert [p.start for p in placed] == starts, gap


def test_the_last_word_is_not_left_to_the_wildcard():
    backend = SpellingBackend()
    verse = [w for w in surah_words(89) if w.ayah == 21]  # "... dakkan dakka": the first's k is heard twice
    em, starts = speak(backend, [(w.text, 0.4) for w in verse[:-1]] + [("كَن", 0.4), (verse[-1].text, 0.9)])
    placed = align_route(em, backend.blank, backend.star, [backend.tokens(w.text) for w in verse], STRIDE,
                         AlignConfig(whole=True))
    assert placed[-1].start == starts[-1]


def test_a_letter_said_as_the_next_is_not_listened_for():
    assert consonants("لِلنَّاسِ") == "لنس" and consonants("أَرَدتُّمۡ") == "ءرتم"
    assert consonants("لِلَّهِ") == "لله" and consonants("تَأۡمُرُوٓنِّيٓ") == "تءمروني"


def test_a_false_start_is_a_first_try_both_models_hear():
    backend = SpellingBackend()
    tabaan = [w for w in surah_words(40) if w.ayah == 47][11]
    part = replace(tabaan, text="تَبَ", kind="fragment", inserted=True)
    for said, kept in (([(tabaan.text, 0.3)], [tabaan]), ([("تَبَ", 0.3), (tabaan.text, 0.4)], [part, tabaan])):
        em, starts = speak(backend, said)
        placed = ([Placement(starts[0], starts[0] + 4, 0.0), Placement(starts[0] + 4, starts[0] + 20, 0.0)]
                  if len(said) == 1 else [Placement(t, t + 9, 0.0) for t in starts])
        assert _without_false_starts([part, tabaan], placed, [(em, backend)] * 2) == kept


def test_the_t_that_closes_the_word_before_opens_no_word():
    backend = SpellingBackend()
    pair = [w for w in surah_words(2) if w.ayah == 144][7:9]  # "qiblatan tarda"
    em, starts = speak(backend, [("قِبلَ", 0.3), ("تَ", 0.2), ("نَ", 0.2), (pair[1].text, 0.6)])
    placed = [Placement(starts[0], starts[1], 0.0), Placement(starts[1], starts[3] + 8, 0.0)]
    assert _first_sounds(em, backend, pair, placed)[1].start == starts[3]


def test_a_stop_sign_read_through_is_no_stop():
    backend = SpellingBackend()
    pair = [w for w in surah_words(10) if w.ayah == 23][14:16]  # "anfusikum mata'a", one held mim
    em, starts = speak(backend, [("ءَنفُسِكُ", 0.3), ("مَ", 0.2), ("تَعَ", 0.8)])
    late = [Placement(starts[0], starts[1] + 4, 0.0), Placement(starts[1] + 12, starts[2] + 8, 0.0)]
    audio = np.random.default_rng(1).normal(0, 0.1, round(len(em) * STRIDE * 16000)).astype(np.float32)
    assert _first_sounds(em, backend, pair, late, energy=Energy(audio))[1].start == starts[1]
    audio[round((starts[1] + 5) * STRIDE * 16000):round((starts[1] + 12) * STRIDE * 16000)] *= 1e-3
    assert _first_sounds(em, backend, pair, late, energy=Energy(audio))[1].start == late[1].start


def test_a_word_does_not_light_through_the_stop_before_it():
    backend = SpellingBackend()

    def case(surah, ayah, position, closing, gap, quiet, said_again=True):
        """(start before the stop, start after it, what the rule gives)"""
        pair = [w for w in surah_words(surah) if w.ayah == ayah][position - 2:position]
        text = pair[1].text
        script = [(pair[0].text, 0.4), (closing + "َ", 0.1), (text if said_again else consonants(text)[1:] + "َ", gap)]
        em, starts = speak(backend, script)
        audio = np.random.default_rng(1).normal(0, 0.1, round(len(em) * STRIDE * 16000)).astype(np.float32)
        audio[round((starts[1] + 3) * STRIDE * 16000):round((starts[2] - 1) * STRIDE * 16000)] *= quiet
        placed = [Placement(starts[0], starts[1], 0.0), Placement(starts[1], starts[2] + 5, 0.0)]
        return starts[1], starts[2], _after_the_stop(em, backend, placed, pair, Energy(audio))[1].start

    before, after, got = case(2, 82, 8, "ه", 0.5, 0.05)  # "al-jannah. hum", Alafasy
    assert got == after
    before, after, got = case(39, 4, 13, "ه", 2.8, 1e-3, said_again=False)  # "subhanah. huwa", the h only once
    assert before < after - 5 <= got < after
    # One letter held, humming on through the nose (Minshawi's Mujawwad 2:209), no sign to stop at.
    before, after, got = case(2, 209, 3, "م", 1.4, 0.08)
    assert got == before
    before, after, got = case(2, 82, 8, "ه", 0.5, 0.5)  # no stop to hear
    assert got == before
    # The two sounds of a doubled t, with the voice shut off between (28:77 "ad-dunya" likewise).
    before, after, got = case(11, 27, 14, "ت", 0.6, 0.01)
    assert got == before


def test_a_ta_marbuta_heard_ends_its_word():
    backend = SpellingBackend()
    pair = [w for w in surah_words(54) if w.ayah == 2][2:4]  # "ayatan yu'ridu", the ya held; aya has one too
    em, starts = speak(backend, [("ءَيَ", 0.2), ("تَ", 0.1), ("يُ", 0.2), (pair[1].text, 0.6)])
    late = [Placement(starts[0], starts[2] + 1, 0.0), Placement(starts[3], starts[3] + 9, 0.0)]
    assert _first_sounds(em, backend, pair, late)[1].start == starts[2]


def test_the_first_of_two_same_letters_is_the_word_befores():
    backend = SpellingBackend()
    pair = [w for w in surah_words(53) if w.ayah == 4][-2:]  # "wahyuy-yuha", the ya held
    em, starts = speak(backend, [("وَحيُ", 0.3), ("يُ", 0.2), (pair[1].text, 0.6)])
    late = [Placement(starts[0], starts[1] + 1, 0.0), Placement(starts[2], starts[2] + 9, 0.0)]
    assert _first_sounds(em, backend, pair, late)[1].start == starts[1]


def test_a_first_letter_only_the_second_model_makes_out():
    backend = SpellingBackend()
    pair = [w for w in surah_words(25) if w.ayah == 74][8:10]  # "qurrata a'yunin", its hamza
    em, starts = speak(backend, [("قُرَ", 0.3), ("تَ", 0.1), ("عيُنِ", 0.4)])
    other, theirs = speak(backend, [("قُرَ", 0.3), ("تَ", 0.1), ("ءَ", 0.1), ("عيُنِ", 0.2)])
    placed = [Placement(starts[0], starts[1], 0.0), Placement(starts[1], starts[2] + 9, 0.0)]
    got = _first_sounds(em, backend, pair, placed, (other, backend))[1].start
    assert abs(got - theirs[2] - 0.06 / STRIDE) <= 1, (got, theirs)


def test_a_waw_that_merges_opens_the_next_word():
    from reciter_align.text import spoken
    words = {(w.ayah, w.pos): w.text for w in surah_words(38, spoken_ends=False)}
    assert consonants(spoken(words[3, 7], words[3, 8])) == "فند"  # "fanadaw-walata"
    assert spoken("كَفَرُواْ", "وَصَدُّواْ") == "كَفَرُواْ"


def test_a_merged_nasal_is_one_sound_whichever_letter_each_model_makes_of_it():
    backend = SpellingBackend()
    pair = [w for w in surah_words(17) if w.ayah == 20][:2]  # "kullan-numiddu"
    em, starts = speak(backend, [(pair[0].text, 0.2), ("مَ", 0.2), (pair[1].text, 0.4)])
    other, _ = speak(backend, [(pair[0].text, 0.2), ("نَ", 0.2), (pair[1].text, 0.4)])
    placed = [Placement(starts[0], starts[1], 0.0), Placement(starts[2], starts[2] + 8, 0.0)]
    assert _first_sounds(em, backend, pair, placed, (other, backend))[1].start == starts[1]


def test_what_only_the_second_model_hears():
    backend = SpellingBackend()
    # The verse's first letter, silence to the first model (As-Sudais 86:3).
    word = [w for w in surah_words(86) if w.ayah == 3][:1]
    em, starts = speak(backend, [("جمُ", 0.7)])
    other, theirs = speak(backend, [("نَ", 0.3), ("جمُ", 0.3)])
    got = _first_sounds(em, backend, word, [Placement(starts[0], starts[0] + 8, 0.0)], (other, backend))
    assert abs(got[0].start - theirs[0] - 0.06 / STRIDE) <= 1, (got, theirs)
    # A held r the first model made other letters of (As-Sudais 2:43).
    pair = [w for w in surah_words(2) if w.ayah == 43][-2:]  # "ma'a r-raki'in"
    em, starts = speak(backend, [(pair[0].text, 0.2), ("ظَلَ", 0.2), (pair[1].text, 0.4)])
    other, theirs = speak(backend, [(pair[0].text, 0.2), ("رَ", 0.2), (pair[1].text, 0.4)])
    placed = [Placement(starts[0], starts[0] + 4, 0.0), Placement(starts[2], starts[2] + 8, 0.0)]
    later = {1: (theirs[1] - starts[2]) * STRIDE}
    assert _heard_only_by_check(em, backend, other, backend, pair, placed, later) == [1]
    assert _heard_only_by_check(em, backend, em, backend, pair, placed, later) == []


def test_a_merged_letter_the_first_model_hears_only_as_it_ends():
    """49:11 "qawmum-min": Hani holds the m a second; only the second model has it from its start."""
    backend = SpellingBackend()
    pair = [w for w in surah_words(49) if w.ayah == 11][5:7]
    em, starts = speak(backend, [(pair[0].text, 0.2), (pair[1].text, 1.2)])
    placed = [Placement(starts[0], starts[0] + 8, 0.0), Placement(starts[1], starts[1] + 8, 0.0)]
    other, theirs = speak(backend, [(pair[0].text, 0.2), ("مَ", 0.2), (pair[1].text, 1.0)])
    sooner = {1: (theirs[1] - starts[1]) * STRIDE}
    assert _merged_from_the_check(backend, other, backend, pair, placed, sooner, None) == [1]
    # One m only is the end of "qawm"; the word before a stop keeps it.
    once, _ = speak(backend, [(pair[0].text, 0.2), (pair[1].text, 1.2)])
    assert _merged_from_the_check(backend, once, backend, pair, placed, sooner, None) == []
    # And a pause between is a stop, whatever is heard.
    quiet = Energy(np.concatenate([np.full(int(16000 * (theirs[1] * STRIDE + 0.1)), 0.1), np.zeros(16000 * 3)]).astype(np.float32))
    assert _merged_from_the_check(backend, other, backend, pair, placed, sooner, quiet) == []
    # A tanwin into a waw is not written: only after a word that closes on a waw of its own ("lahwun wa zina").
    for ayah, first, merged in ((20, 5, True), (20, 4, False)):  # the other is "la'ibun wa lahw"
        pair = [w for w in surah_words(57) if w.ayah == ayah][first:first + 2]
        em, starts = speak(backend, [(pair[0].text, 0.2), (pair[1].text, 1.2)])
        placed = [Placement(starts[0], starts[0] + 8, 0.0), Placement(starts[1], starts[1] + 8, 0.0)]
        other, theirs = speak(backend, [(pair[0].text, 0.2), ("وَ", 0.2), (pair[1].text, 1.0)])
        sooner = {1: (theirs[1] - starts[1]) * STRIDE}
        assert _merged_from_the_check(backend, other, backend, pair, placed, sooner, None) == ([1] if merged else [])


def test_a_verse_begins_with_the_first_letter_heard():
    """2:104 "ya ayyuha": the ya is held 2 s, and one more letter is heard than written."""
    backend = SpellingBackend()
    verse = [w for w in surah_words(2) if w.ayah == 104][:4]
    em, starts = speak(backend, [("ي", 0.5), (verse[0].text, 1.6)] + [(w.text, 0.12) for w in verse[1:]], 0.3)
    tokens = [backend.tokens(w.text) for w in verse]
    clip = AlignConfig(first_lead_redo=True)
    assert align_route(em, backend.blank, backend.star, tokens, STRIDE, clip)[0].start == starts[1]
    placed = align_route(em, backend.blank, backend.star, tokens, STRIDE, replace(clip, first_lead_cost=12.0))
    assert [p.start for p in placed] == [starts[0], *starts[2:]]
    # Whole other words before the verse are still the wildcard's.
    other = [w.text for w in surah_words(2) if w.ayah == 103][:3]
    em, starts = speak(backend, [(t, 0.12) for t in other] + [(w.text, 0.12) for w in verse], 0.3)
    placed = align_route(em, backend.blank, backend.star, tokens, STRIDE, replace(clip, first_lead_cost=12.0))
    assert placed[0].start == starts[3]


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
    units = [(0, 2900, "verse", "82:13", 100, 2500), (2800, 5900, "verse", "82:14", 2880, 5800)]
    frames = len(pcm) // SAMPLES_PER_FRAME

    def seam_ms(tanwin):
        end = plan_cuts(82, pcm, units, frames, tanwin)["82:13"][1]
        return end * SAMPLES_PER_FRAME * 1000 / RATE
    assert 2500 < seam_ms(frozenset()) < 2660, seam_ms(frozenset())  # without: cut in the nasal
    assert 2700 < seam_ms({"82:13"}) < 2860, seam_ms({"82:13"})      # with: cut at the joint
    # A last vowel held for a second into the next verse is this verse's to its end, dip and all (Ghamdi
    # 80:1 tawallaaa, cut 1.7 s early).
    held = [(0, 3390, "verse", "82:13", 100, 2500), (3400, 5900, "verse", "82:14", 3900, 5800)]
    end = plan_cuts(82, pcm, held, frames)["82:13"][1] * SAMPLES_PER_FRAME * 1000 / RATE
    assert 3600 < end < 3900, end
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
    slug, _name, _style, file_name = build_db.CLIP_ALIGNED_RECITERS[rid]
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


def test_slices_go_back_on_the_recordings_clock_with_their_whole_voice():
    # Tawfeek 19:7: his verse closes on a vowel held 1.6 s past the word's last letter, over a short dip.
    rate = 16_000
    tone = lambda s, db=-10: np.full(round(s * rate), 10 ** (db / 20), np.float32)  # noqa: E731
    hush = lambda s: np.full(round(s * rate), 1e-4, np.float32)  # noqa: E731
    #                  1:1 "a b" ends its last letter at 3.0, dips, is held to 5.0;  a breath;  1:2 from 6.0
    audio = np.concatenate([hush(1), tone(2), tone(0.1, -40), tone(1.9), hush(1), tone(2), hush(1)])

    def heard(ayah, *spans):
        return {"words": [[ayah, i + 1, a, b, 0.0] for i, (a, b) in enumerate(spans)],
                "runs": [{"ayah": ayah, "first": 0, "last": len(spans) - 1, "onsetMs": 0, "offsetMs": 0}],
                "review": {"inserted": [], "unexplainedSpeech": [], "weakWords": []}}

    record = on_recording(2, audio, {1: heard(1, (400, 1200), (1400, 2200)), 2: heard(2, (300, 1500))},
                          {1: round(0.8 * rate), 2: round(5.9 * rate)}, [])
    assert [w[:4] for w in record["words"]] == [[1, 1, 1000, 1800], [1, 2, 2000, 2800], [2, 1, 6000, 7200]]
    first, second = record["runs"]
    assert abs(first["offsetMs"] - 5000) <= 20 and abs(second["onsetMs"] - 6000) <= 20, record["runs"]

    # Read with hardly a pause, the quietest tenth is his own softer voice (Abbad's an-Najm): a vowel
    # held 8 dB down is still voice.
    audio = np.concatenate([tone(2), tone(2, -18), tone(0.3, -40), tone(6), tone(8), hush(0.2)])
    record = on_recording(2, audio, {1: heard(1, (400, 1200), (1400, 2200)), 2: heard(2, (300, 1500))},
                          {1: 0, 2: round(4.2 * rate)}, [])
    assert abs(record["runs"][0]["offsetMs"] - 4000) <= 20, record["runs"]


def main():
    tests = [v for k, v in sorted(globals().items()) if k.startswith("test_")]
    for test in tests:
        test()
        print(f"ok  {test.__name__}")
    print(f"all {len(tests)} reciter_align tests pass")


if __name__ == "__main__":
    main()
